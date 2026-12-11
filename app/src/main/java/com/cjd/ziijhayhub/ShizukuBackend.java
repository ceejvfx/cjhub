package com.cjd.ziijhayhub;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * The SHIZUKU backend: binds {@link PrivShizukuService} as a
 * Shizuku user service (it runs inside Shizuku's shell process),
 * opens one {@link PrivProtocol} conversation over the pipes the
 * service hands back, and speaks it through {@link PrivClient} —
 * exactly like the root backend, only the transport differs.
 *
 * Android-only. Connecting can block (binding takes a moment), so
 * every call happens off the main thread in practice.
 */
public final class ShizukuBackend implements PrivBackend {

    /** Bump when PrivShizukuService changes, so Shizuku replaces
     *  a stale running copy with the new one. */
    private static final int SERVICE_VERSION = 1;

    private final Context appContext;
    private Shizuku.UserServiceArgs args;
    private ServiceConnection connection;
    private IPrivPipe service;
    private PrivClient client;
    private PrivPipeEnds ends;
    private volatile boolean binderGone = false;

    private final Shizuku.OnBinderDeadListener deadListener = () -> {
        binderGone = true;
        closeQuietly();
    };

    public ShizukuBackend(Context context) {
        this.appContext = context.getApplicationContext();
    }

    private synchronized PrivClient client() throws IOException {
        if (client != null && !client.isBroken() && !binderGone) return client;
        closeQuietly();
        binderGone = false;

        if (!Shizuku.pingBinder()) {
            throw new IOException("Shizuku is not running. Open the Shizuku app, "
                    + "start it, then come back and try again.");
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            throw new IOException("ZiiJhay Hub needs Shizuku's permission first. "
                    + "In Settings, under Install without prompts, tap Shizuku and choose Allow.");
        }

        args = new Shizuku.UserServiceArgs(
                new ComponentName(appContext, PrivShizukuService.class))
                .daemon(false)
                .debuggable(false)
                .processNameSuffix("priv")
                .version(SERVICE_VERSION);

        final CountDownLatch latch = new CountDownLatch(1);
        final IBinder[] binderBox = new IBinder[1];
        connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                binderBox[0] = binder;
                latch.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                binderGone = true;
            }
        };
        Shizuku.addBinderDeadListener(deadListener);
        Shizuku.bindUserService(args, connection);
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new IOException("Shizuku did not answer in time. Please try again.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Connecting to Shizuku was interrupted.");
        }
        if (binderBox[0] == null) {
            throw new IOException("Shizuku could not start the helper. Please try again.");
        }
        service = IPrivPipe.Stub.asInterface(binderBox[0]);
        if (service == null) {
            throw new IOException("Shizuku could not start the helper. Please try again.");
        }
        try {
            ends = service.connect();
            if (ends == null || ends.readEnd == null || ends.writeEnd == null) {
                throw new IOException("The Shizuku helper did not open its pipes.");
            }
            ParcelFileDescriptor readEnd = ends.readEnd;
            ParcelFileDescriptor writeEnd = ends.writeEnd;
            client = new PrivClient(
                    new FileInputStream(readEnd.getFileDescriptor()),
                    new FileOutputStream(writeEnd.getFileDescriptor()));
            client.ping();
        } catch (IOException e) {
            closeQuietly();
            throw e;
        } catch (Exception e) {
            closeQuietly();
            throw new IOException("The Shizuku helper could not be reached.", e);
        }
        return client;
    }

    private synchronized void closeQuietly() {
        if (client != null) {
            try { client.close(); } catch (Exception ignored) { }
            client = null;
        }
        if (ends != null) {
            try { if (ends.readEnd != null) ends.readEnd.close(); } catch (Exception ignored) { }
            try { if (ends.writeEnd != null) ends.writeEnd.close(); } catch (Exception ignored) { }
            ends = null;
        }
        service = null;
        if (connection != null && args != null) {
            try { Shizuku.unbindUserService(args, connection, true); } catch (Exception ignored) { }
        }
        connection = null;
        try { Shizuku.removeBinderDeadListener(deadListener); } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------
    // PrivBackend — the one job delegates to the live conversation.
    // ------------------------------------------------------------------

    @Override
    public void install(InputStream apk, String fileName) throws IOException {
        client().install(fileName, apk);
    }

    @Override
    public void close() {
        closeQuietly();
    }
}
