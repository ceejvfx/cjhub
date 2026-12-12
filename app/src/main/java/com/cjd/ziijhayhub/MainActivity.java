package com.cjd.ziijhayhub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import rikka.shizuku.Shizuku;

/**
 * CJ Hub: the front door for all of Carl's apps.
 *
 * Two tabs on a floating pill bar — Apps (the catalogue: every app,
 * what it is for, how to use it, Install / Open / Update) and
 * Settings (appearance, the app-list link, about). Tapping an app
 * opens its detail page inside the Apps tab. Everything on screen
 * comes from the catalogue (CatalogStore); nothing about an
 * individual app is hard-coded here.
 *
 * The list stays fresh on its own: every cold start quietly
 * downloads the catalogue again (a few KB, never paced by a
 * clock), and so does a return from a long background stay —
 * so a newly published app or version is simply there when the
 * Hub opens, and an app that left the list is gone. An app
 * whose id the Hub has never seen before wears a small "NEW"
 * badge until its page is opened once. On top of that, tapping
 * back into the Apps tab re-checks the remote list at most once
 * every six hours, only while the phone is online, and never
 * with an error message. An installed app with a newer version in the list
 * gets an "Update found" card (What's new, Download and install,
 * Skip for now) on the Apps tab and on its own page, unless the
 * user already skipped that exact version. The same full check
 * can be run by hand at any time — the "Check for updates"
 * button in Settings and on the Apps tab —
 * and it says its result out loud, in plain words.
 *
 * Downloads are checked against the catalogue's SHA-256
 * fingerprint when one is published, and Settings carries an
 * optional "Install without prompts" mode (root or Shizuku,
 * PrivAccess) that can install a verified download directly
 * instead of opening the system installer. It is off by default;
 * with it off, or its helper not ready, installs work exactly
 * as described above.
 *
 * A detail page whose catalogue entry carries a video link
 * shows a small ad player above its screenshots: tap the
 * poster and the ad streams in place. Nothing is bundled —
 * the player is the framework's VideoView, and leaving the
 * page releases it.
 */
public class MainActivity extends Activity {

    static final String EXTRA_CHECK_UPDATES = "check_updates";
    private static final int REQ_PICK_APK = 41;
    private static final int REQ_SHIZUKU_PERM = 913;

    /** Public issues page, kept as a secondary route; the
     *  "Report a problem" / "Send feedback" buttons open the
     *  in-app FeedbackReport form instead. */
    private static final String ISSUES_URL =
            "https://github.com/ceejvfx/ceejvfx-apps/issues";

    private enum Status {NOT_INSTALLED, INSTALLED, UPDATE}

    private LinearLayout contentRoot;
    private ScrollView scrollMain;
    private Button stickyPrimary;
    // When set, section()/addSpaced() build into this expandable
    // body instead of the page root (less scrolling, v0.18).
    private LinearLayout contentTarget;
    private final java.util.Set<String> expandedSections =
            new java.util.HashSet<>();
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

    // Back navigation (BackLogic): the full-screen screenshot
    // viewer while it is open, when Back was last pressed on
    // the Apps tab (double-back-to-exit), and the framework
    // predictive-back callback on Android 13+ (kept as Object
    // so older phones never load that class).
    private Dialog shotViewer;
    private long lastRootBackAtMs;
    private Object backCallback;

    // Automatic update checks: at most one per interval, online only.
    private static final long UPDATE_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L;
    private boolean updateCheckRunning;

    // Catalogue ids currently wearing a NEW badge, refreshed by
    // every catalogue load (CatalogStore.reconcileNewApps).
    private Set<String> newAppIds = new HashSet<>();

    // Fresh list on open: the silent catalogue fetch that runs
    // on every cold start (never throttled) and again when the
    // Hub returns from a background stay longer than
    // LIST_STALE_MS — the list counts as stale by then.
    private boolean listFetchRunning;
    private long wentBackgroundAtMs;
    private static final long LIST_STALE_MS = 15L * 60L * 1000L;

    // Manual update checks (Settings button / Apps tab Refresh):
    // one at a time, and the Settings views are rebuilt with the
    // page, so they are re-found on every visit.
    private boolean manualCheckRunning;
    private TextView updateCheckStatus;
    private Button updateCheckButton;

    private HubMascotView mascot;

    // Ad-video player on the detail page (built by
    // buildVideoBlock; null whenever no detail page with a
    // video is on screen). The video is only ever streamed —
    // nothing is bundled into the APK.
    private VideoView adVideo;
    private String adVideoAppId;
    // Where the viewer left the ad, kept across page rebuilds so
    // scrolling away and back never restarts it from zero.
    private String adSavedAppId;
    private int adSavedPosition;
    private android.os.Handler adUiHandler;
    private Runnable adUiTick;
    private Runnable adHideBar;
    private boolean adSeeking;
    // Set by the page builders: detail pages slide in from the
    // right, tab pages cross-fade.
    private boolean navFromRight;

    // Download state (one download at a time).
    private volatile boolean downloading;
    private volatile boolean downloadCancelled;
    private String downloadingId;
    // Update-all queue: remaining apps, plus whether we are
    // waiting for the user to come back from the installer
    // screen before starting the next one (honest prompts:
    // Android asks for each app, one at a time).
    private final List<CatalogApp> updateQueue = new ArrayList<>();
    private boolean queueAwaitingReturn;
    private boolean queueActive;
    private ProgressBar dlBar;
    private TextView dlText;
    private Button dlPrimary;
    private View dlBlock;

    // "Install without prompts" section of Settings (built by
    // showSettingsPage; null whenever Settings is not on screen).
    private TextView silentRootStatus;
    private TextView silentShizukuStatus;
    private LinearLayout silentShizukuGuide;
    private LinearLayout silentRootGuide;
    private TextView silentShizukuNote;
    private TextView silentRootNote;

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        CrashReport.install(this);
        applyAppearance();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        registerBackCallback();

        contentRoot = findViewById(R.id.contentRoot);
        stickyPrimary = findViewById(R.id.stickyPrimary);
        scrollMain = findViewById(R.id.scrollMain);
        pillApps = findViewById(R.id.pillApps);
        pillSettings = findViewById(R.id.pillSettings);
        icApps = findViewById(R.id.icApps);
        icSettings = findViewById(R.id.icSettings);
        tvApps = findViewById(R.id.tvApps);
        tvSettings = findViewById(R.id.tvSettings);

        findViewById(R.id.tabApps).setOnClickListener(v -> {
            clearDetailBadge();
            detailApp = null;
            onSettings = false;
            showAppsPage(true);
            maybeCheckForUpdates();
        });
        findViewById(R.id.tabSettings).setOnClickListener(v -> {
            clearDetailBadge();
            onSettings = true;
            showSettingsPage(true);
        });

