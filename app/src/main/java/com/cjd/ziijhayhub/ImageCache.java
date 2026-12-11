package com.cjd.ziijhayhub;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A tiny in-memory picture loader for catalogue icons and
 * screenshots.
 *
 * Pictures load on a background thread and are kept in a small
 * memory cache, so scrolling back to an app's page shows them at
 * once. The cache is keyed by the picture's link: when the
 * catalogue publishes a new icon under a new link (the -v2
 * links), the new picture is fetched fresh and the old one is
 * simply never asked for again — no stale icons. A picture that
 * fails to load (offline, a dead link) is simply never
 * delivered; callers keep whatever placeholder they already
 * show, never a broken-image box.
 *
 * Pictures are decoded down to a sane size (screenshots arrive
 * at full phone resolution) and the cache is capped by bytes,
 * so a strip of screenshots cannot exhaust memory on a small
 * phone. Concurrent requests for the same link share one
 * download. Framework APIs only.
 */
final class ImageCache {

    interface Callback {
        /** Called on the main thread; bmp is null when the load failed. */
        void onLoaded(Bitmap bmp);
    }

    private static final int MAX_KEPT = 24;
    private static final long MAX_KEPT_BYTES = 24L * 1024L * 1024L;
    private static final int MAX_DIMENSION = 1080;
    private static final int MAX_DOWNLOAD_BYTES = 12 * 1024 * 1024;

    private static final Map<String, Bitmap> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    if (size() > MAX_KEPT) return true;
                    long bytes = 0;
                    for (Bitmap b : values()) bytes += b.getByteCount();
                    return bytes > MAX_KEPT_BYTES;
                }
            });

    private static final Map<String, List<Callback>> IN_FLIGHT = new HashMap<>();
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
        synchronized (IN_FLIGHT) {
            List<Callback> waiting = IN_FLIGHT.get(url);
            if (waiting != null) {
                waiting.add(cb);
                return;
            }
            waiting = new ArrayList<>();
            waiting.add(cb);
            IN_FLIGHT.put(url, waiting);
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
                    byte[] data = readCapped(conn.getInputStream());
                    if (data != null) bmp = decodeDownsampled(data);
                }
            } catch (Throwable ignored) {
                // Offline, a bad link, or a picture too big to
                // decode: the picture just never shows, and the
                // callback below still runs for every waiter.
            } finally {
                if (conn != null) conn.disconnect();
            }
            if (bmp != null) CACHE.put(url, bmp);
            final Bitmap result = bmp;
            final List<Callback> waiting;
            synchronized (IN_FLIGHT) {
                waiting = IN_FLIGHT.remove(url);
            }
            if (waiting != null) {
                MAIN.post(() -> {
                    for (Callback c : waiting) {
                        try {
                            c.onLoaded(result);
                        } catch (Throwable ignored) {
                            // One dead page must not starve the rest.
                        }
                    }
                });
            }
        }, "hub-image").start();
    }

    private static byte[] readCapped(InputStream in) throws Exception {
        try (InputStream src = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            int n;
            while ((n = src.read(chunk)) != -1) {
                if (buf.size() + n > MAX_DOWNLOAD_BYTES) return null;
                buf.write(chunk, 0, n);
            }
            return buf.toByteArray();
        }
    }

    /** Decodes at the largest power-of-two shrink that keeps the
     *  picture at least MAX_DIMENSION on its long side. */
    private static Bitmap decodeDownsampled(byte[] data) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2)
                >= MAX_DIMENSION) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }
}
