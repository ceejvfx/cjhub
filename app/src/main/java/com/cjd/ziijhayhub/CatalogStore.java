package com.cjd.ziijhayhub;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where the Hub's app list comes from.
 *
 * Order: the newest downloaded copy (from the link in Settings,
 * cached on the phone) wins; the list bundled inside the Hub is
 * the fallback, so the Hub always works offline and on first run.
 * A download only replaces the cache after it parses cleanly —
 * a broken link can never empty the app list.
 *
 * The automatic update checks use the link from Settings when
 * one is set, and the built-in repository link
 * (DEFAULT_CATALOGUE_URL, with FALLBACK_CATALOGUE_URL behind
 * it) otherwise. A failed fetch changes nothing on screen.
 *
 * This class also keeps the update-prompt bookkeeping: when the
 * last automatic check ran, and which version of each app the
 * user chose to skip. And the NEW-badge bookkeeping: the set of
 * catalogue ids the Hub has ever seen, and the subset that
 * still carries a "NEW" badge (see SeenApps for the rules).
 */
public final class CatalogStore {

    public static final String PREFS = "hub";
    public static final String KEY_REMOTE_URL = "remote_catalogue_url";
    public static final String KEY_APPEARANCE = "appearance";
    public static final String KEY_LAST_UPDATE_CHECK = "last_update_check_ms";
    public static final String KEY_HAPTICS = "haptics";
    public static final String KEY_ACCENT = "accent";
    public static final String KEY_BETA = "beta_channel";
    public static final String KEY_LAST_SEEN_VERSION = "last_seen_version_code";
    public static final String KEY_GUIDE_SEEN = "guide_seen";

