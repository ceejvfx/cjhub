package com.cjd.ziijhayhub;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A tiny in-memory picture loader for catalogue screenshots.
 *
 * Pictures load on a background thread and are kept in a small
 * memory cache, so scrolling back to an app's page shows them at
 * once. A picture that fails to load (offline, a dead link) is
 * simply never delivered — the detail page shows nothing in its
 * place, never a broken-image box. Framework APIs only.
 */
final class ImageCache {

    interface Callback {
        /** Called on the main thread; bmp is null when the load failed. */
        void onLoaded(Bitmap bmp);
    }

    private static final int MAX_KEPT = 24;

    private static final Map<String, Bitmap> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_KEPT;
                }
            });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ImageCache() {
    }

    /** The picture if it is already in memory, else null. */
    static Bitmap get(String url) {
        return CACHE.get(url);
    }

    /** Loads a picture; the callback always runs on the main thread. */
    static void load(final String url, final Callback cb) {
        Bitmap hit = CACHE.get(url);
        if (hit != null) {
            cb.onLoaded(hit);
            return;
        }
        new Thread(() -> {
            Bitmap bmp = null;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream in = conn.getInputStream()) {
                        bmp = BitmapFactory.decodeStream(in);
                    }
                }
            } catch (Exception ignored) {
                // Offline or a bad link: the picture just never shows.
            } finally {
                if (conn != null) conn.disconnect();
            }
            if (bmp != null) CACHE.put(url, bmp);
            final Bitmap result = bmp;
            MAIN.post(() -> cb.onLoaded(result));
        }, "hub-image").start();
    }
}
