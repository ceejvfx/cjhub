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
 * (DEFAULT_CATALOGUE_URL) otherwise. Until that repository
 * exists, those fetches simply fail quietly — which is the
 * correct behaviour, and nothing in the Hub changes on screen.
 *
 * This class also keeps the update-prompt bookkeeping: when the
 * last automatic check ran, and which version of each app the
 * user chose to skip.
 */
public final class CatalogStore {

    public static final String PREFS = "hub";
    public static final String KEY_REMOTE_URL = "remote_catalogue_url";
    public static final String KEY_APPEARANCE = "appearance";
    public static final String KEY_LAST_UPDATE_CHECK = "last_update_check_ms";

    private static final String KEY_SKIPPED_PREFIX = "skipped_update_";
    private static final String CACHE_NAME = "catalogue-cache.json";

    /**
     * The planned home of the published app list (Carl's GitHub
     * repository of apps). Used for the quiet update checks when
     * Settings has no link of its own. The repository does not
     * exist yet, so checks against it fail silently for now.
     */
    public static final String DEFAULT_CATALOGUE_URL =
            "https://raw.githubusercontent.com/ZiiJhay/ziijhay-apps/main/catalogue.json";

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

    /** The best catalogue available right now: cache, else bundled. */
    public static LoadResult loadBest(Context ctx) {
        File cache = cacheFile(ctx);
        if (cache.isFile()) {
            try {
                Catalog c = Catalog.parse(readAll(new FileInputStream(cache)));
                if (!c.apps.isEmpty()) return new LoadResult(c, true);
            } catch (Exception ignored) {
                // A damaged cache must never break the Hub.
            }
        }
        try {
            Catalog c = Catalog.parse(readAll(ctx.getAssets().open("catalogue.json")));
            return new LoadResult(c, false);
        } catch (Exception e) {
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
        fetchUrl(ctx, effectiveUrl(ctx), cb);
    }

    private static void fetchUrl(Context ctx, final String url, final FetchCallback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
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
                File cache = cacheFile(app);
                try (FileOutputStream out = new FileOutputStream(cache)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                cb.onFetched(fresh);
            } catch (Exception e) {
                cb.onFailed("Could not load the list. Check the link and your connection.");
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "hub-catalogue-fetch").start();
    }

    private static File cacheFile(Context ctx) {
        return new File(ctx.getFilesDir(), CACHE_NAME);
    }

    static String readAll(InputStream in) throws IOException {
        try (InputStream src = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = src.read(chunk)) != -1) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        }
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
