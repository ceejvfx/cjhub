package com.cjd.ziijhayhub;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * ZiiJhay Hub: the front door for all of Carl's apps.
 *
 * Two tabs on a floating pill bar — Apps (the catalogue: every app,
 * what it is for, how to use it, Install / Open / Update) and
 * Settings (appearance, the app-list link, about). Tapping an app
 * opens its detail page inside the Apps tab. Everything on screen
 * comes from the catalogue (CatalogStore); nothing about an
 * individual app is hard-coded here.
 *
 * Update prompts: on start, and when the Apps tab is shown, the
 * Hub quietly re-checks the remote list — at most once every six
 * hours, only while the phone is online, and never with an error
 * message. An installed app with a newer version in the list
 * gets an "Update found" card (What's new, Download and install,
 * Skip for now) on the Apps tab and on its own page, unless the
 * user already skipped that exact version.
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_APK = 41;

    private enum Status {NOT_INSTALLED, INSTALLED, UPDATE}

    private LinearLayout contentRoot;
    private ScrollView scrollMain;
    private View pillApps;
    private View pillSettings;
    private ImageView icApps;
    private ImageView icSettings;
    private TextView tvApps;
    private TextView tvSettings;

    private Catalog catalog;
    private boolean catalogFromDownload;
    private CatalogApp detailApp;
    private boolean onSettings;

    // Automatic update checks: at most one per interval, online only.
    private static final long UPDATE_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L;
    private boolean updateCheckRunning;

    private HubMascotView mascot;

    // Download state (one download at a time).
    private volatile boolean downloading;
    private volatile boolean downloadCancelled;
    private String downloadingId;
    private ProgressBar dlBar;
    private TextView dlText;
    private Button dlPrimary;
    private View dlBlock;

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyAppearance();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        contentRoot = findViewById(R.id.contentRoot);
        scrollMain = findViewById(R.id.scrollMain);
        pillApps = findViewById(R.id.pillApps);
        pillSettings = findViewById(R.id.pillSettings);
        icApps = findViewById(R.id.icApps);
        icSettings = findViewById(R.id.icSettings);
        tvApps = findViewById(R.id.tvApps);
        tvSettings = findViewById(R.id.tvSettings);

        findViewById(R.id.tabApps).setOnClickListener(v -> {
            detailApp = null;
            onSettings = false;
            showAppsPage(true);
            maybeCheckForUpdates();
        });
        findViewById(R.id.tabSettings).setOnClickListener(v -> {
            onSettings = true;
            showSettingsPage(true);
        });

        scrollMain.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (mascot != null) mascot.setScrollPaused(scrollMain.getScrollY() > 0);
        });

        reloadCatalog();
        showAppsPage(false);
        maybeCheckForUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Install states may have changed while the installer or
        // another app was open — refresh what is on screen.
        if (!downloading) {
            if (onSettings) {
                // Settings holds the user's half-typed link; leave it.
            } else if (detailApp != null) {
                showDetailPage(detailApp, false);
            } else {
                showAppsPage(false);
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mascot != null) mascot.setLifecyclePaused(false);
    }

    @Override
    protected void onStop() {
        if (mascot != null) mascot.setLifecyclePaused(true);
        super.onStop();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_APK && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            launchInstaller(data.getData());
        }
    }

    // ------------------------------------------------------------------
    // Appearance
    // ------------------------------------------------------------------

    private void applyAppearance() {
        SharedPreferences p = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
        int mode = p.getInt(CatalogStore.KEY_APPEARANCE, 0);
        boolean dark;
        if (mode == 1) {
            dark = false;
        } else if (mode == 2) {
            dark = true;
        } else {
            int night = getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            dark = night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        }
        setTheme(dark ? R.style.Theme_ZiiJhayHub_Dark : R.style.Theme_ZiiJhayHub_Light);
    }

    // ------------------------------------------------------------------
    // Catalogue
    // ------------------------------------------------------------------

    private void reloadCatalog() {
        CatalogStore.LoadResult r = CatalogStore.loadBest(this);
        catalog = r.catalog;
        catalogFromDownload = r.fromDownload;
    }

    private Status statusOf(CatalogApp app) {
        PackageInfo info = installedInfo(app.pkg);
        if (info == null) return Status.NOT_INSTALLED;
        return app.versionCode > info.getLongVersionCode()
                ? Status.UPDATE : Status.INSTALLED;
    }

    private PackageInfo installedInfo(String pkg) {
        try {
            return getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private int updateCount() {
        int n = 0;
        for (CatalogApp app : catalog.apps) {
            if (statusOf(app) == Status.UPDATE) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------
    // Automatic update checks
    // ------------------------------------------------------------------

    /**
     * One quiet re-check of the remote list, when due. Rules:
     * at most once per UPDATE_CHECK_INTERVAL_MS; only while the
     * phone is online (offline = no attempt, no message, and the
     * clock is not stamped, so the next online start can check);
     * failures change nothing on screen. On success the fresh
     * list is already cached by CatalogStore, so we reload it and
     * redraw the page the user is looking at.
     */
    private void maybeCheckForUpdates() {
        if (updateCheckRunning) return;
        long now = System.currentTimeMillis();
        if (now - CatalogStore.lastUpdateCheck(this) < UPDATE_CHECK_INTERVAL_MS) return;
        if (!isOnline()) return;
        CatalogStore.setLastUpdateCheck(this, now);
        updateCheckRunning = true;
        CatalogStore.fetchForUpdateCheck(this, new CatalogStore.FetchCallback() {
            @Override
            public void onFetched(Catalog fresh) {
                runOnUiThread(() -> {
                    updateCheckRunning = false;
                    reloadCatalog();
                    refreshCurrentPage();
                });
            }

            @Override
            public void onFailed(String plainReason) {
                // Quiet by design: the Hub looks exactly as it did.
                runOnUiThread(() -> updateCheckRunning = false);
            }
        });
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return false;
        }
    }

    /** Redraws the visible page after the list changed under it. */
    private void refreshCurrentPage() {
        if (downloading) return;
        if (onSettings) return; // Never yank Settings (half-typed link).
        if (detailApp != null) {
            for (CatalogApp fresh : catalog.apps) {
                if (fresh.pkg.equals(detailApp.pkg)) {
                    showDetailPage(fresh, false);
                    return;
                }
            }
            showAppsPage(false);
        } else {
            showAppsPage(false);
        }
    }

    /**
     * Should this app get the "Update found" card right now?
     * Yes when a newer version exists and the user has not
     * skipped that version. A later, higher version prompts
     * again — skipping is per version, never permanent.
     */
    private boolean updatePromptWanted(CatalogApp app) {
        return statusOf(app) == Status.UPDATE
                && app.versionCode > CatalogStore.skippedVersion(this, app.pkg);
    }

    private View updateCard(final CatalogApp app) {
        LinearLayout c = card();
        c.addView(text("Update found — " + app.name + " v" + app.versionName,
                16, true, R.attr.appInk));
        if (!app.whatsNew.isEmpty()) {
            TextView label = text("What's new", 13, true, R.attr.appAccent);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(10);
            c.addView(label, lp);
            TextView body = text(app.whatsNew, 14.5f, false, R.attr.appInk);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = dp(3);
            c.addView(body, bp);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button dl = new Button(this);
        dl.setAllCaps(false);
        dl.setText("Download and install");
        dl.setTextSize(15);
        dl.setBackgroundResource(R.drawable.btn_primary);
        dl.setTextColor(attrColor(R.attr.appAccentInk));
        dl.setOnClickListener(v -> onUpdateDownload(app));
        row.addView(dl, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button skip = softButton("Skip for now");
        skip.setOnClickListener(v -> onUpdateSkip(app));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp.leftMargin = dp(10);
        row.addView(skip, sp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(14);
        c.addView(row, rp);
        return c;
    }

    private void onUpdateDownload(final CatalogApp app) {
        if (downloading) return;
        if (detailApp == null) {
            // The download progress lives on the app's own page.
            showDetailPage(app, true);
        }
        onInstallTapped(app);
    }

    private void onUpdateSkip(final CatalogApp app) {
        CatalogStore.setSkippedVersion(this, app.pkg, app.versionCode);
        toast("Skipped — " + app.name + " v" + app.versionName
                + " will not pop up again. The update stays in the list.");
        if (detailApp != null) {
            showDetailPage(detailApp, false);
        } else {
            showAppsPage(false);
        }
    }

    // ------------------------------------------------------------------
    // Apps page
    // ------------------------------------------------------------------

    private void showAppsPage(boolean animate) {
        detailApp = null;
        setTabBar(false);
        contentRoot.removeAllViews();
        mascot = null;

        TextView title = text("ZiiJhay Hub", 34, true, R.attr.appInk);
        contentRoot.addView(title);
        contentRoot.addView(softText(
                "All of ZiiJhayy's apps in one place. Tap an app to see what it does, why it helps, and how to use it.",
                15, 4));

        HubMascotView m = new HubMascotView(this);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(120), dp(120));
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        mp.topMargin = dp(6);
        contentRoot.addView(m, mp);
        mascot = m;

        int updates = updateCount();
        if (updates > 0) {
            LinearLayout banner = card();
            banner.setBackgroundResource(R.drawable.warn_bg);
            TextView b = text(updates == 1
                            ? "An update is ready for one of your apps."
                            : "Updates are ready for " + updates + " of your apps.",
                    15, true, R.attr.appWarnInk);
            banner.addView(b);
            TextView b2 = text("Open the app below and tap Update.",
                    14, false, R.attr.appWarnInk);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(4);
            banner.addView(b2, lp);
            addSpaced(banner, 10);
        }

        for (CatalogApp app : catalog.apps) {
            if (updatePromptWanted(app)) {
                addSpaced(updateCard(app), 10);
            }
        }

        for (CatalogApp app : catalog.apps) {
            addSpaced(appRow(app), 10);
        }

        String src = catalogFromDownload
                ? "App list: the downloaded copy"
                : "App list: built into the Hub";
        if (!catalog.updated.isEmpty()) src += " · " + catalog.updated;
        TextView foot = softText(src, 12.5f, 14);
        foot.setGravity(Gravity.CENTER);
        contentRoot.addView(foot);
        if (CatalogStore.remoteUrl(this).isEmpty()) {
            TextView tip = softText(
                    "Tip: in Settings you can point the Hub at a newer app list, so new apps appear here on their own.",
                    12.5f, 4);
            tip.setGravity(Gravity.CENTER);
            contentRoot.addView(tip);
        }

        finishPage(animate);
    }

    private View appRow(final CatalogApp app) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.card_bg);
        row.setElevation(dp(2));
        row.setPadding(dp(16), dp(14), dp(12), dp(14));
        row.setClickable(true);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconFor(app));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(56), dp(56));
        row.addView(icon, ip);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = dp(14);
        row.addView(texts, tp);

        texts.addView(text(app.name, 17, true, R.attr.appInk));
        TextView tag = softText(app.tagline, 13.5f, 2);
        texts.addView(tag);
        texts.addView(statusChip(app, 6));

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron);
        row.addView(chev, new LinearLayout.LayoutParams(dp(20), dp(20)));

        row.setOnClickListener(v -> showDetailPage(app, true));
        return row;
    }

    private TextView statusChip(CatalogApp app, int topMargin) {
        Status s = statusOf(app);
        String label;
        int bg;
        int ink;
        switch (s) {
            case UPDATE:
                label = "Update available";
                bg = R.drawable.pill_highlight;
                ink = R.attr.appAccent;
                break;
            case INSTALLED:
                label = "Installed";
                bg = R.drawable.seg_track;
                ink = R.attr.appInkSoft;
                break;
            default:
                label = "Not installed";
                bg = R.drawable.seg_track;
                ink = R.attr.appInkSoft;
                break;
        }
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(12);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setTextColor(attrColor(ink));
        chip.setBackgroundResource(bg);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMargin);
        chip.setLayoutParams(lp);
        return chip;
    }

    // ------------------------------------------------------------------
    // Detail page
    // ------------------------------------------------------------------

    private void showDetailPage(final CatalogApp app, boolean animate) {
        detailApp = app;
        onSettings = false;
        setTabBar(false);
        contentRoot.removeAllViews();
        mascot = null;
        dlBlock = null;
        dlBar = null;
        dlText = null;
        dlPrimary = null;

        // Back row.
        TextView back = new TextView(this);
        back.setText("‹  Apps");
        back.setTextSize(16);
        back.setTextColor(attrColor(R.attr.appAccent));
        back.setClickable(true);
        back.setPadding(0, dp(2), dp(8), dp(10));
        back.setOnClickListener(v -> showAppsPage(true));
        contentRoot.addView(back);

        // Header.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconFor(app));
        head.addView(icon, new LinearLayout.LayoutParams(dp(76), dp(76)));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams htp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htp.leftMargin = dp(16);
        head.addView(ht, htp);
        ht.addView(text(app.name, 24, true, R.attr.appInk));
        ht.addView(softText(app.tagline, 14.5f, 3));
        contentRoot.addView(head);

        // Status line.
        Status status = statusOf(app);
        PackageInfo installed = installedInfo(app.pkg);
        String statusLine;
        switch (status) {
            case UPDATE:
                statusLine = "Update available — version " + app.versionName
                        + " (you have " + (installed != null ? installed.versionName : "?") + ")";
                break;
            case INSTALLED:
                statusLine = "Installed — version "
                        + (installed != null ? installed.versionName : app.versionName);
                break;
            default:
                statusLine = "Not installed yet";
                break;
        }
        TextView st = softText(statusLine, 14, 10);
        contentRoot.addView(st);

        // Update prompt card — only for an update the user has
        // not already skipped (see updatePromptWanted).
        if (updatePromptWanted(app)) {
            LinearLayout.LayoutParams ucp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ucp.topMargin = dp(12);
            contentRoot.addView(updateCard(app), ucp);
        }

        // Primary action.
        final Button primary = new Button(this);
        primary.setAllCaps(false);
        primary.setTextSize(16);
        primary.setBackgroundResource(R.drawable.btn_primary);
        primary.setTextColor(attrColor(R.attr.appAccentInk));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(12);
        contentRoot.addView(primary, pp);
        dlPrimary = primary;

        if (status == Status.INSTALLED) {
            primary.setText("Open");
            primary.setOnClickListener(v -> openApp(app));
        } else {
            primary.setText(status == Status.UPDATE
                    ? "Update to version " + app.versionName : "Install");
            primary.setOnClickListener(v -> onInstallTapped(app));
        }

        // No-link note (hidden until needed).
        final LinearLayout note = card();
        note.setBackgroundResource(R.drawable.warn_bg);
        note.addView(text("No download link yet", 15, true, R.attr.appWarnInk));
        TextView noteBody = text("There is no download link for this app yet. "
                        + "If you already have the app file (the APK) on this phone, "
                        + "tap \u201CInstall from a file\u201D below and pick it.",
                14, false, R.attr.appWarnInk);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(4);
        note.addView(noteBody, nlp);
        note.setVisibility(View.GONE);
        LinearLayout.LayoutParams notelp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        notelp.topMargin = dp(10);
        contentRoot.addView(note, notelp);
        primary.setTag(note);

        // Download progress block (hidden until a download runs).
        LinearLayout dl = new LinearLayout(this);
        dl.setOrientation(LinearLayout.VERTICAL);
        dl.setVisibility(View.GONE);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressDrawable(getDrawable(R.drawable.progress_bg));
        bar.setMax(100);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        bp.topMargin = dp(14);
        dl.addView(bar, bp);
        TextView dt = softText("Downloading…", 13.5f, 6);
        dl.addView(dt);
        Button cancel = softButton("Cancel download");
        cancel.setOnClickListener(v -> {
            downloadCancelled = true;
        });
        dl.addView(cancel, fullWidth(8));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        contentRoot.addView(dl, dlp);
        dlBlock = dl;
        dlBar = bar;
        dlText = dt;

        // Secondary actions.
        if (status == Status.UPDATE) {
            Button open = softButton("Open the app I have");
            open.setOnClickListener(v -> openApp(app));
            contentRoot.addView(open, fullWidth(10));
        }
        Button fromFile = softButton("Install from a file");
        fromFile.setOnClickListener(v -> pickApkFile());
        contentRoot.addView(fromFile, fullWidth(10));

        // Sections.
        section("About this app");
        bodyCard(app.description);

        if (!app.why.isEmpty()) {
            section("Why you need it");
            LinearLayout whyCard = card();
            for (int i = 0; i < app.why.size(); i++) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                TextView dot = text("•", 15, true, R.attr.appAccent);
                line.addView(dot);
                TextView t = text(app.why.get(i), 14.5f, false, R.attr.appInk);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp2.leftMargin = dp(8);
                line.addView(t, lp2);
                if (i > 0) {
                    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    llp.topMargin = dp(8);
                    line.setLayoutParams(llp);
                }
                whyCard.addView(line);
            }
            addSpaced(whyCard, 8);
        }

        if (!app.tutorial.isEmpty()) {
            section("How to use it");
            LinearLayout steps = card();
            for (int i = 0; i < app.tutorial.size(); i++) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                TextView num = new TextView(this);
                num.setText(String.valueOf(i + 1));
                num.setTextSize(13);
                num.setTypeface(Typeface.DEFAULT_BOLD);
                num.setTextColor(attrColor(R.attr.appAccentInk));
                num.setGravity(Gravity.CENTER);
                num.setBackgroundResource(R.drawable.step_circle);
                LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(dp(24), dp(24));
                np.topMargin = dp(1);
                line.addView(num, np);
                TextView t = text(app.tutorial.get(i), 14.5f, false, R.attr.appInk);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp2.leftMargin = dp(10);
                line.addView(t, lp2);
                if (i > 0) {
                    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    llp.topMargin = dp(10);
                    line.setLayoutParams(llp);
                }
                steps.addView(line);
            }
            addSpaced(steps, 8);
        }

        if (!app.whatsNew.isEmpty()) {
            section("What's new in version " + app.versionName);
            bodyCard(app.whatsNew);
        }

        section("Details");
        LinearLayout details = card();
        details.addView(detailRow("Version", app.versionName));
        if (app.apkSizeBytes > 0) {
            details.addView(detailRow("Download size", formatBytes(app.apkSizeBytes)));
        }
        if (!app.minAndroid.isEmpty()) {
            details.addView(detailRow("Needs", "Android " + app.minAndroid + " or newer"));
        }
        addSpaced(details, 8);

        finishPage(animate);
    }

    private View detailRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = softText(label, 14, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(l, lp);
        row.addView(text(value, 14, false, R.attr.appInk));
        row.setPadding(0, dp(4), 0, dp(4));
        return row;
    }

    // ------------------------------------------------------------------
    // Settings page
    // ------------------------------------------------------------------

    private void showSettingsPage(boolean animate) {
        setTabBar(true);
        contentRoot.removeAllViews();
        mascot = null;

        contentRoot.addView(text("Settings", 34, true, R.attr.appInk));

        section("Appearance");
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackgroundResource(R.drawable.seg_track);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        SharedPreferences prefs = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
        int mode = prefs.getInt(CatalogStore.KEY_APPEARANCE, 0);
        String[] labels = {"Automatic", "Light", "Dark"};
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            TextView t = new TextView(this);
            t.setText(labels[i]);
            t.setTextSize(14.5f);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(9), dp(6), dp(9));
            t.setClickable(true);
            if (i == mode) {
                t.setBackgroundResource(R.drawable.seg_selected);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setTextColor(attrColor(R.attr.appInk));
            } else {
                t.setTextColor(attrColor(R.attr.appInkSoft));
            }
            t.setOnClickListener(v -> {
                prefs.edit().putInt(CatalogStore.KEY_APPEARANCE, which).apply();
                recreate();
            });
            seg.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        addSpaced(seg, 8);

        section("App list link");
        LinearLayout linkCard = card();
        linkCard.addView(text("Where the Hub gets its app list. Leave it empty to use "
                + "the list built into the Hub. When Carl publishes a newer list "
                + "(for example on his GitHub), pasting its link here makes new "
                + "apps appear in the Hub on their own.", 14, false, R.attr.appInkSoft));
        final EditText url = new EditText(this);
        url.setHint("https://…/catalogue.json");
        url.setSingleLine(true);
        url.setTextSize(14.5f);
        url.setText(CatalogStore.remoteUrl(this));
        url.setTextColor(attrColor(R.attr.appInk));
        linkCard.addView(url, fullWidth(10));
        final TextView linkStatus = softText("", 13.5f, 8);
        Button save = softButton("Save link");
        save.setOnClickListener(v -> {
            prefs.edit().putString(CatalogStore.KEY_REMOTE_URL,
                    url.getText().toString().trim()).apply();
            linkStatus.setText("Saved.");
            toast("Link saved");
        });
        linkCard.addView(save, fullWidth(10));
        Button check = softButton("Check for a newer list now");
        check.setOnClickListener(v -> {
            prefs.edit().putString(CatalogStore.KEY_REMOTE_URL,
                    url.getText().toString().trim()).apply();
            if (CatalogStore.remoteUrl(MainActivity.this).isEmpty()) {
                linkStatus.setText("No link is set — the built-in list is in use.");
                return;
            }
            linkStatus.setText("Checking…");
            CatalogStore.fetchRemote(MainActivity.this, new CatalogStore.FetchCallback() {
                @Override
                public void onFetched(Catalog fresh) {
                    runOnUiThread(() -> {
                        reloadCatalog();
                        linkStatus.setText("Updated — the list now has "
                                + fresh.apps.size() + " apps.");
                        toast("App list updated");
                    });
                }

                @Override
                public void onFailed(String plainReason) {
                    runOnUiThread(() -> linkStatus.setText(plainReason));
                }
            });
        });
        linkCard.addView(check, fullWidth(8));
        linkCard.addView(linkStatus);
        addSpaced(linkCard, 8);

        section("About");
        LinearLayout about = card();
        about.addView(text("ZiiJhay Hub", 17, true, R.attr.appInk));
        about.addView(softText("Version " + ownVersion()
                + " · Every app in this Hub is made by the same developer.", 14, 4));
        View line = new View(this);
        line.setBackgroundColor(attrColor(R.attr.appLine));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        llp.topMargin = dp(14);
        llp.bottomMargin = dp(14);
        about.addView(line, llp);
        about.addView(text("Made by Carl Justine Dagohoy", 15, false, R.attr.appInk));
        about.addView(softText("ZiiJhayy", 13, 2));
        addSpaced(about, 8);

        finishPage(animate);
    }

    private String ownVersion() {
        PackageInfo info = installedInfo(getPackageName());
        return info != null ? info.versionName : "0.1";
    }

    // ------------------------------------------------------------------
    // Install / open
    // ------------------------------------------------------------------

    private void openApp(CatalogApp app) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(app.pkg);
        if (intent == null) {
            toast(app.name + " could not be opened.");
            return;
        }
        startActivity(intent);
    }

    private void onInstallTapped(final CatalogApp app) {
        if (downloading) return;
        if (app.downloadUrl == null || app.downloadUrl.trim().isEmpty()) {
            if (dlPrimary != null && dlPrimary.getTag() instanceof View) {
                View note = (View) dlPrimary.getTag();
                note.setVisibility(View.VISIBLE);
                UiAnim.reveal(note);
            }
            toast("No download link yet for " + app.name);
            return;
        }
        startDownload(app);
    }

    private void pickApkFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/vnd.android.package-archive");
        try {
            startActivityForResult(intent, REQ_PICK_APK);
        } catch (Exception e) {
            toast("No file picker was found on this phone.");
        }
    }

    private void startDownload(final CatalogApp app) {
        downloading = true;
        downloadCancelled = false;
        downloadingId = app.id;
        if (dlBlock != null) {
            dlBlock.setVisibility(View.VISIBLE);
            UiAnim.reveal(dlBlock);
        }
        if (dlPrimary != null) {
            dlPrimary.setEnabled(false);
            dlPrimary.setText("Downloading…");
        }
        final File dir = ApkProvider.downloadDir(this);
        final File target = new File(dir, app.id + ".apk");
        final File part = new File(dir, app.id + ".apk.part");
        new Thread(() -> {
            HttpURLConnection conn = null;
            boolean ok = false;
            String failReason = "The download did not finish. Check your connection and try again.";
            try {
                conn = (HttpURLConnection) new URL(app.downloadUrl).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    failReason = "The download link answered with an error (" + code + ").";
                } else {
                    long total = conn.getContentLengthLong();
                    if (total <= 0) total = app.apkSizeBytes;
                    long done = 0;
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (downloadCancelled) break;
                            out.write(buf, 0, n);
                            done += n;
                            final long doneNow = done;
                            final long totalNow = total;
                            runOnUiThread(() -> updateDownloadUi(doneNow, totalNow));
                        }
                    }
                    if (downloadCancelled) {
                        part.delete();
                        failReason = null; // quiet: the user cancelled
                    } else if (part.isFile() && part.length() > 0) {
                        if (target.exists()) target.delete();
                        ok = part.renameTo(target);
                        if (!ok) failReason = "The downloaded file could not be saved.";
                    }
                }
            } catch (Exception e) {
                if (part.exists()) part.delete();
            } finally {
                if (conn != null) conn.disconnect();
            }
            final boolean success = ok;
            final String reason = failReason;
            runOnUiThread(() -> {
                downloading = false;
                downloadingId = null;
                if (detailApp != null && detailApp.id.equals(app.id)) {
                    showDetailPage(app, false);
                }
                if (success) {
                    launchInstaller(ApkProvider.uriFor(MainActivity.this, target));
                } else if (reason != null) {
                    toast(reason);
                }
            });
        }, "hub-download").start();
    }

    private void updateDownloadUi(long done, long total) {
        if (dlBar == null) return;
        if (total > 0) {
            int pct = (int) Math.min(100, done * 100 / total);
            dlBar.setIndeterminate(false);
            dlBar.setProgress(pct);
            if (dlText != null) {
                dlText.setText("Downloading… " + pct + "%  (" + formatBytes(done)
                        + " of " + formatBytes(total) + ")");
            }
        } else {
            dlBar.setIndeterminate(true);
            if (dlText != null) dlText.setText("Downloading… " + formatBytes(done));
        }
    }

    /** Hands an app file (downloaded or picked) to the system installer. */
    private void launchInstaller(Uri uri) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            toast("Allow ZiiJhay Hub to install apps, then come back and tap Install again.");
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivity(settings);
            } catch (Exception ignored) {
            }
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            toast("The installer could not be opened.");
        }
    }

    // ------------------------------------------------------------------
    // Small UI helpers (same family style as the sister apps)
    // ------------------------------------------------------------------

    private void setTabBar(boolean settings) {
        onSettings = settings;
        pillApps.setVisibility(settings ? View.GONE : View.VISIBLE);
        pillSettings.setVisibility(settings ? View.VISIBLE : View.GONE);
        if (!settings) UiAnim.popIn(pillApps); else UiAnim.popIn(pillSettings);
        icApps.setImageTintList(ColorStateList.valueOf(
                attrColor(settings ? R.attr.appInkSoft : R.attr.appInk)));
        icSettings.setImageTintList(ColorStateList.valueOf(
                attrColor(settings ? R.attr.appInk : R.attr.appInkSoft)));
        tvApps.setTextColor(attrColor(settings ? R.attr.appInkSoft : R.attr.appInk));
        tvSettings.setTextColor(attrColor(settings ? R.attr.appInk : R.attr.appInkSoft));
        tvApps.setTypeface(settings ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        tvSettings.setTypeface(settings ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void finishPage(boolean animate) {
        scrollMain.scrollTo(0, 0);
        UiAnim.attachPressables(contentRoot);
        if (animate) UiAnim.fadeIn(contentRoot);
    }

    private int iconFor(CatalogApp app) {
        switch (app.id) {
            case "ziijhayhatch":
                return R.drawable.ic_app_hatch;
            case "ziijhaypack":
                return R.drawable.ic_app_pack;
            default:
                return R.drawable.ic_app_default;
        }
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.card_bg);
        c.setElevation(dp(2));
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        return c;
    }

    private void addSpaced(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        contentRoot.addView(v, lp);
    }

    private LinearLayout.LayoutParams fullWidth(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private void section(String title) {
        TextView t = text(title, 20, true, R.attr.appInk);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(22);
        lp.bottomMargin = dp(2);
        contentRoot.addView(t, lp);
    }

    private void bodyCard(String body) {
        LinearLayout c = card();
        c.addView(text(body, 14.5f, false, R.attr.appInk));
        addSpaced(c, 8);
    }

    private Button softButton(String label) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(15);
        b.setBackgroundResource(R.drawable.btn_soft);
        b.setTextColor(attrColor(R.attr.appInk));
        return b;
    }

    private TextView text(String s, float sizeSp, boolean bold, int colorAttr) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(attrColor(colorAttr));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private TextView softText(String s, float sizeSp, int topDp) {
        TextView t = text(s, sizeSp, false, R.attr.appInkSoft);
        if (topDp > 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(topDp);
            t.setLayoutParams(lp);
        }
        return t;
    }

    private int attrColor(int attr) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return trim(kb) + " KB";
        double mb = kb / 1024.0;
        if (mb < 1024) return trim(mb) + " MB";
        return trim(mb / 1024.0) + " GB";
    }

    private static String trim(double v) {
        return v >= 100
                ? String.valueOf(Math.round(v))
                : String.valueOf(Math.round(v * 10) / 10.0);
    }
}