        scrollMain.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (mascot != null) mascot.setScrollPaused(scrollMain.getScrollY() > 0);
        });

        // Shizuku's binder can arrive (the user started Shizuku)
        // or die (Shizuku stopped) while the Hub is open; keep
        // the Settings statuses honest either way. All of this is
        // best-effort: on a phone without Shizuku nothing here
        // may disturb the Hub.
        try {
            Shizuku.addBinderReceivedListenerSticky(() -> {
                new Thread(() -> {
                    PrivAccess.shizukuStatus(MainActivity.this);
                    runOnUiThread(MainActivity.this::refreshSilentStatuses);
                }).start();
            });
            Shizuku.addBinderDeadListener(() -> {
                PrivAccess.invalidate();
                new Thread(() -> {
                    PrivAccess.shizukuStatus(MainActivity.this);
                    runOnUiThread(MainActivity.this::refreshSilentStatuses);
                }).start();
            });
            Shizuku.addRequestPermissionResultListener((requestCode, grantResult) -> {
                if (requestCode == REQ_SHIZUKU_PERM) {
                    runOnUiThread(() -> onShizukuPermissionResult(grantResult));
                }
            });
        } catch (Throwable ignored) {
            // Shizuku is optional; its absence (in any form)
            // must never keep the Hub from opening.
        }

        reloadCatalog();
        // Coming back from a rotation or a theme change: reopen
        // the page the user was on, not the top of the list.
        String restoreId = savedInstanceState == null ? null
                : savedInstanceState.getString("detailAppId");
        CatalogApp restore = restoreId == null ? null : catalog.byId(restoreId);
        if (restore != null) {
            showDetailPage(restore, false);
        } else if (savedInstanceState != null
                && savedInstanceState.getBoolean("onSettings")) {
            onSettings = true;
            showSettingsPage(false);
        } else {
            showAppsPage(false);
        }
        // Every cold start tries for a fresh list right away —
        // not paced by the six-hour clock (see fetchFreshListSilently).
        fetchFreshListSilently();
        // First run shows the simple guide once; the what's-new
        // dialog waits for a later version so dialogs never stack.
        if (!maybeShowFirstRunGuide()) maybeShowWhatsNew();
        handleCheckUpdatesIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCheckUpdatesIntent(intent);
    }

    /** QS tile tap: open on the Apps tab and check right away. */
    private void handleCheckUpdatesIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_CHECK_UPDATES, false)) return;
        intent.removeExtra(EXTRA_CHECK_UPDATES);
        onSettings = false;
        showAppsPage(false);
        toast("Checking for updates\u2026");
        runManualUpdateCheck(line -> {
            toast(line);
            if (!downloading && detailApp == null && !onSettings) showAppsPage(false);
        });
    }


    /** Dialog body scroll capped at 60% of the screen height,
     *  so a long Help / what's-new text scrolls inside the
     *  dialog while the title and buttons stay pinned and
     *  visible on every phone size. */
    private ScrollView dialogScroll() {
        return new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (getResources()
                        .getDisplayMetrics().heightPixels * 0.60f);
                super.onMeasure(w, View.MeasureSpec
                        .makeMeasureSpec(max,
                                View.MeasureSpec.AT_MOST));
            }
        };
    }

    /** Long dialog text in the capped scroll above. */
    private ScrollView dialogBody(String message) {
        ScrollView scroll = dialogScroll();
        TextView body = text(message, 15, false, R.attr.appInk);
        body.setPadding(dp(22), dp(10), dp(22), dp(10));
        scroll.addView(body);
        return scroll;
    }

    /** Every dialog: cancelable (Back dismisses) and tapping
     *  outside dismisses too, so nobody is ever trapped. */
    private AlertDialog showDialog(AlertDialog.Builder b) {
        AlertDialog d = b.setCancelable(true).show();
        d.setCanceledOnTouchOutside(true);
        return d;
    }

    /** One what's-new dialog the first time a newer Hub opens. */
    private void maybeShowWhatsNew() {
        try {
            PackageInfo info = installedInfo(getPackageName());
            if (info == null) return;
            long current = info.getLongVersionCode();
            SharedPreferences prefs = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
            long seen = prefs.getLong(CatalogStore.KEY_LAST_SEEN_VERSION, 0L);
            if (seen >= current) return;
            String body = "Report a problem, right inside the "
                    + "Hub: Settings \u2192 About & feedback (and "
                    + "on every app page). Write what happened, "
                    + "attach a screenshot if you like, and your "
                    + "own email app opens with the app and "
                    + "device details filled in \u2014 you review "
                    + "it and only you press Send. No account, "
                    + "no server. Offline is fine: drafts are "
                    + "saved on your phone.\n\nWorks offline "
                    + "\u2014 online just makes it better.";
            CatalogApp self = hubCatalogEntry();
            if (self != null && self.versionCode == current
                    && !self.whatsNew.isEmpty()) {
                body = self.whatsNew;
            }
            showDialog(new AlertDialog.Builder(this)
                    .setTitle("What's new in CJ Hub " + info.versionName)
                    .setView(dialogBody(body))
                    .setPositiveButton("Nice", (d, w) -> prefs.edit()
                            .putLong(CatalogStore.KEY_LAST_SEEN_VERSION, current).apply())
                    .setOnCancelListener(d -> prefs.edit()
                            .putLong(CatalogStore.KEY_LAST_SEEN_VERSION, current).apply())
                    );
        } catch (Throwable ignored) { }
    }

    /** The simple guide, shown once on first run and re-openable
     *  any time from Settings, Help. True when it was shown. */
    private boolean maybeShowFirstRunGuide() {
        SharedPreferences prefs = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
        if (prefs.getBoolean(CatalogStore.KEY_GUIDE_SEEN, false)) return false;
        prefs.edit().putBoolean(CatalogStore.KEY_GUIDE_SEEN, true).apply();
        // This version's what's-new would only stack on the guide.
        PackageInfo info = installedInfo(getPackageName());
        if (info != null) {
            prefs.edit().putLong(CatalogStore.KEY_LAST_SEEN_VERSION,
                    info.getLongVersionCode()).apply();
        }
        showGuide();
        return true;
    }

    private void showGuide() {
        showHelp(null);
    }

    /** The one Help button's home: every instruction lives in
     *  here, not spread across the main screens. On an app page
     *  it also carries that app's how-to steps. */
    private void showHelp(CatalogApp app) {
        StringBuilder sb = new StringBuilder();
        if (app != null) {
            sb.append("How to use ").append(app.name).append("\n");
            if (!app.tutorial.isEmpty()) {
                for (int i = 0; i < app.tutorial.size(); i++) {
                    sb.append(i + 1).append("  ")
                            .append(app.tutorial.get(i)).append("\n");
                }
            } else {
                sb.append("Open it from this page after installing; "
                        + "its own Help button explains the rest.\n");
            }
            if (!app.why.isEmpty()) {
                sb.append("\nWhy it helps\n");
                for (String w : app.why) {
                    sb.append("\u2022 ").append(w).append("\n");
                }
            }
            sb.append("\n");
        }
        sb.append(StartGuide.GUIDE_TEXT).append("\n\n")
                .append(StartGuide.HELP_TEXT);
        ScrollView scroll = dialogScroll();
        TextView body = text(sb.toString(), 15, false, R.attr.appInk);
        body.setPadding(dp(22), dp(10), dp(22), dp(10));
        scroll.addView(body);
        showDialog(new AlertDialog.Builder(this)
                .setTitle(app == null ? "Help" : "Help \u00B7 " + app.name)
                .setView(scroll)
                .setPositiveButton("Got it", null)
                );
    }

    private Button helpButton(CatalogApp app) {
        Button b = softButton("Help");
        b.setTextSize(14);
        b.setPadding(dp(18), dp(6), dp(18), dp(6));
        b.setOnClickListener(v -> showHelp(app));
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (queueAwaitingReturn && !downloading) {
            queueAwaitingReturn = false;
            // Back from the installer: whatever the user chose
            // there, move on to the next app in the queue.
            startNextQueuedUpdate();
        }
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
        // Back from a long background stay? The list counts as
        // stale by then — quietly fetch a fresh one, so a new
        // app or version published meanwhile is simply there.
        // The fetch redraws the current page when it lands and
        // never touches Settings.
        if (wentBackgroundAtMs > 0
                && System.currentTimeMillis() - wentBackgroundAtMs > LIST_STALE_MS) {
            wentBackgroundAtMs = 0;
            fetchFreshListSilently();
        }
    }

    @Override
    protected void onPause() {
        // Leaving the Hub (installer, another app, home) stops
        // and releases any ad video that was playing.
        releaseAdPlayer();
        super.onPause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mascot != null) mascot.setLifecyclePaused(false);
    }

    @Override
    protected void onStop() {
        if (mascot != null) mascot.setLifecyclePaused(true);
        wentBackgroundAtMs = System.currentTimeMillis();
        super.onStop();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (FeedbackReport.handleActivityResult(
                this, requestCode, resultCode, data)) return;
        if (requestCode == REQ_PICK_APK && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            launchInstaller(data.getData());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (detailApp != null) outState.putString("detailAppId", detailApp.id);
        outState.putBoolean("onSettings", onSettings);
    }

    /**
     * Back moves one step inside the Hub first (BackLogic):
     * screenshot viewer / dialog closes, a detail page or
     * Settings returns to the Apps tab, and only on the Apps
     * tab does Back leave — after a second press within two
     * seconds ("Press back again to exit"). Dialogs handle
     * their own Back on every Android version; the viewer is
     * tracked here too so it closes even if this runs first.
     */
    private void handleBack() {
        boolean overlay = shotViewer != null && shotViewer.isShowing();
        long now = System.currentTimeMillis();
        BackLogic.Action action = BackLogic.decide(overlay,
                detailApp != null, onSettings, now, lastRootBackAtMs);
        switch (action) {
            case DISMISS_OVERLAY:
                shotViewer.dismiss();
                break;
            case BACK_TO_APPS:
                lastRootBackAtMs = 0;
                clearDetailBadge();
                onSettings = false;
                showAppsPage(true);
                break;
            case EXIT:
                finish();
                break;
            default:
                lastRootBackAtMs = now;
                toast("Press back again to exit");
                break;
        }
    }

    /** Android 13+: predictive back through the framework
     *  dispatcher (no library needed). The callback is
     *  registered once here; dialogs shown later register
     *  their own on top, so Back closes them first. Older
     *  phones use onBackPressed below. */
    private void registerBackCallback() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        android.window.OnBackInvokedCallback cb = this::handleBack;
        backCallback = cb;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb);
    }

    @Override
    protected void onDestroy() {
        if (backCallback != null
                && android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher()
                    .unregisterOnBackInvokedCallback(
                            (android.window.OnBackInvokedCallback)
                                    backCallback);
            backCallback = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        handleBack();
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
        int accent = p.getInt(CatalogStore.KEY_ACCENT, 0);
        int[] overlays = {0, R.style.Accent_Violet, R.style.Accent_Teal,
                R.style.Accent_Pink, R.style.Accent_Orange, R.style.Accent_Green};
        if (accent > 0 && accent < overlays.length) {
            try { getTheme().applyStyle(overlays[accent], true); }
            catch (Throwable ignored) { }
        }
    }

    private boolean betaOn() { return CatalogStore.betaOn(this); }

    // ------------------------------------------------------------------
    // Catalogue
    // ------------------------------------------------------------------

    private void reloadCatalog() {
        CatalogStore.LoadResult r = CatalogStore.loadBest(this);
        catalog = r.catalog;
        catalogFromDownload = r.fromDownload;
        // Every load reconciles the NEW badges against the list:
        // first run seeds silently, a never-before-seen id gets
        // its badge, a removed app's badge is dropped.
        newAppIds = CatalogStore.reconcileNewApps(this, catalog);
    }

    /** Leaving an app's page clears its NEW badge for good. */
    private void clearDetailBadge() {
        if (detailApp != null && newAppIds.contains(detailApp.id)) {
            CatalogStore.clearNewBadge(this, detailApp.id);
            newAppIds.remove(detailApp.id);
        }
    }

    /** The small filled "NEW" pill shown next to a just-arrived app. */
    private TextView newBadge() {
        TextView b = new TextView(this);
        b.setText("NEW");
        b.setTextSize(11);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(attrColor(R.attr.appAccentInk));
        b.setBackgroundResource(R.drawable.pill_new);
        b.setPadding(dp(8), dp(3), dp(8), dp(3));
        return b;
    }

    private Status statusOf(CatalogApp app) {
        PackageInfo info = installedInfo(app.pkg);
        if (info == null) return Status.NOT_INSTALLED;
        return app.versionCodeFor(betaOn()) > info.getLongVersionCode()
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
    // Fresh list on open
    // ------------------------------------------------------------------

    /**
     * The silent catalogue fetch behind "new things appear on
     * their own": run on every cold start, and again when the
     * Hub comes back after a long background stay. NOT paced by
     * the six-hour clock — the list is a few KB, and the rule is
     * that a newly published app or version is simply there when
     * the Hub opens. Online only; any failure quietly keeps the
     * list already on screen. On success the fresh list is
     * already cached by CatalogStore, so we reload it (which
     * also reconciles the NEW badges), stamp the update-check
     * clock — this fetch did the automatic check's job too, so
     * that check will not immediately repeat it — and redraw
     * the page the user is looking at.
     */
    private void fetchFreshListSilently() {
        if (listFetchRunning || updateCheckRunning || manualCheckRunning) return;
        if (!isOnline()) return;
        listFetchRunning = true;
        CatalogStore.fetchForUpdateCheck(this, new CatalogStore.FetchCallback() {
            @Override
            public void onFetched(Catalog fresh) {
                runOnUiThread(() -> {
                    listFetchRunning = false;
                    CatalogStore.setLastUpdateCheck(MainActivity.this,
                            System.currentTimeMillis());
                    reloadCatalog();
                    refreshCurrentPage();
                });
            }

            @Override
            public void onFailed(String plainReason) {
                // Quiet by design: the Hub looks exactly as it did.
                runOnUiThread(() -> listFetchRunning = false);
            }
        });
    }

    // ------------------------------------------------------------------
    // Automatic update checks
    // ------------------------------------------------------------------

    /**
     * One quiet re-check of the remote list, when due (tapping
     * back into the Apps tab; cold starts are covered by the
     * fresh-list fetch above). Rules:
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

    // ------------------------------------------------------------------
    // Manual update checks
    // ------------------------------------------------------------------

    /** Receives the one plain line a manual check ends with. */
    private interface ManualCheckCallback {
        void onManualCheckResult(String line);
    }

    /**
     * The full check, run by hand: fetch the list from the link
     * the checks use (the Settings link, or the built-in one),
     * cache it, reload it, and weigh every app — the Hub itself
     * included — against it. Unlike the automatic check this one
     * ignores the six-hour clock and always reports, in plain
     * words, through the callback. A successful check stamps the
     * clock, so the automatic check does not run again right
     * away; a failed one leaves the clock alone.
     */
    private void runManualUpdateCheck(final ManualCheckCallback cb) {
        if (manualCheckRunning || listFetchRunning || updateCheckRunning) {
            cb.onManualCheckResult("A check is already running — one moment.");
            return;
        }
        if (!isOnline()) {
            cb.onManualCheckResult("You're offline, so no check was run. "
                    + "The Hub works offline; online just makes updates fresher.");
            return;
        }
        manualCheckRunning = true;
        CatalogStore.fetchForUpdateCheck(this, new CatalogStore.FetchCallback() {
            @Override
            public void onFetched(Catalog fresh) {
                runOnUiThread(() -> {
                    manualCheckRunning = false;
                    CatalogStore.setLastUpdateCheck(MainActivity.this,
                            System.currentTimeMillis());
                    reloadCatalog();
                    cb.onManualCheckResult(updateSummaryLine());
                });
            }

            @Override
            public void onFailed(String plainReason) {
                runOnUiThread(() -> {
                    manualCheckRunning = false;
                    cb.onManualCheckResult("Could not check for updates. "
                            + "Check your connection and try again.");
                });
            }
        });
    }

    /** The one-line verdict of a finished manual check. */
    private String updateSummaryLine() {
        int n = updateCount();
        if (n == 0) return "Everything is up to date.";
        String line = n == 1
                ? "1 update is ready — see the Apps tab."
                : n + " updates are ready — see the Apps tab.";
        if (hubUpdateAvailable()) {
            line += " A new version of the Hub itself is ready.";
        }
        return line;
    }

    /** The catalogue's entry for the Hub itself, when it has one. */
    private CatalogApp hubCatalogEntry() {
        for (CatalogApp app : catalog.apps) {
            if (app.pkg.equals(getPackageName())) return app;
        }
        return null;
    }

    /** True when the list offers a newer Hub than the one running. */
    private boolean hubUpdateAvailable() {
        CatalogApp self = hubCatalogEntry();
        return self != null && statusOf(self) == Status.UPDATE;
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
        } catch (Throwable e) {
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
                && app.versionCodeFor(betaOn()) > CatalogStore.skippedVersion(this, app.pkg);
    }

    private View updateCard(final CatalogApp app) {
        LinearLayout c = card();
        c.addView(text("Update found — " + app.name + " v" + app.versionNameFor(betaOn()) + (app.useBeta(betaOn()) ? " (beta)" : ""),
                16, true, R.attr.appInk));
        // What's-new text lives on the app page (expandable),
        // not in this card \u2014 the card is just the action.
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button dl = new Button(this);
        dl.setAllCaps(false);
        dl.setText("Update to version " + app.versionNameFor(betaOn()));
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
        rp.topMargin = dp(10);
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
        CatalogStore.setSkippedVersion(this, app.pkg, app.versionCodeFor(betaOn()));
        toast("Skipped — " + app.name + " v" + app.versionNameFor(betaOn())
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
        releaseAdPlayer();
        setTabBar(false);
        contentRoot.removeAllViews();
        contentTarget = null;
        if (stickyPrimary != null) stickyPrimary.setVisibility(View.GONE);
        mascot = null;

        // Greeting header: a rich gradient card, hosted by the
        // family mini mascot — she waves from the top of the page.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundResource(R.drawable.header_gradient);
        header.setElevation(dp(3));
        header.setPadding(dp(16), dp(10), dp(8), dp(10));
        contentRoot.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout htexts = new LinearLayout(this);
        htexts.setOrientation(LinearLayout.VERTICAL);
        header.addView(htexts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = text("CJ Hub", 25, true, R.attr.appInk);
        title.setTextColor(0xFFFFFFFF);
        htexts.addView(title);
        TextView hsub = text("All CJVFX apps in one place",
                13, false, R.attr.appInk);
        hsub.setTextColor(0xE6FFFFFF);
        LinearLayout.LayoutParams hsp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsp.topMargin = dp(2);
        htexts.addView(hsub, hsp);

        HubMascotView m = new HubMascotView(this);
        header.addView(m, new LinearLayout.LayoutParams(dp(64), dp(64)));
        mascot = m;

        LinearLayout helpRow = new LinearLayout(this);
        helpRow.setOrientation(LinearLayout.HORIZONTAL);
        helpRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tiny = softText(isOnline()
                ? "Works offline \u00B7 online: fresher updates"
                : "Works offline \u2014 online just makes it better",
                12, 0);
        helpRow.addView(tiny, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        helpRow.addView(helpButton(null));
        LinearLayout.LayoutParams hrp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hrp.topMargin = dp(8);
        contentRoot.addView(helpRow, hrp);

        // Start here: the one main action, one tap from home
        // (StartGuide decides which; never a dead button).
        int updates = updateCount();
        int installedOthers = 0;
        CatalogApp firstNotInstalled = null;
        for (CatalogApp app : catalog.apps) {
            if (app.pkg.equals(getPackageName())) continue;
            if (statusOf(app) == Status.NOT_INSTALLED) {
                if (firstNotInstalled == null) firstNotInstalled = app;
            } else {
                installedOthers++;
            }
        }
        final int next = StartGuide.nextAction(catalog.apps.size(),
                installedOthers, updates, queueActive);
        final CatalogApp firstApp = firstNotInstalled;
        final Button startBtn = new Button(this);
        startBtn.setAllCaps(false);
        startBtn.setTextSize(16);
        startBtn.setBackgroundResource(R.drawable.btn_primary);
        startBtn.setTextColor(attrColor(R.attr.appAccentInk));
        startBtn.setText(StartGuide.nextLabel(next, updates,
                firstApp == null ? null : firstApp.name));
        startBtn.setOnClickListener(v -> {
            if (next == StartGuide.STOP_UPDATE_ALL) {
                updateQueue.clear();
                queueActive = false;
                queueAwaitingReturn = false;
                toast("Stopped. Apps already updated stay updated.");
                showAppsPage(false);
            } else if (next == StartGuide.UPDATE_ALL) {
                startUpdateAll();
            } else if (next == StartGuide.INSTALL_FIRST && firstApp != null) {
                onUpdateDownload(firstApp);
            } else {
                if (manualCheckRunning) return;
                startBtn.setText(StartGuide.LABEL_CHECKING);
                startBtn.setEnabled(false);
                runManualUpdateCheck(line -> {
                    toast(line);
                    if (!downloading && detailApp == null && !onSettings) {
                        showAppsPage(false);
                    } else {
                        startBtn.setText(StartGuide.LABEL_CHECK);
                        startBtn.setEnabled(true);
                    }
                });
            }
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.topMargin = dp(8);
        contentRoot.addView(startBtn, sblp);

        // Empty list: say why, and offer the way out right here.
        if (catalog.apps.isEmpty()) {
            LinearLayout empty = card();
            empty.addView(text(StartGuide.EMPTY_TITLE, 16, true, R.attr.appInk));
            Button emptyBtn = softButton(StartGuide.LABEL_CHECK);
            emptyBtn.setOnClickListener(v -> {
                if (manualCheckRunning) return;
                emptyBtn.setText(StartGuide.LABEL_CHECKING);
                emptyBtn.setEnabled(false);
                runManualUpdateCheck(line -> {
                    toast(line);
                    if (!downloading && detailApp == null && !onSettings) {
                        showAppsPage(false);
                    } else {
                        emptyBtn.setText(StartGuide.LABEL_CHECK);
                        emptyBtn.setEnabled(true);
                    }
                });
            });
            empty.addView(emptyBtn, fullWidth(8));
            addSpaced(empty, 8);
        }

        for (CatalogApp app : catalog.apps) {
            if (updatePromptWanted(app)) {
                addSpaced(updateCard(app), 8);
            }
        }

        for (CatalogApp app : catalog.apps) {
            addSpaced(appRow(app), 8);
        }

        String src = catalogFromDownload
                ? "App list: the downloaded copy"
                : "App list: built into the Hub";
        if (!catalog.updated.isEmpty()) src += " · " + catalog.updated;
        TextView foot = softText(src, 12, 10);
        foot.setGravity(Gravity.CENTER);
        contentRoot.addView(foot);

        // Check for updates: the same full check as Settings',
        // one tap away. While it runs the label says so;
        // when it lands, the page is redrawn with the fresh list
        // and the verdict arrives as a toast.
        final TextView refresh = new TextView(this);
        refresh.setText(StartGuide.LABEL_CHECK);
        refresh.setTextSize(14.5f);
        refresh.setTypeface(Typeface.DEFAULT_BOLD);
        refresh.setTextColor(attrColor(R.attr.appAccent));
        refresh.setGravity(Gravity.CENTER);
        refresh.setClickable(true);
        refresh.setPadding(0, dp(6), 0, dp(6));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        if (!catalog.apps.isEmpty()) contentRoot.addView(refresh, rlp);
        refresh.setOnClickListener(v -> {
            if (manualCheckRunning) return;
            refresh.setText(StartGuide.LABEL_CHECKING);
            refresh.setEnabled(false);
            runManualUpdateCheck(line -> {
                toast(line);
                // Still on the list page? Redraw it with the
                // fresh list (this also restores the button).
                if (!downloading && detailApp == null && !onSettings) {
                    showAppsPage(false);
                } else {
                    refresh.setText(StartGuide.LABEL_CHECK);
                    refresh.setEnabled(true);
                }
            });
        });

        finishPage(animate);
    }

    private View appRow(final CatalogApp app) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.card_bg);
        row.setElevation(dp(2));
        row.setPadding(dp(12), dp(9), dp(8), dp(9));
        row.setClickable(true);

        ImageView icon = new ImageView(this);
        bindIcon(icon, app);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(44), dp(44));
        row.addView(icon, ip);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = dp(11);
        row.addView(texts, tp);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(text(app.name, 16, true, R.attr.appInk));
        if (newAppIds.contains(app.id)) {
            TextView badge = newBadge();
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = dp(8);
            nameRow.addView(badge, blp);
        }
        texts.addView(nameRow);
        TextView tag = softText(app.tagline, 13, 1);
        tag.setMaxLines(1);
        tag.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(tag);
        texts.addView(statusChip(app, 4));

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
        chip.setPadding(dp(8), dp(2), dp(8), dp(2));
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
        lastRootBackAtMs = 0;
        navFromRight = true;
        detailApp = app;
        onSettings = false;
        releaseAdPlayer();
        setTabBar(false);
        contentRoot.removeAllViews();
        contentTarget = null;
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
        back.setPadding(0, dp(2), dp(8), dp(6));
        back.setOnClickListener(v -> {
            clearDetailBadge();
            showAppsPage(true);
        });
        LinearLayout backRow = new LinearLayout(this);
        backRow.setOrientation(LinearLayout.HORIZONTAL);
        backRow.setGravity(Gravity.CENTER_VERTICAL);
        backRow.addView(back, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        backRow.addView(helpButton(app));
        contentRoot.addView(backRow);

        // Header.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        bindIcon(icon, app);
        head.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams htp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htp.leftMargin = dp(12);
        head.addView(ht, htp);
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(text(app.name, 21, true, R.attr.appInk));
        if (newAppIds.contains(app.id)) {
            TextView badge = newBadge();
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = dp(10);
            nameRow.addView(badge, blp);
        }
        ht.addView(nameRow);
        ht.addView(softText(app.tagline, 13.5f, 2));
        contentRoot.addView(head);

        // Status line.
        Status status = statusOf(app);
        PackageInfo installed = installedInfo(app.pkg);
        String statusLine;
        switch (status) {
            case UPDATE:
                statusLine = "Update available — version " + app.versionNameFor(betaOn()) + (app.useBeta(betaOn()) ? " (beta)" : "")
                        + " (you have " + (installed != null ? installed.versionName : "?") + ")";
                break;
            case INSTALLED:
                statusLine = "Installed — version "
                        + (installed != null ? installed.versionName : app.versionNameFor(betaOn()));
                break;
            default:
                statusLine = "Not installed yet";
                break;
        }
        TextView st = softText(statusLine, 13.5f, 6);
        contentRoot.addView(st);

        // Update prompt card — only for an update the user has
        // not already skipped (see updatePromptWanted).
        if (updatePromptWanted(app)) {
            LinearLayout.LayoutParams ucp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ucp.topMargin = dp(8);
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
        pp.topMargin = dp(8);
        contentRoot.addView(primary, pp);
        dlPrimary = primary;

        if (status == Status.INSTALLED) {
            primary.setText(StartGuide.LABEL_OPEN);
            primary.setOnClickListener(v -> openApp(app));
        } else {
            primary.setText(status == Status.UPDATE
                    ? "Update to version " + app.versionNameFor(betaOn()) : StartGuide.LABEL_INSTALL);
            primary.setOnClickListener(v -> onInstallTapped(app));
        }

        // Sticky primary: same action, pinned above the tab bar
        // so it never scrolls away.
        if (stickyPrimary != null) {
            stickyPrimary.setText(primary.getText());
            stickyPrimary.setEnabled(true);
            stickyPrimary.setVisibility(View.VISIBLE);
            stickyPrimary.setOnClickListener(v -> primary.performClick());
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
            cancel.setEnabled(false);
            cancel.setText("Cancelling…");
            if (dlText != null) dlText.setText("Cancelling…");
        });
        dl.addView(cancel, fullWidth(8));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        contentRoot.addView(dl, dlp);
        dlBlock = dl;
        dlBar = bar;
        dlText = dt;

        // Secondary actions, side by side.
        LinearLayout secRow = new LinearLayout(this);
        secRow.setOrientation(LinearLayout.HORIZONTAL);
        if (status == Status.UPDATE) {
            Button open = softButton(StartGuide.LABEL_OPEN);
            open.setOnClickListener(v -> openApp(app));
            secRow.addView(open, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        Button fromFile = softButton("Install from a file");
        fromFile.setOnClickListener(v -> pickApkFile());
        LinearLayout.LayoutParams ffp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (secRow.getChildCount() > 0) ffp.leftMargin = dp(8);
        secRow.addView(fromFile, ffp);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        secLp.topMargin = dp(8);
        contentRoot.addView(secRow, secLp);

        // Sections: expandable, closed by default. How-to steps
        // live in the Help button, not on this page.
        contentTarget = expandable("About this app", false);
        bodyCard(app.description);
        if (!app.video.isEmpty() || !app.screenshots.isEmpty()) {
            contentTarget = expandable("Watch & screenshots", false);
            if (!app.video.isEmpty()) buildVideoBlock(app);
            if (!app.screenshots.isEmpty()) buildScreenshotStrip(app);
        }
        if (!app.why.isEmpty()) {
            contentTarget = expandable("Why you need it", false);
            LinearLayout whyCard = card();
            for (int i = 0; i < app.why.size(); i++) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.addView(text("\u2022", 15, true, R.attr.appAccent));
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
            addSpaced(whyCard, 6);
        }
        if (!app.whatsNewFor(betaOn()).isEmpty()) {
            contentTarget = expandable("What's new in version "
                    + app.versionNameFor(betaOn())
                    + (app.useBeta(betaOn()) ? " (beta)" : ""), false);
            bodyCard(app.whatsNewFor(betaOn()));
        }
        contentTarget = expandable("Details", false);
        LinearLayout details = card();
        details.addView(detailRow("Version", app.versionNameFor(betaOn())
                + (app.useBeta(betaOn()) ? " (beta channel)" : "")));
        if (app.apkSizeFor(betaOn()) > 0) {
            details.addView(detailRow("Download size (APK)",
                    formatBytes(app.apkSizeFor(betaOn()))));
        }
        addStorageRows(details, app);
        if (!app.minAndroid.isEmpty()) {
            details.addView(detailRow("Needs", "Android " + app.minAndroid + " or newer"));
        }
        addSpaced(details, 6);
        contentTarget = null;

        Button report = softButton("Report a problem");
        report.setOnClickListener(v -> FeedbackReport.show(
                this, "CJ Hub", "Report a problem", app.name));
        contentRoot.addView(report, fullWidth(10));

        finishPage(animate);
    }

    /** Sizes/storage rows for the Details card + cache actions.
     *  Installed size comes from the app's own APK files; data and
     *  cache sizes come from StorageStatsManager when Android
     *  allows reading them (it often requires usage access for
     *  other apps — then we say so instead of guessing). Cache
     *  clearing: the Hub can clear only its own cache directly;
     *  for other apps the honest route is their App info page. */
    private void addStorageRows(LinearLayout details, final CatalogApp app) {
        try {
            PackageInfo info = installedInfo(app.pkg);
            if (info != null && info.applicationInfo != null) {
                ApplicationInfo ai = info.applicationInfo;
                long installed = fileSize(ai.sourceDir);
                if (ai.splitSourceDirs != null) {
                    for (String s : ai.splitSourceDirs) installed += fileSize(s);
                }
                if (installed > 0) {
                    details.addView(detailRow("Installed size", formatBytes(installed)));
                }
                long[] stats = storageStats(app.pkg, ai.uid);
                if (stats != null) {
                    details.addView(detailRow("App data", formatBytes(stats[0])));
                    details.addView(detailRow("Cache", formatBytes(stats[1])));
                } else if (!app.pkg.equals(getPackageName())) {
                    details.addView(detailRow("Data & cache",
                            "Not readable without usage access"));
                }
            }
            File downloaded = new File(ApkProvider.downloadDir(this), app.id + ".apk");
            if (downloaded.isFile()) {
                details.addView(detailRow("Downloaded APK on phone",
                        formatBytes(downloaded.length())));
            }
        } catch (Throwable ignored) { }
        if (installedInfo(app.pkg) != null) {
            boolean own = app.pkg.equals(getPackageName());
            Button clear = softButton(own ? "Clear Hub cache" : "Clear cache (opens App info)");
            clear.setOnClickListener(v -> {
                if (own) {
                    long freed = clearOwnCache();
                    toast(freed > 0 ? "Cleared " + formatBytes(freed) + " of cache."
                            : "Cache is already empty.");
                    showDetailPage(app, false);
                } else {
                    toast("Tap Storage, then Clear cache.");
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + app.pkg)));
                    } catch (Throwable e) {
                        toast("App info could not be opened.");
                    }
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(12);
            details.addView(clear, clp);
        }
    }

    private static long fileSize(String path) {
        try { return path == null ? 0 : new File(path).length(); }
        catch (Throwable e) { return 0; }
    }

    /** {dataBytes, cacheBytes} or null when Android won't say. */
    private long[] storageStats(String pkg, int uid) {
        try {
            StorageStatsManager sm = (StorageStatsManager)
                    getSystemService(Context.STORAGE_STATS_SERVICE);
            if (sm == null) return null;
            StorageStats s = sm.queryStatsForPackage(
                    android.os.storage.StorageManager.UUID_DEFAULT, pkg,
                    android.os.Process.myUserHandle());
            return new long[]{s.getDataBytes(), s.getCacheBytes()};
        } catch (Throwable e) {
            return null;
        }
    }

    private long clearOwnCache() {
        long freed = 0;
        try {
            freed += deleteTree(getCacheDir());
            File ext = getExternalCacheDir();
            if (ext != null) freed += deleteTree(ext);
        } catch (Throwable ignored) { }
        return freed;
    }

    private static long deleteTree(File f) {
        long freed = 0;
        try {
            if (f == null || !f.exists()) return 0;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) for (File k : kids) freed += deleteTree(k);
                return freed;
            }
            long len = f.length();
            return f.delete() ? len : 0;
        } catch (Throwable e) {
            return freed;
        }
    }

    // ------------------------------------------------------------------
    // Ad video
    // ------------------------------------------------------------------

    /**
     * The ad-video block on a detail page, between "About this
     * app" and the screenshots: a dark, rounded card with a
     * 9:16 frame — the shape the ads are made in. Until tapped
     * it is a poster (the app's icon, a drawn play badge, and
     * the line "Watch the ad"); tapping streams
     * the entry's video in place, with the player's own
     * transport bar (play/pause, seek, \u00b110 seconds) laid
     * into the card itself. The video is never
     * downloaded to keep and never bundled — it streams from
     * the catalogue's link, so the Hub stays tiny. A stream
     * that fails trades the poster for one plain line. Leaving
     * the page (or the Hub) releases the player — see
     * releaseAdPlayer().
     */
    private void buildVideoBlock(final CatalogApp app) {
        final FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundResource(R.drawable.video_bg);
        frame.setClipToOutline(true);
        frame.setElevation(dp(2));
        // Fixed size from the start: as wide as the page content
        // (screen minus the page padding), 9:16 tall — the shape
        // the ads are made in. The old build resized the card in
        // a layout listener after the fact; every scroll then
        // re-measured the player and its anchored controller,
        // which is what made pause and seek stick and lag.
        int frameW = getResources().getDisplayMetrics().widthPixels - dp(32);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                frameW, Math.round(frameW * 16f / 9f));
        fp.topMargin = dp(8);
        fp.gravity = Gravity.CENTER_HORIZONTAL;
        (contentTarget != null ? contentTarget : contentRoot).addView(frame, fp);

        final VideoView video = new VideoView(this);
        video.setVisibility(View.INVISIBLE);
        video.setFocusable(false);
        frame.addView(video, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        adVideo = video;
        adVideoAppId = app.id;

        final ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        spinner.setVisibility(View.GONE);
        FrameLayout.LayoutParams spp = new FrameLayout.LayoutParams(dp(42), dp(42));
        spp.gravity = Gravity.CENTER;
        frame.addView(spinner, spp);

        // The poster.
        final LinearLayout poster = new LinearLayout(this);
        poster.setOrientation(LinearLayout.VERTICAL);
        poster.setGravity(Gravity.CENTER);
        poster.setClickable(true);
        frame.addView(poster, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView icon = new ImageView(this);
        bindIcon(icon, app);
        poster.addView(icon, new LinearLayout.LayoutParams(dp(84), dp(84)));

        FrameLayout badge = new FrameLayout(this);
        badge.setBackgroundResource(R.drawable.play_badge);
        ImageView tri = new ImageView(this);
        tri.setImageResource(R.drawable.ic_play);
        FrameLayout.LayoutParams trp = new FrameLayout.LayoutParams(dp(26), dp(26));
        trp.gravity = Gravity.CENTER;
        trp.leftMargin = dp(3); // the triangle's weight sits left; nudge it centred
        badge.addView(tri, trp);
        LinearLayout.LayoutParams bap = new LinearLayout.LayoutParams(dp(58), dp(58));
        bap.topMargin = dp(18);
        bap.gravity = Gravity.CENTER_HORIZONTAL;
        poster.addView(badge, bap);

        TextView invite = new TextView(this);
        invite.setText("Watch the ad");
        invite.setTextSize(15);
        invite.setTypeface(Typeface.DEFAULT_BOLD);
        invite.setTextColor(0xFFFFFFFF);
        invite.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ivp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ivp.topMargin = dp(14);
        poster.addView(invite, ivp);

        // The one plain line a failed stream leaves behind.
        final TextView failed = new TextView(this);
        failed.setText("Video could not load \u2014 check your connection");
        failed.setTextSize(14);
        failed.setTextColor(0xFFFFFFFF);
        failed.setGravity(Gravity.CENTER);
        failed.setPadding(dp(24), 0, dp(24), 0);
        failed.setVisibility(View.GONE);
        failed.setClickable(true);
        frame.addView(failed, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        // The transport bar: the player's own controls, laid out
        // INSIDE the card along its bottom edge. They are ordinary
        // views in the page, so they scroll with the card as one
        // unit — nothing floats, nothing is anchored to a moving
        // view, and a tap lands on the player the same moment it
        // is made.
        final LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundResource(R.drawable.video_transport_bg);
        bar.setPadding(dp(10), dp(14), dp(10), dp(7));
        bar.setVisibility(View.GONE);
        FrameLayout.LayoutParams tbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.gravity = Gravity.BOTTOM;
        frame.addView(bar, tbp);

        final ImageView btnPlay = new ImageView(this);
        btnPlay.setImageResource(R.drawable.ic_pause);
        btnPlay.setClickable(true);
        btnPlay.setPadding(dp(6), dp(6), dp(6), dp(6));
        bar.addView(btnPlay, new LinearLayout.LayoutParams(dp(38), dp(38)));

        final TextView btnBack = new TextView(this);
        btnBack.setText("-10s");
        btnBack.setTextSize(13);
        btnBack.setTypeface(Typeface.DEFAULT_BOLD);
        btnBack.setTextColor(0xFFFFFFFF);
        btnBack.setGravity(Gravity.CENTER);
        btnBack.setClickable(true);
        btnBack.setPadding(dp(4), dp(6), dp(4), dp(6));
        bar.addView(btnBack, new LinearLayout.LayoutParams(dp(44), dp(38)));

        final SeekBar seek = new SeekBar(this);
        LinearLayout.LayoutParams skp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(seek, skp);

        final TextView btnFwd = new TextView(this);
        btnFwd.setText("+10s");
        btnFwd.setTextSize(13);
        btnFwd.setTypeface(Typeface.DEFAULT_BOLD);
        btnFwd.setTextColor(0xFFFFFFFF);
        btnFwd.setGravity(Gravity.CENTER);
        btnFwd.setClickable(true);
        btnFwd.setPadding(dp(4), dp(6), dp(4), dp(6));
        bar.addView(btnFwd, new LinearLayout.LayoutParams(dp(44), dp(38)));

        final TextView timeLabel = new TextView(this);
        timeLabel.setText("0:00 / 0:00");
        timeLabel.setTextSize(12);
        timeLabel.setTextColor(0xFFFFFFFF);
        bar.addView(timeLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // The bar fades away a few seconds into playback and a
        // tap on the video brings it back.
        final Runnable hideBar = () -> {
            if (video.isPlaying()) bar.setVisibility(View.GONE);
        };
        adHideBar = hideBar;
        final Runnable showBar = () -> {
            bar.setVisibility(View.VISIBLE);
            if (adUiHandler != null) {
                adUiHandler.removeCallbacks(hideBar);
                adUiHandler.postDelayed(hideBar, 3500);
            }
        };

        btnPlay.setOnClickListener(v -> {
            if (video.isPlaying()) {
                video.pause();
                btnPlay.setImageResource(R.drawable.ic_play);
                showBar.run();
            } else {
                video.start();
                btnPlay.setImageResource(R.drawable.ic_pause);
                showBar.run();
            }
        });
        btnBack.setOnClickListener(v -> {
            video.seekTo(Math.max(0, video.getCurrentPosition() - 10000));
            showBar.run();
        });
        btnFwd.setOnClickListener(v -> {
            int dur = video.getDuration();
            int to = video.getCurrentPosition() + 10000;
            video.seekTo(dur > 0 ? Math.min(dur, to) : to);
            showBar.run();
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    timeLabel.setText(formatVideoTime(progress)
                            + " / " + formatVideoTime(sb.getMax()));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                adSeeking = true;
                // The drag belongs to the seek bar alone: the page
                // must not scroll out from under the thumb.
                scrollMain.requestDisallowInterceptTouchEvent(true);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                adSeeking = false;
                scrollMain.requestDisallowInterceptTouchEvent(false);
                video.seekTo(sb.getProgress());
                showBar.run();
            }
        });
        video.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (bar.getVisibility() == View.VISIBLE) {
                    bar.setVisibility(View.GONE);
                } else {
                    showBar.run();
                }
            }
            return false;
        });

        final Runnable startPlayback = () -> {
            poster.setVisibility(View.GONE);
            failed.setVisibility(View.GONE);
            spinner.setVisibility(View.VISIBLE);
            video.setVisibility(View.VISIBLE);
            btnPlay.setImageResource(R.drawable.ic_pause);
            // (Re-)setting the address also resets a player left
            // in its error state by a failed attempt, so a retry
            // from the failure line starts clean.
            video.setVideoURI(Uri.parse(app.video));
            video.start();
            showBar.run();
        };
        poster.setOnClickListener(v -> startPlayback.run());
        failed.setOnClickListener(v -> startPlayback.run());

        video.setOnPreparedListener(mp -> {
            spinner.setVisibility(View.GONE);
            seek.setMax(Math.max(0, mp.getDuration()));
            // Coming back to a half-watched ad resumes it where
            // it was left — never a restart from zero.
            if (app.id.equals(adSavedAppId) && adSavedPosition > 0) {
                video.seekTo(adSavedPosition);
                adSavedPosition = 0;
                adSavedAppId = null;
            }
            startAdUiTicker(video, seek, timeLabel, btnPlay);
            showBar.run();
        });
        video.setOnInfoListener((mp, what, extra) -> {
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                spinner.setVisibility(View.VISIBLE);
            } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                spinner.setVisibility(View.GONE);
            }
            return false;
        });
        video.setOnErrorListener((mp, what, extra) -> {
            spinner.setVisibility(View.GONE);
            stopAdUiTicker();
            bar.setVisibility(View.GONE);
            video.setVisibility(View.INVISIBLE);
            poster.setVisibility(View.GONE);
            failed.setVisibility(View.VISIBLE);
            return true;
        });
        video.setOnCompletionListener(mp -> {
            // Back to the poster, ready to watch again.
            stopAdUiTicker();
            adSavedPosition = 0;
            adSavedAppId = null;
            bar.setVisibility(View.GONE);
            video.setVisibility(View.INVISIBLE);
            poster.setVisibility(View.VISIBLE);
        });
    }

    private String formatVideoTime(int ms) {
        int totalSec = Math.max(0, ms / 1000);
        return (totalSec / 60) + ":" + String.format(java.util.Locale.US, "%02d", totalSec % 60);
    }

    /** The once-a-half-second heartbeat that keeps the transport
     *  bar honest while the ad plays: position, time label and
     *  the play/pause face. It never fights the viewer's thumb —
     *  while a seek drag is on, it stands aside. */
    private void startAdUiTicker(final VideoView video, final SeekBar seek,
                                 final TextView timeLabel, final ImageView btnPlay) {
        stopAdUiTicker();
        if (adUiHandler == null) adUiHandler = new android.os.Handler(getMainLooper());
        adUiTick = new Runnable() {
            @Override
            public void run() {
                if (adVideo != video) return;
                if (!adSeeking) {
                    seek.setProgress(video.getCurrentPosition());
                    timeLabel.setText(formatVideoTime(video.getCurrentPosition())
                            + " / " + formatVideoTime(video.getDuration()));
                }
                btnPlay.setImageResource(video.isPlaying()
                        ? R.drawable.ic_pause : R.drawable.ic_play);
                adUiHandler.postDelayed(this, 500);
            }
        };
        adUiHandler.post(adUiTick);
    }

    private void stopAdUiTicker() {
        if (adUiHandler != null) {
            if (adUiTick != null) adUiHandler.removeCallbacks(adUiTick);
            if (adHideBar != null) adUiHandler.removeCallbacks(adHideBar);
        }
        adUiTick = null;
        adSeeking = false;
    }

    /**
     * Stops and releases the ad player, wherever it is: called
     * whenever a page is built (Apps, Settings, another detail
     * page) and when the Hub pauses, so a video can never keep
     * playing — or hold its stream — after its page is gone.
     */
    private void releaseAdPlayer() {
        stopAdUiTicker();
        if (adVideo != null) {
            try {
                // Remember where the viewer left this ad, so
                // coming back to the page resumes it there.
                int pos = adVideo.getCurrentPosition();
                if (pos > 0 && adVideoAppId != null) {
                    adSavedPosition = pos;
                    adSavedAppId = adVideoAppId;
                }
                adVideo.stopPlayback();
            } catch (Exception ignored) {
            }
            adVideo = null;
            adVideoAppId = null;
        }
    }

    // ------------------------------------------------------------------
    // Screenshots
    // ------------------------------------------------------------------

    /**
     * The catalogue's screenshots are full phone captures, so
     * each one carries the phone's status bar — clock, signal
     * and battery icons — in its top strip, about 7% of the
     * picture's height. The Hub crops that strip away at display
     * time, in the strip and in the full-screen viewer alike:
     * the picture is drawn with its top 7% shifted above the
     * frame. The image files and the catalogue are never touched,
     * and the same 7% rule is used for every picture.
     */
    private static final float SHOT_TOP_CROP = 0.07f;

    /**
     * The matrix that draws bmp inside a frameW × frameH frame
     * with the status-bar strip cropped out: the part of the
     * picture below the top SHOT_TOP_CROP is scaled to fit the
     * frame and centred in it, and the strip itself lands above
     * the frame's top edge, where the frame clips it away.
     */
    private static Matrix croppedShotMatrix(Bitmap bmp, int frameW, int frameH) {
        float visibleH = bmp.getHeight() * (1f - SHOT_TOP_CROP);
        float scale = Math.min(frameW / (float) bmp.getWidth(), frameH / visibleH);
        float dx = (frameW - bmp.getWidth() * scale) / 2f;
        float dy = (frameH - visibleH * scale) / 2f
                - SHOT_TOP_CROP * bmp.getHeight() * scale;
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        return m;
    }

    /**
     * The catalogue's screenshot strip, between the description
     * and the tutorial. The holder is placed now (so the sections
     * after it land in the right order), but the header and strip
     * only appear inside it once the first picture has actually
     * loaded — a picture that fails simply never appears, and a
     * fully offline page shows no empty section.
     */
    private void buildScreenshotStrip(final CatalogApp app) {
        final LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setVisibility(View.GONE);
        (contentTarget != null ? contentTarget : contentRoot)
                .addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView t = text("Screenshots", 16, true, R.attr.appInk);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(2);
        holder.addView(t, lp);

        final HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipToPadding(false);
        final LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(0, dp(2), 0, dp(2));
        scroller.addView(strip);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(8);
        holder.addView(scroller, sp);

        // One slot per picture, laid out in catalogue order up
        // front: pictures fill their own slot whenever they
        // arrive, so a fast later picture can never jump ahead
        // of a slow earlier one. A picture that fails leaves its
        // slot empty and invisible; if none load, the whole
        // section stays hidden.
        for (final String url : app.screenshots) {
            final FrameLayout slot = new FrameLayout(this);
            slot.setVisibility(View.GONE);
            strip.addView(slot, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            Bitmap cached = ImageCache.get(url);
            if (cached != null) {
                fillShot(holder, slot, cached);
            } else {
                ImageCache.load(url, bmp -> {
                    if (bmp != null) fillShot(holder, slot, bmp);
                });
            }
        }
    }

    private void fillShot(LinearLayout holder, FrameLayout slot, Bitmap bmp) {
        holder.setVisibility(View.VISIBLE);
        slot.setVisibility(View.VISIBLE);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.MATRIX);
        iv.setBackgroundResource(R.drawable.shot_bg);
        iv.setClipToOutline(true);
        iv.setClickable(true);
        // The tile keeps the strip's fixed height; its width
        // follows the cropped picture's shape — full width over
        // the height below the status bar — and the matrix draws
        // the picture with that strip above the tile (see
        // croppedShotMatrix). The rounded corners come from the
        // background's outline, as before.
        int tileH = dp(200);
        float visibleH = bmp.getHeight() * (1f - SHOT_TOP_CROP);
        int tileW = Math.round(tileH * bmp.getWidth() / visibleH);
        iv.setImageMatrix(croppedShotMatrix(bmp, tileW, tileH));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileW, tileH);
        lp.rightMargin = dp(10);
        iv.setLayoutParams(lp);
        iv.setOnClickListener(v -> showShotViewer(bmp));
        slot.addView(iv);
        UiAnim.pressable(iv);
    }

    /** One screenshot, large: tap anywhere to close. The same
     *  status-bar crop as the strip applies here too. */
    private void showShotViewer(final Bitmap bmp) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        shotViewer = dialog;
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (shotViewer == dialog) shotViewer = null;
        });
        final ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.MATRIX);
        iv.setBackgroundColor(0xFF000000);
        iv.setClickable(true);
        iv.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(iv);
        // The matrix needs the view's real size, which only
        // exists once the dialog has laid out: fit the cropped
        // picture on the first layout, then stop listening.
        iv.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        iv.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        if (iv.getWidth() > 0 && iv.getHeight() > 0) {
                            iv.setImageMatrix(croppedShotMatrix(
                                    bmp, iv.getWidth(), iv.getHeight()));
                        }
                    }
                });
        dialog.show();
    }

    /** Opens the public issues page both feedback buttons point at. */
    private void openIssues() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES_URL)));
        } catch (Exception e) {
            toast("No browser was found on this phone.");
        }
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
        lastRootBackAtMs = 0;
        releaseAdPlayer();
        setTabBar(true);
        contentRoot.removeAllViews();
        contentTarget = null;
        if (stickyPrimary != null) stickyPrimary.setVisibility(View.GONE);
        mascot = null;
        updateCheckStatus = null;
        updateCheckButton = null;
        silentRootStatus = null;
        silentShizukuStatus = null;
        silentShizukuGuide = null;
        silentRootGuide = null;
        silentShizukuNote = null;
        silentRootNote = null;

        LinearLayout setHead = new LinearLayout(this);
        setHead.setOrientation(LinearLayout.HORIZONTAL);
        setHead.setGravity(Gravity.CENTER_VERTICAL);
        setHead.addView(text("Settings", 28, true, R.attr.appInk),
                new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        setHead.addView(helpButton(null));
        contentRoot.addView(setHead);

        section("Updates");
        LinearLayout updatesCard = card();
        final TextView updStatus = softText("", 13.5f, 8);
        Button updCheck = softButton(StartGuide.LABEL_CHECK);
        updCheck.setOnClickListener(v -> {
            if (manualCheckRunning) return;
            if (updateCheckButton != null) updateCheckButton.setEnabled(false);
            if (updateCheckStatus != null) updateCheckStatus.setText(StartGuide.LABEL_CHECKING);
            runManualUpdateCheck(line -> {
                if (updateCheckStatus != null) updateCheckStatus.setText(line);
                if (updateCheckButton != null) updateCheckButton.setEnabled(true);
            });
        });
        updatesCard.addView(updCheck, fullWidth(10));
        int pending = updateCount();
        if (pending > 0 && !queueActive) {
            Button allBtn = softButton("Update all (" + pending + ")");
            allBtn.setOnClickListener(v -> startUpdateAll());
            updatesCard.addView(allBtn, fullWidth(8));
            updatesCard.addView(softText("Android confirms each install.",
                    12.5f, 6));
        }
        updatesCard.addView(updStatus);
        updateCheckStatus = updStatus;
        updateCheckButton = updCheck;
        addSpaced(updatesCard, 6);

        contentTarget = expandable("Look & feel", false);
        section("Appearance");
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackgroundResource(R.drawable.seg_track);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        SharedPreferences prefs = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
        int mode = prefs.getInt(CatalogStore.KEY_APPEARANCE, 0);
        String[] labels = {"System", "Light", "Dark"};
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

        section("Accent color");
        LinearLayout accentCard = card();
        String[] accentNames = {"Blue", "Violet", "Teal", "Pink", "Orange", "Green"};
        int[] accentColors = {0xFF007AFF, 0xFF7D4CDB, 0xFF00897B,
                0xFFD6336C, 0xFFE8590C, 0xFF2B8A3E};
        int accentNow = prefs.getInt(CatalogStore.KEY_ACCENT, 0);
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < accentNames.length; i++) {
            final int which = i;
            TextView sw = new TextView(this);
            sw.setText(i == accentNow ? "\u2713" : "");
            sw.setTextColor(0xFFFFFFFF);
            sw.setTypeface(Typeface.DEFAULT_BOLD);
            sw.setGravity(Gravity.CENTER);
            sw.setContentDescription(accentNames[i]);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(accentColors[i]);
            if (i == accentNow) circle.setStroke(dp(3), attrColor(R.attr.appInk));
            sw.setBackground(circle);
            sw.setClickable(true);
            LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(dp(42), dp(42));
            if (i > 0) swp.leftMargin = dp(10);
            sw.setOnClickListener(v -> {
                prefs.edit().putInt(CatalogStore.KEY_ACCENT, which).apply();
                recreate();
            });
            swatches.addView(sw, swp);
        }
        accentCard.addView(swatches);
        accentCard.addView(softText("Now: " + accentNames[Math.max(0,
                Math.min(accentNow, accentNames.length - 1))], 13, 8));
        addSpaced(accentCard, 8);

        section("Feel");
        LinearLayout feel = card();
        feel.addView(toggleRow("Haptics",
                "A small vibration when you tap buttons and rows.",
                CatalogStore.KEY_HAPTICS, true, null));
        feel.addView(toggleRow("Beta channel",
                "Offer beta builds when published. Betas can be rough.",
                CatalogStore.KEY_BETA, false,
                () -> { reloadCatalog(); toast(betaOn()
                        ? "Beta channel on." : "Beta channel off \u2014 stable versions."); }));
        addSpaced(feel, 6);
        contentTarget = expandable("Advanced", false);
        section("App list link");
        LinearLayout linkCard = card();
        linkCard.addView(text("Leave empty for the CJVFX app list. "
                + "Details are in Help.", 13, false, R.attr.appInkSoft));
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
        Button check = softButton("Check this link now");
        check.setOnClickListener(v -> {
            prefs.edit().putString(CatalogStore.KEY_REMOTE_URL,
                    url.getText().toString().trim()).apply();
            if (CatalogStore.remoteUrl(MainActivity.this).isEmpty()) {
                linkStatus.setText("No link is set — the CJVFX app list is in use.");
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

        buildSilentSection();

        section("Crash report");
        LinearLayout crash = card();
        final String report = CrashReport.read(this);
        if (report == null) {
            crash.addView(text("No crash report stored. Reports stay "
                    + "on this phone only.", 13, false, R.attr.appInkSoft));
        } else {
            crash.addView(text("A crash report is stored on this "
                    + "phone. Nothing was sent.", 13, false, R.attr.appInkSoft));
            String preview = report.length() > 600
                    ? report.substring(0, 600) + "\u2026" : report;
            crash.addView(softText(preview, 12.5f, 10));
            Button copy = softButton("Copy crash report");
            copy.setOnClickListener(v -> {
                try {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("CJ Hub crash report", report));
                    toast("Crash report copied.");
                } catch (Throwable e) {
                    toast("Copy did not work on this phone.");
                }
            });
            crash.addView(copy, fullWidth(10));
            Button share = softButton("Share crash report");
            share.setOnClickListener(v -> {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "CJ Hub crash report");
                    send.putExtra(Intent.EXTRA_TEXT, report);
                    startActivity(Intent.createChooser(send, "Share crash report"));
                } catch (Throwable e) {
                    toast("No app to share with was found.");
                }
            });
            crash.addView(share, fullWidth(8));
            Button clearCrash = softButton("Clear crash report");
            clearCrash.setOnClickListener(v -> {
                CrashReport.clear(this);
                toast("Crash report cleared.");
                showSettingsPage(false);
            });
            crash.addView(clearCrash, fullWidth(8));
        }
        addSpaced(crash, 8);

        contentTarget = expandable("About & feedback", false);
        LinearLayout about = card();
        about.addView(text("CJ Hub", 17, true, R.attr.appInk));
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
        about.addView(softText("CJVFX · Gx Galaxy by ZGDNEXT", 13, 2));
        addSpaced(about, 8);

        LinearLayout feedback = card();
        Button reportProblem = softButton("Report a problem");
        reportProblem.setOnClickListener(v -> FeedbackReport.show(
                this, "CJ Hub"));
        feedback.addView(reportProblem, fullWidth(10));
        Button sendFeedback = softButton("Send feedback");
        sendFeedback.setOnClickListener(v -> FeedbackReport.show(
                this, "CJ Hub", "Send feedback", null));
        feedback.addView(sendFeedback, fullWidth(8));
        feedback.addView(softText("Opens a short form here in "
                + "the Hub, then your own email app \u2014 "
                + "nothing is sent until you press Send there. "
                + "Works offline; drafts stay on this phone.",
                13, 8));
        addSpaced(feedback, 6);
        contentTarget = null;

        finishPage(animate);
    }

    // ------------------------------------------------------------------
    // Settings: Install without prompts (root / Shizuku)
    // ------------------------------------------------------------------

    /**
     * The optional silent-install section. The switch is OFF by
     * default; turning it on reveals the two ways in (root,
     * Shizuku) with their live status lines and the two guides —
     * the same setup Pack by CJVFX uses for its game folders,
     * adapted to installing.
     */
    private View toggleRow(String title, String sub, final String key,
                           boolean def, final Runnable after) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 15.5f, true, R.attr.appInk));
        texts.addView(softText(sub, 13.5f, 3));
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        SharedPreferences prefs = getSharedPreferences(CatalogStore.PREFS, MODE_PRIVATE);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(key, on).apply();
            if (after != null) after.run();
        });
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swp.leftMargin = dp(12);
        row.addView(sw, swp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(6);
        rp.bottomMargin = dp(6);
        row.setLayoutParams(rp);
        return row;
    }

    private void buildSilentSection() {
        section("Install without prompts");
        LinearLayout silent = card();
        silent.addView(text("Optional, off by default. Setup is "
                + "explained in Help.", 13, false, R.attr.appInkSoft));

        LinearLayout trow = new LinearLayout(this);
        trow.setOrientation(LinearLayout.HORIZONTAL);
        trow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tlabel = text("Install without prompts", 15.5f, true, R.attr.appInk);
        trow.addView(tlabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(PrivAccess.enabled(this));
        sw.setOnCheckedChangeListener((button, isChecked) -> {
            PrivAccess.setEnabled(MainActivity.this, isChecked);
            showSettingsPage(false);
        });
        trow.addView(sw);
        silent.addView(trow, fullWidth(12));

        if (PrivAccess.enabled(this)) {
            View line1 = new View(this);
            line1.setBackgroundColor(attrColor(R.attr.appLine));
            LinearLayout.LayoutParams l1p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            l1p.topMargin = dp(14);
            silent.addView(line1, l1p);

            silent.addView(accessRow("Root",
                    "For rooted phones (Magisk and similar). The strongest way in.",
                    true));
            View line2 = new View(this);
            line2.setBackgroundColor(attrColor(R.attr.appLine));
            LinearLayout.LayoutParams l2p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            silent.addView(line2, l2p);
            silent.addView(accessRow("Shizuku",
                    "No root needed. Uses the free Shizuku helper app.",
                    false));

            Button shizukuGuideBtn = softButton("How to set up Shizuku");
            shizukuGuideBtn.setOnClickListener(v -> showSilentGuide(true, null));
            silent.addView(shizukuGuideBtn, fullWidth(12));
            Button rootGuideBtn = softButton("How root access works");
            rootGuideBtn.setOnClickListener(v -> showSilentGuide(false, null));
            silent.addView(rootGuideBtn, fullWidth(8));

            silentShizukuGuide = guideBlock(true);
            silent.addView(silentShizukuGuide, fullWidth(12));
            silentRootGuide = guideBlock(false);
            silent.addView(silentRootGuide, fullWidth(12));
        }
        addSpaced(silent, 8);
        refreshSilentStatuses();
        kickShizukuRecheck();
    }

    /** One way-in row: name, one-line description, live status. */
    private View accessRow(String title, String sub, final boolean root) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setClickable(true);
        row.setPadding(0, dp(10), 0, dp(10));
        row.addView(text(title, 16, false, R.attr.appInk));
        row.addView(softText(sub, 13, 2));
        TextView status = text("", 13, false, R.attr.appAccent);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(2);
        row.addView(status, sp);
        if (root) {
            silentRootStatus = status;
            row.setOnClickListener(v -> onPickRootSilent());
        } else {
            silentShizukuStatus = status;
            row.setOnClickListener(v -> onPickShizukuSilent());
        }
        return row;
    }

    /** Paints the two status lines from the remembered checks —
     *  memory reads only, safe anywhere. */
    private void refreshSilentStatuses() {
        if (silentRootStatus == null || silentShizukuStatus == null) return;
        String mode = PrivAccess.mode(this);

        Boolean root = PrivAccess.rootKnown(this);
        String rootText = root == null ? "Not checked yet — tap to check"
                : root ? "Available" : "Not found on this phone";
        if (PrivAccess.MODE_ROOT.equals(mode)) rootText += " · In use";
        silentRootStatus.setText(rootText);

        PrivAccess.ShizukuStatus s = PrivAccess.shizukuStatusCached();
        String shizukuText;
        if (s == null) {
            shizukuText = "Checking…";
        } else {
            switch (s) {
                case READY: shizukuText = "Ready"; break;
                case NEEDS_PERMISSION: shizukuText = "Tap, then Allow, to use it"; break;
                case NOT_RUNNING: shizukuText = "Needs setup — installed but not started"; break;
                default: shizukuText = "Not installed"; break;
            }
            if (PrivAccess.MODE_SHIZUKU.equals(mode)) shizukuText += " · In use";
        }
        silentShizukuStatus.setText(shizukuText);
    }

    /** Recomputes the Shizuku truth behind the scenes (it talks
     *  to the binder), then repaints the status lines. */
    private void kickShizukuRecheck() {
        new Thread(() -> {
            PrivAccess.shizukuStatus(MainActivity.this);
            runOnUiThread(MainActivity.this::refreshSilentStatuses);
        }).start();
    }

    private void onPickRootSilent() {
        toast("Checking root… if your root app asks, tap Allow.");
        new Thread(() -> {
            boolean ok = PrivAccess.detectRoot(MainActivity.this);
            runOnUiThread(() -> {
                refreshSilentStatuses();
                if (ok) {
                    PrivAccess.setMode(MainActivity.this, PrivAccess.MODE_ROOT);
                    refreshSilentStatuses();
                    toast("Root is ready — installs can now skip the installer screen.");
                } else {
                    showSilentGuide(false, "Root was not found on this phone. If it is "
                            + "rooted, open your root app and make sure CJ Hub "
                            + "is not blocked, then try again. Or use Shizuku — it "
                            + "needs no root.");
                }
            });
        }).start();
    }

    private void onPickShizukuSilent() {
        new Thread(() -> {
            final PrivAccess.ShizukuStatus status = PrivAccess.shizukuStatus(MainActivity.this);
            runOnUiThread(() -> {
                refreshSilentStatuses();
                switch (status) {
                    case READY:
                        PrivAccess.setMode(MainActivity.this, PrivAccess.MODE_SHIZUKU);
                        refreshSilentStatuses();
                        toast("Shizuku is ready — installs can now skip the installer screen.");
                        break;
                    case NEEDS_PERMISSION:
                        try {
                            Shizuku.requestPermission(REQ_SHIZUKU_PERM);
                        } catch (Exception e) {
                            showSilentGuide(true, "Shizuku did not answer. Open the Shizuku app, "
                                    + "check it is running, then try again.");
                        }
                        break;
                    case NOT_RUNNING:
                        showSilentGuide(true, "Shizuku is installed, but it is not started yet. "
                                + "Follow these steps to start it.");
                        break;
                    default:
                        showSilentGuide(true, "Shizuku is not installed yet. Step 1 shows how "
                                + "to get it — it is free.");
                        break;
                }
            });
        }).start();
    }

    private void onShizukuPermissionResult(int grantResult) {
        refreshSilentStatuses();
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            PrivAccess.setMode(this, PrivAccess.MODE_SHIZUKU);
            refreshSilentStatuses();
            toast("Shizuku is ready — installs can now skip the installer screen.");
        } else {
            toast("Shizuku permission was not given, so that way stays closed.");
        }
    }

    /** One guide (Shizuku setup, or how root works), hidden until
     *  asked for. The note line carries the "why you are here"
     *  message when the guide was opened by a failed pick. */
    private LinearLayout guideBlock(final boolean shizuku) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setVisibility(View.GONE);

        TextView note = text("", 14, false, R.attr.appWarnInk);
        note.setBackgroundResource(R.drawable.warn_bg);
        note.setPadding(dp(12), dp(10), dp(12), dp(10));
        note.setVisibility(View.GONE);
        g.addView(note);
        if (shizuku) silentShizukuNote = note; else silentRootNote = note;

        g.addView(text(shizuku ? "Set up Shizuku" : "Root access",
                17, true, R.attr.appInk), fullWidth(10));
        g.addView(text(shizuku
                        ? "Shizuku is a free helper app. While it is running, it lets "
                        + "CJ Hub install apps without the installer screen — "
                        + "no root needed. You only need to start it again after the "
                        + "phone restarts."
                        : "If this phone is rooted — for example with Magisk — "
                        + "CJ Hub can install apps directly, with no installer "
                        + "screen. Nothing else on your phone is changed.",
                14, false, R.attr.appInkSoft), fullWidth(4));

        String[] steps = shizuku ? new String[]{
                "Install the Shizuku app. Tap \u201COpen Shizuku\u201D below — if you do "
                        + "not have it yet, that opens its Play Store page.",
                "Turn on Developer options: open Settings, tap \u201CAbout phone\u201D, "
                        + "then tap \u201CBuild number\u201D 7 times.",
                "In Settings, open \u201CDeveloper options\u201D and turn on "
                        + "\u201CWireless debugging\u201D.",
                "Open Shizuku and tap \u201CStart via Wireless debugging\u201D, then "
                        + "tap \u201CPairing\u201D.",
                "Go to \u201CWireless debugging\u201D, tap \u201CPair device with pairing "
                        + "code\u201D, and type the code you see into Shizuku's pairing "
                        + "notification.",
                "Back in Shizuku, tap \u201CStart\u201D. When it says Shizuku is "
                        + "running, come back here, tap \u201CShizuku\u201D above, and "
                        + "tap \u201CAllow\u201D."
        } : new String[]{
                "Tap \u201CRoot\u201D above.",
                "Your root app will ask if CJ Hub may use root. On Magisk, the "
                        + "question pops up by itself.",
                "Tap \u201CAllow\u201D (or \u201CGrant\u201D). If you do not want to be "
                        + "asked every time, choose the option that remembers your answer.",
                "That is all — installs and updates from the Hub now skip the "
                        + "installer screen."
        };
        g.addView(stepsBlock(steps), fullWidth(12));

        if (shizuku) {
            Button open = softButton("Open Shizuku");
            open.setOnClickListener(v -> openShizukuApp());
            g.addView(open, fullWidth(12));
        } else {
            g.addView(softText("No root on this phone? Shizuku does the same job "
                    + "without root.", 13.5f, 12));
            Button tryRoot = softButton("Try root now");
            tryRoot.setOnClickListener(v -> {
                hideSilentGuides();
                onPickRootSilent();
            });
            g.addView(tryRoot, fullWidth(10));
            Button seeShizuku = softButton("See the Shizuku guide instead");
            seeShizuku.setOnClickListener(v -> showSilentGuide(true, null));
            g.addView(seeShizuku, fullWidth(8));
        }
        Button back = softButton("Back");
        back.setOnClickListener(v -> hideSilentGuides());
        g.addView(back, fullWidth(8));
        return g;
    }

    /** Numbered steps in the same style as the detail page's tutorial. */
    private View stepsBlock(String[] steps) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < steps.length; i++) {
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
            TextView t = text(steps[i], 14.5f, false, R.attr.appInk);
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
            box.addView(line);
        }
        return box;
    }

    private void showSilentGuide(boolean shizuku, String note) {
        LinearLayout guide = shizuku ? silentShizukuGuide : silentRootGuide;
        LinearLayout other = shizuku ? silentRootGuide : silentShizukuGuide;
        TextView noteView = shizuku ? silentShizukuNote : silentRootNote;
        if (other != null) other.setVisibility(View.GONE);
        if (guide == null) return;
        if (noteView != null) {
            if (note != null && !note.isEmpty()) {
                noteView.setText(note);
                noteView.setVisibility(View.VISIBLE);
            } else {
                noteView.setVisibility(View.GONE);
            }
        }
        guide.setVisibility(View.VISIBLE);
        UiAnim.fadeIn(guide);
    }

    private void hideSilentGuides() {
        if (silentShizukuGuide != null) silentShizukuGuide.setVisibility(View.GONE);
        if (silentRootGuide != null) silentRootGuide.setVisibility(View.GONE);
        refreshSilentStatuses();
    }

    private void openShizukuApp() {
        Intent launch = getPackageManager()
                .getLaunchIntentForPackage(PrivAccess.SHIZUKU_PACKAGE);
        if (launch != null) {
            startActivity(launch);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + PrivAccess.SHIZUKU_PACKAGE)));
            return;
        } catch (Exception ignored) {
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://play.google.com/store/apps/details?id="
                            + PrivAccess.SHIZUKU_PACKAGE)));
        } catch (Exception ignored) {
            toast("Search the Play Store for \u201CShizuku\u201D to install it.");
        }
    }

    private String ownVersion() {
        PackageInfo info = installedInfo(getPackageName());
        return info != null ? info.versionName : "0.21";
    }

    /** The SHA-256 fingerprint of a file, lowercase hex — the
     *  same fingerprint the catalogue publishes per app. Null
     *  when the file cannot be read. Runs on the download thread. */
    private static String sha256Hex(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Install / open
    // ------------------------------------------------------------------

    /** Queue every outdated app (Hub itself last, since updating
     *  it restarts the Hub) and work through them one at a time. */
    private void startUpdateAll() {
        if (queueActive || downloading) {
            toast("An update is already running \u2014 one at a time.");
            return;
        }
        updateQueue.clear();
        CatalogApp self = null;
        for (CatalogApp app : catalog.apps) {
            if (statusOf(app) != Status.UPDATE) continue;
            if (app.downloadUrlFor(betaOn()).trim().isEmpty()) continue;
            if (app.pkg.equals(getPackageName())) self = app;
            else updateQueue.add(app);
        }
        if (self != null) updateQueue.add(self);
        if (updateQueue.isEmpty()) {
            toast("Everything is up to date.");
            return;
        }
        queueActive = true;
        toast("Updating " + updateQueue.size()
                + (updateQueue.size() == 1 ? " app" : " apps")
                + " \u2014 Android will ask you to confirm each install.");
        startNextQueuedUpdate();
    }

    private void startNextQueuedUpdate() {
        if (!queueActive) return;
        while (!updateQueue.isEmpty()) {
            CatalogApp next = updateQueue.remove(0);
            if (statusOf(next) != Status.UPDATE) continue; // already done
            if (detailApp == null || !detailApp.id.equals(next.id)) {
                showDetailPage(next, true);
            }
            onInstallTapped(next);
            if (!downloading) {
                // No download started (e.g. link vanished): keep going.
                continue;
            }
            return;
        }
        queueActive = false;
        queueAwaitingReturn = false;
        toast("Update all finished. Anything you skipped at the "
                + "installer stays in the list.");
        if (!onSettings && detailApp == null) showAppsPage(false);
    }

    private void openApp(CatalogApp app) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(app.pkg);
        if (intent == null) {
            toast(app.name + " could not be opened.");
            return;
        }
        try {
            startActivity(intent);
        } catch (Throwable e) {
            toast(app.name + " could not be opened.");
        }
    }

    private void onInstallTapped(final CatalogApp app) {
        if (downloading) {
            toast("Another download is already running — one at a time.");
            return;
        }
        if (!isOnline()) {
            toast("You're offline. Browsing works offline; downloading "
                    + app.name + " needs a connection \u2014 or use "
                    + "\u201CInstall from a file\u201D if you already have it.");
            if (queueActive) startNextQueuedUpdate();
            return;
        }
        if (app.downloadUrlFor(betaOn()).trim().isEmpty()) {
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
        if (stickyPrimary != null
                && stickyPrimary.getVisibility() == View.VISIBLE) {
            stickyPrimary.setEnabled(false);
            stickyPrimary.setText("Downloading…");
        }
        final File dir = ApkProvider.downloadDir(this);
        final File target = new File(dir, app.id + ".apk");
        final File part = new File(dir, app.id + ".apk.part");
        new Thread(() -> {
          try {
            boolean ok = false;
            boolean checkPassed = true;
            String failReason = "The download did not finish. Check your connection and try again.";
            // Primary download link first, then the catalogue's
            // fallback link when it carries one (the account
            // rename moves the files; either home may answer).
            // Each link must pass the whole gauntlet on its own —
            // complete length, then the SHA-256 fingerprint when
            // the catalogue publishes one — before anything
            // installs it; a link that fails hands over to the
            // next instead of giving up.
            String mainUrl = app.downloadUrlFor(betaOn());
            String fallbackUrl = app.downloadFallbackFor(betaOn());
            String[] urls = fallbackUrl != null
                    && !fallbackUrl.trim().isEmpty()
                    && !fallbackUrl.equals(mainUrl)
                    ? new String[]{mainUrl, fallbackUrl}
                    : new String[]{mainUrl};
            for (String url : urls) {
                if (ok || downloadCancelled) break;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    int code = conn.getResponseCode();
                    if (code < 200 || code >= 300) {
                        failReason = "The download link answered with an error (" + code + ").";
                        continue;
                    }
                    long declared = conn.getContentLengthLong();
                    long total = declared > 0 ? declared : app.apkSizeFor(betaOn());
                    long done = 0;
                    int lastPct = -1;
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (downloadCancelled) break;
                            out.write(buf, 0, n);
                            done += n;
                            // Only repaint when the percentage
                            // actually moves — a 26 MB app would
                            // otherwise queue hundreds of no-op
                            // UI updates behind the download.
                            int pct = total > 0
                                    ? (int) Math.min(100, done * 100 / total) : -1;
                            if (pct != lastPct) {
                                lastPct = pct;
                                final long doneNow = done;
                                final long totalNow = total;
                                runOnUiThread(() -> updateDownloadUi(doneNow, totalNow));
                            }
                        }
                    }
                    if (downloadCancelled) {
                        part.delete();
                        failReason = null; // quiet: the user cancelled
                        break;
                    }
                    // A stream that ends early is a broken file,
                    // however politely it ended: the byte count
                    // must match what the server declared (or the
                    // catalogue's published size when it did not).
                    long expected = declared > 0 ? declared : app.apkSizeFor(betaOn());
                    if (done <= 0 || (expected > 0 && done != expected)) {
                        part.delete();
                        failReason = "The download did not finish. Check your connection and try again.";
                        continue;
                    }
                    if (target.exists()) target.delete();
                    if (!part.renameTo(target)) {
                        failReason = "The downloaded file could not be saved.";
                        continue;
                    }
                    // Safety check: when the catalogue publishes
                    // a SHA-256 fingerprint, the file must match
                    // it. A mismatch deletes this copy and tries
                    // the next link; nothing installs from it.
                    if (!app.sha256For(betaOn()).trim().isEmpty()) {
                        runOnUiThread(() -> {
                            if (dlText != null) dlText.setText("Checking the downloaded file…");
                        });
                        String actual = sha256Hex(target);
                        if (actual == null
                                || !actual.equalsIgnoreCase(app.sha256For(betaOn()).trim())) {
                            target.delete();
                            checkPassed = false;
                            continue;
                        }
                    }
                    checkPassed = true;
                    ok = true;
                } catch (Throwable e) {
                    if (part.exists()) part.delete();
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }

            // Install without prompts: when the mode is on and its
            // helper is known ready, the verified file streams to
            // the helper and installs directly. Any failure falls
            // back to the normal installer, with the reason said
            // out loud — the user is never left stuck.
            boolean silentDone = false;
            String silentWhy = null;
            String silentMode = null;
            try {
                silentMode = (ok && checkPassed)
                        ? PrivAccess.readyMode(MainActivity.this) : null;
            } catch (Throwable ignored) {
                silentMode = null;
            }
            if (silentMode != null) {
                runOnUiThread(() -> {
                    if (dlText != null) dlText.setText("Installing…");
                });
                try (InputStream in = new FileInputStream(target)) {
                    PrivAccess.backendFor(MainActivity.this, silentMode)
                            .install(in, app.id + ".apk");
                    silentDone = true;
                } catch (Throwable e) {
                    silentWhy = e.getMessage() != null ? e.getMessage()
                            : "The helper could not be reached.";
                    PrivAccess.invalidate();
                }
            }

            final boolean success = ok;
            final String reason = failReason;
            final boolean passed = checkPassed;
            final boolean silentOk = silentDone;
            final String silentFail = silentWhy;
            runOnUiThread(() -> {
                downloading = false;
                downloadingId = null;
                if (detailApp != null && detailApp.id.equals(app.id)) {
                    showDetailPage(app, false);
                }
                if (!success) {
                    if (queueActive) startNextQueuedUpdate();
                    if (!passed) {
                        toast("The downloaded file did not pass its safety check, "
                                + "so it was not installed. Please try again.");
                    } else if (reason != null) {
                        toast(reason);
                    }
                    return;
                }
                if (silentOk) {
                    toast(app.name + " is installed and ready.");
                    if (queueActive) startNextQueuedUpdate();
                    return;
                }
                if (silentFail != null) {
                    toast("Installing without prompts did not work: " + silentFail
                            + " The normal installer opens instead.");
                }
                if (queueActive) queueAwaitingReturn = true;
                launchInstaller(ApkProvider.uriFor(MainActivity.this, target));
            });
          } catch (Throwable e) {
            // Fault-isolated: whatever went wrong, the Hub must
            // not stay stuck believing a download is running.
            runOnUiThread(() -> {
                downloading = false;
                downloadingId = null;
                if (detailApp != null && detailApp.id.equals(app.id)) {
                    showDetailPage(app, false);
                }
                toast("The download did not finish. Check your connection and try again.");
                if (queueActive) startNextQueuedUpdate();
            });
          }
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
            toast("Allow CJ Hub to install apps, then come back and tap Install again.");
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
        if (animate) {
            if (navFromRight) {
                UiAnim.slideInPage(contentRoot, true);
            } else {
                UiAnim.fadeIn(contentRoot);
            }
            UiAnim.staggerChildren(contentRoot);
        }
        navFromRight = false;
    }

    private int iconFor(CatalogApp app) {
        switch (app.id) {
            case "ziijhayhatch":
                return R.drawable.ic_app_hatch;
            case "ziijhaypack":
                return R.drawable.ic_app_pack;
            case "ktaskzj":
                return R.drawable.ic_app_ktask;
            case "gxgalaxy":
                return R.drawable.ic_app_gxgalaxy;
            case "ziijhayhub":
                return R.drawable.ic_app_hub;
            case "ziijhaydupe":
                return R.drawable.ic_app_dupe;
            case "ziijhaywake":
                return R.drawable.ic_app_wake;
            default:
                return R.drawable.ic_app_default;
        }
    }

    /**
     * Shows the app's icon: the bundled copy at once (so the page
     * is never blank or broken offline), then the catalogue's
     * current icon picture over it when that loads. The picture
     * cache is keyed by link, so a newly published icon (a new
     * -v2 link) is fetched fresh instead of a stale copy being
     * served — icons stay current without a Hub update.
     */
    private void bindIcon(final ImageView view, CatalogApp app) {
        view.setImageResource(iconFor(app));
        if (app.icon == null || app.icon.trim().isEmpty()) return;
        final String url = app.icon.trim();
        view.setTag(url);
        Bitmap cached = ImageCache.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        ImageCache.load(url, bmp -> {
            if (bmp != null && url.equals(view.getTag())) {
                view.setImageBitmap(bmp);
            }
        });
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.card_bg);
        c.setElevation(dp(2));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        return c;
    }

    private void addSpaced(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        (contentTarget != null ? contentTarget : contentRoot).addView(v, lp);
    }

    /** Expandable section: one tappable row; its body (returned)
     *  stays closed until tapped, so pages fit with far less
     *  scrolling. Open state survives page rebuilds. */
    private LinearLayout expandable(final String title, boolean openByDefault) {
        final String key = title;
        final boolean[] open = {expandedSections.contains(key)
                || openByDefault};
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundResource(R.drawable.card_bg);
        head.setElevation(dp(1));
        head.setPadding(dp(14), dp(11), dp(12), dp(11));
        head.setClickable(true);
        head.addView(text(title, 16, true, R.attr.appInk),
                new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView chev = text(open[0] ? "\u25BE" : "\u25B8",
                16, true, R.attr.appAccent);
        head.addView(chev);
        wrap.addView(head);
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(open[0] ? View.VISIBLE : View.GONE);
        wrap.addView(body);
        head.setOnClickListener(v -> {
            open[0] = !open[0];
            if (open[0]) expandedSections.add(key);
            else expandedSections.remove(key);
            body.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            chev.setText(open[0] ? "\u25BE" : "\u25B8");
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        contentRoot.addView(wrap, lp);
        return body;
    }

    private LinearLayout.LayoutParams fullWidth(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private void section(String title) {
        TextView t = text(title, 17, true, R.attr.appInk);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(2);
        (contentTarget != null ? contentTarget : contentRoot).addView(t, lp);
    }

    private void bodyCard(String body) {
        LinearLayout c = card();
        c.addView(text(body, 14.5f, false, R.attr.appInk));
        addSpaced(c, 6);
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
