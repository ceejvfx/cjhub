package com.cjd.ziijhayhub;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Stores the last uncaught-crash report on the phone only.
 *  Nothing is ever sent automatically; Settings lets the user
 *  copy, share or clear it. Fault-isolated throughout. */
final class CrashReport {
    private static final String FILE = "crash-report.txt";
    private static final int MAX_BYTES = 32768;
    private static boolean installed;

    private CrashReport() { }

    static synchronized void install(final Context ctx) {
        if (installed) return;
        installed = true;
        try {
            final Context app = ctx.getApplicationContext();
            final Thread.UncaughtExceptionHandler previous =
                    Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                try {
                    StringWriter sw = new StringWriter();
                    error.printStackTrace(new PrintWriter(sw));
                    String version = "?";
                    try {
                        PackageInfo info = app.getPackageManager()
                                .getPackageInfo(app.getPackageName(), 0);
                        version = info.versionName + " (" + info.getLongVersionCode() + ")";
                    } catch (Throwable ignored) { }
                    String report = "CJ Hub crash report\n"
                            + "When: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                                    .format(new Date()) + "\n"
                            + "Hub version: " + version + "\n"
                            + "Android: " + Build.VERSION.RELEASE
                            + " (API " + Build.VERSION.SDK_INT + ")\n"
                            + "Device: " + Build.MANUFACTURER + " " + Build.MODEL + "\n"
                            + "Thread: " + thread.getName() + "\n\n"
                            + sw;
                    byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
                    if (bytes.length > MAX_BYTES) {
                        byte[] cut = new byte[MAX_BYTES];
                        System.arraycopy(bytes, 0, cut, 0, MAX_BYTES);
                        bytes = cut;
                    }
                    try (FileOutputStream out = new FileOutputStream(file(app))) {
                        out.write(bytes);
                    }
                } catch (Throwable ignored) {
                    // Reporting must never mask the original crash.
                }
                if (previous != null) previous.uncaughtException(thread, error);
            });
        } catch (Throwable ignored) { }
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), FILE);
    }

    /** The stored report, or null when there is none. */
    static String read(Context ctx) {
        try {
            File f = file(ctx);
            if (!f.isFile() || f.length() == 0) return null;
            byte[] buf = new byte[(int) Math.min(f.length(), MAX_BYTES)];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0, n;
                while (off < buf.length && (n = in.read(buf, off, buf.length - off)) != -1) {
                    off += n;
                }
                return new String(buf, 0, off, StandardCharsets.UTF_8);
            }
        } catch (Throwable e) {
            return null;
        }
    }

    static void clear(Context ctx) {
        try { file(ctx).delete(); } catch (Throwable ignored) { }
    }
}