    public static boolean hapticsOn(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAPTICS, true);
    }
    public static boolean betaOn(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_BETA, false);
    }

    private static final String KEY_SKIPPED_PREFIX = "skipped_update_";
    private static final String KEY_SEEN_APP_IDS = "seen_app_ids";
    private static final String KEY_NEW_APP_IDS = "new_app_ids";
    private static final String CACHE_NAME = "catalogue-cache.json";

    /**
     * The published app list (the CJVFX GitHub repository of
     * apps). Used for the quiet update checks when Settings has
     * no link of its own.
     */
    public static final String DEFAULT_CATALOGUE_URL =
            "https://raw.githubusercontent.com/ceejvfx/ceejvfx-apps/main/catalogue.json";

    /**
     * The pre-rebrand home of the app list, tried whenever the
     * primary link cannot be read (and no Settings link is set).
     */
    public static final String FALLBACK_CATALOGUE_URL =
            "https://raw.githubusercontent.com/ziijhayvfx/ziijhay-apps/main/catalogue.json";

    private CatalogStore() {
    }

    /** The link the user pasted in Settings ("" when none). */
    public static String remoteUrl(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getString(KEY_REMOTE_URL, "").trim();
    }

    /** The link update checks actually use: Settings first, else the built-in one. */
    public static String effectiveUrl(Context ctx) {
        String url = remoteUrl(ctx);
        return url.isEmpty() ? DEFAULT_CATALOGUE_URL : url;
    }

    // --------------------------------------------------------------
    // Update-prompt bookkeeping
    // --------------------------------------------------------------

    public static long lastUpdateCheck(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getLong(KEY_LAST_UPDATE_CHECK, 0L);
    }

    public static void setLastUpdateCheck(Context ctx, long whenMs) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        p.edit().putLong(KEY_LAST_UPDATE_CHECK, whenMs).apply();
    }

    /** The version of this app the user said "Skip for now" to (0 = never). */
    public static long skippedVersion(Context ctx, String pkg) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getLong(KEY_SKIPPED_PREFIX + pkg, 0L);
    }

    public static void setSkippedVersion(Context ctx, String pkg, long versionCode) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        p.edit().putLong(KEY_SKIPPED_PREFIX + pkg, versionCode).apply();
    }

    // --------------------------------------------------------------
    // NEW-badge bookkeeping
    // --------------------------------------------------------------

    /**
     * Reconciles the NEW badges against a freshly loaded
     * catalogue and returns the ids that currently carry a
     * badge. Called on every catalogue load (startup, the
     * fresh-list fetch, the manual checks), so it is cheap and
     * safe to repeat — reconciling the same list twice changes
     * nothing. The very first call ever seeds the seen set from
     * that list and badges nothing.
     */
    public static Set<String> reconcileNewApps(Context ctx, Catalog catalog) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> seen = p.contains(KEY_SEEN_APP_IDS)
                ? new HashSet<>(p.getStringSet(KEY_SEEN_APP_IDS, Collections.emptySet()))
                : null;
        Set<String> badged = new HashSet<>(
                p.getStringSet(KEY_NEW_APP_IDS, Collections.emptySet()));
        List<String> ids = new ArrayList<>();
        for (CatalogApp app : catalog.apps) ids.add(app.id);
        SeenApps.Result r = SeenApps.reconcile(seen, badged, ids);
        p.edit()
                .putStringSet(KEY_SEEN_APP_IDS, r.seen)
                .putStringSet(KEY_NEW_APP_IDS, r.badged)
                .apply();
        return r.badged;
    }

    /** Clears one app's NEW badge (its page was opened). */
    public static void clearNewBadge(Context ctx, String appId) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> badged = new HashSet<>(
                p.getStringSet(KEY_NEW_APP_IDS, Collections.emptySet()));
        if (badged.remove(appId)) {
            p.edit().putStringSet(KEY_NEW_APP_IDS, badged).apply();
        }
    }

    /** The best catalogue available right now: cache, else bundled. */
    public static LoadResult loadBest(Context ctx) {
        File cache = cacheFile(ctx);
        if (cache.isFile()) {
            try {
                Catalog c = Catalog.parse(readAll(new FileInputStream(cache)));
                if (!c.apps.isEmpty()) return new LoadResult(c, true);
            } catch (Throwable ignored) {
                // A damaged cache must never break the Hub.
            }
        }
        try {
            Catalog c = Catalog.parse(readAll(ctx.getAssets().open("catalogue.json")));
            return new LoadResult(c, false);
        } catch (Throwable e) {
            // Should never happen: the bundled list is part of the APK.
            return new LoadResult(Catalog.empty(), false);
        }
    }

    public interface FetchCallback {
        void onFetched(Catalog catalog);

        void onFailed(String plainReason);
    }

    /**
     * Downloads the catalogue from the user's Settings link, on a
     * background thread. On success the cache is replaced and the
     * callback gets the new catalogue; on any failure the old
     * list stays.
     */
    public static void fetchRemote(Context ctx, final FetchCallback cb) {
        final String url = remoteUrl(ctx);
        if (url.isEmpty()) {
            cb.onFailed("No list link is set yet.");
            return;
        }
        fetchUrl(ctx, url, cb);
    }

    /**
     * The automatic update check's download: same machinery as
     * fetchRemote, but aimed at the effective link (the Settings
     * link, or the built-in repository link when none is set).
     * Callers must check the phone is online first — failures
     * here are meant to be swallowed quietly by the caller.
     */
    public static void fetchForUpdateCheck(Context ctx, final FetchCallback cb) {
        if (!remoteUrl(ctx).isEmpty()) {
            fetchUrl(ctx, effectiveUrl(ctx), cb);
            return;
        }
        fetchUrl(ctx, DEFAULT_CATALOGUE_URL, new FetchCallback() {
            @Override
            public void onFetched(Catalog catalog) {
                cb.onFetched(catalog);
            }

            @Override
            public void onFailed(String plainReason) {
                fetchUrl(ctx, FALLBACK_CATALOGUE_URL, cb);
            }
        });
    }

    private static void fetchUrl(Context ctx, final String url, final FetchCallback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(cacheBusted(url)).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("Accept", "application/json");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    cb.onFailed("The link answered with an error (" + code + ").");
                    return;
                }
                String text = readAll(conn.getInputStream());
                Catalog fresh = Catalog.parse(text);
                if (fresh.apps.isEmpty()) {
                    cb.onFailed("That link did not contain an app list.");
                    return;
                }
                // Replace the cache atomically: a crash mid-write
                // must not leave a half-written list behind.
                File cache = cacheFile(app);
                File tmp = new File(app.getFilesDir(), CACHE_NAME + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                if (!tmp.renameTo(cache)) {
                    tmp.delete();
                    cb.onFailed("The new list could not be saved.");
                    return;
                }
                cb.onFetched(fresh);
            } catch (Throwable e) {
                // Fault-isolated: even an Error (a hostile or
                // broken list, out of memory) only fails this
                // fetch — the callback always runs, so callers
                // never stick in their "checking" state.
                cb.onFailed("Could not load the list. Check the link and your connection.");
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "hub-catalogue-fetch").start();
    }

    private static File cacheFile(Context ctx) {
        return new File(ctx.getFilesDir(), CACHE_NAME);
    }

    /** The catalogue is a few KB; anything vastly bigger is not
     *  a catalogue, and reading it whole could exhaust memory. */
    private static final int MAX_CATALOGUE_BYTES = 4 * 1024 * 1024;

    static String readAll(InputStream in) throws IOException {
        try (InputStream src = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = src.read(chunk)) != -1) {
                if (buf.size() + n > MAX_CATALOGUE_BYTES) {
                    throw new IOException("Catalogue too large");
                }
                buf.write(chunk, 0, n);
            }
            return buf.toString("UTF-8");
        }
    }

    /**
     * GitHub's raw-file CDN can serve a minutes-old copy, which
     * would hide a just-published app or version. A timestamp
     * query on that host only (never on a link the user pasted
     * from elsewhere, where a query could break a signed link)
     * makes every check read the list as it is now.
     */
    private static String cacheBusted(String url) {
        if (!url.startsWith("https://raw.githubusercontent.com/")) return url;
        return url + (url.contains("?") ? "&" : "?")
                + "t=" + System.currentTimeMillis();
    }

    /** A loaded catalogue plus whether it came from the downloaded cache. */
    public static final class LoadResult {
        public final Catalog catalog;
        public final boolean fromDownload;

        LoadResult(Catalog catalog, boolean fromDownload) {
            this.catalog = catalog;
            this.fromDownload = fromDownload;
        }
    }
}
