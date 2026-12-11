package com.cjd.ziijhayhub;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.io.IOException;

import rikka.shizuku.Shizuku;

/**
 * Keeps track of the Hub's optional "Install without prompts"
 * mode, and hands out the matching {@link PrivBackend}.
 *
 * The mode is OFF by default. When the user turns it on in
 * Settings and sets one way up, Install and Update can skip the
 * system installer's screen:
 *
 *   - MODE_ROOT    — the root helper (RootBackend);
 *   - MODE_SHIZUKU — the Shizuku helper (ShizukuBackend).
 *
 * Backends hold live helpers (a root process, a service binding),
 * so the connected one is cached here and dropped whenever it
 * breaks. (Adapted from Pack by CJVFX's PrivAccess, which tracks
 * the same two modes for reaching game folders.)
 *
 * Android-only.
 */
public final class PrivAccess {

    public static final String MODE_ROOT = "root";
    public static final String MODE_SHIZUKU = "shizuku";

    private static final String KEY_ENABLED = "silent_install";
    private static final String KEY_MODE = "install_mode";
    private static final String KEY_ROOT_OK = "root_available";

    /** Shizuku states, in the words the Settings screen uses. */
    public enum ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NEEDS_PERMISSION, READY }

    private static PrivBackend cached;
    private static String cachedMode;

    private PrivAccess() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(CatalogStore.PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------
    // The remembered switch and choice
    // ------------------------------------------------------------------

    /** The master switch. Default OFF — installs then always use
     *  the system installer's own screen, exactly as before. */
    public static boolean enabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, on).apply();
        if (!on) invalidate();
    }

    /** The way the user picked ("root" / "shizuku"), or "" when
     *  they have not picked one yet. */
    public static String mode(Context ctx) {
        return prefs(ctx).getString(KEY_MODE, "");
    }

    public static void setMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_MODE, mode).apply();
        if (!mode.equals(cachedMode)) invalidate();
    }

    /**
     * The mode a silent install may use right now, or null when
     * silent installs are off or the picked way is not known to be
     * ready. Readiness comes from the remembered checks (root) and
     * the last computed status (Shizuku) — memory reads only, so
     * this is safe on any thread; the real connection attempt
     * happens later, off the main thread, inside backendFor().
     */
    public static String readyMode(Context ctx) {
        if (!enabled(ctx)) return null;
        String m = mode(ctx);
        if (MODE_ROOT.equals(m)) {
            return Boolean.TRUE.equals(rootKnown(ctx)) ? MODE_ROOT : null;
        }
        if (MODE_SHIZUKU.equals(m)) {
            return shizukuStatusCached() == ShizukuStatus.READY ? MODE_SHIZUKU : null;
        }
        // Nothing picked yet: use whichever way is known ready.
        if (Boolean.TRUE.equals(rootKnown(ctx))) return MODE_ROOT;
        if (shizukuStatusCached() == ShizukuStatus.READY) return MODE_SHIZUKU;
        return null;
    }

    // ------------------------------------------------------------------
    // Backends
    // ------------------------------------------------------------------

    /**
     * The connected backend for a privileged mode, connecting on
     * first use. Blocking — call off the main thread. Throws with
     * a plain-English message when the helper cannot be reached.
     */
    public static synchronized PrivBackend backendFor(Context ctx, String mode)
            throws IOException {
        if (cached != null && mode.equals(cachedMode)) return cached;
        invalidate();
        PrivBackend backend;
        if (MODE_ROOT.equals(mode)) {
            backend = new RootBackend(ctx.getApplicationInfo().sourceDir);
        } else if (MODE_SHIZUKU.equals(mode)) {
            backend = new ShizukuBackend(ctx);
        } else {
            throw new IOException("That way of installing is not available.");
        }
        // Prove the helper is alive before anyone depends on it:
        // both backends ping their helper while connecting, so a
        // first real call is enough — the install itself.
        cached = backend;
        cachedMode = mode;
        return backend;
    }

    /** Drops the cached backend and its helper, if any. */
    public static synchronized void invalidate() {
        if (cached != null) {
            try { cached.close(); } catch (Exception ignored) { }
            cached = null;
            cachedMode = null;
        }
    }

    // ------------------------------------------------------------------
    // Root status
    // ------------------------------------------------------------------

    /** The last detection result, or null when never checked. */
    public static Boolean rootKnown(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (!p.contains(KEY_ROOT_OK)) return null;
        return p.getBoolean(KEY_ROOT_OK, false);
    }

    /**
     * Runs the real root check (may pop the root app's Allow
     * prompt) and remembers the answer. Blocking — call off the
     * main thread.
     */
    public static boolean detectRoot(Context ctx) {
        boolean ok = RootBackend.detectRoot();
        prefs(ctx).edit().putBoolean(KEY_ROOT_OK, ok).apply();
        if (!ok && MODE_ROOT.equals(mode(ctx))) {
            // A root that went away must not keep a dead backend.
            invalidate();
        }
        return ok;
    }

    // ------------------------------------------------------------------
    // Shizuku status
    // ------------------------------------------------------------------

    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    public static boolean shizukuInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // The last computed status. shizukuStatus() talks to the
    // package manager and to Shizuku's process over the binder —
    // far too heavy for the UI thread on every resume — so the
    // screens show this memory copy at once and re-check behind
    // the scenes.
    private static volatile ShizukuStatus cachedStatus;

    /** The last known Shizuku status, or null when never checked.
     *  Never touches the binder — safe on the UI thread. */
    public static ShizukuStatus shizukuStatusCached() {
        return cachedStatus;
    }

    /** The live status. Blocking — call off the main thread. */
    public static ShizukuStatus shizukuStatus(Context ctx) {
        ShizukuStatus s = computeShizukuStatus(ctx);
        cachedStatus = s;
        return s;
    }

    private static ShizukuStatus computeShizukuStatus(Context ctx) {
        if (!shizukuInstalled(ctx)) return ShizukuStatus.NOT_INSTALLED;
        try {
            if (!Shizuku.pingBinder()) return ShizukuStatus.NOT_RUNNING;
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return ShizukuStatus.NEEDS_PERMISSION;
            }
            return ShizukuStatus.READY;
        } catch (Exception e) {
            return ShizukuStatus.NOT_RUNNING;
        }
    }
}
