package com.cjd.ziijhayhub;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The app side of {@link PrivProtocol}: one live conversation with
 * a {@link PrivServer} helper, over whatever stream pair the
 * transport provided (a root process's pipes, or Shizuku's pipes).
 *
 * Pure Java, like the rest of the protocol classes. (Ported from
 * Pack by CJVFX, whose client also lists, reads and writes game
 * folders; the Hub's client carries only the conversation the Hub
 * needs — ping and install.)
 *
 * If a stream breaks halfway, the conversation can no longer be
 * trusted to be in step, so the client poisons itself: every later
 * call fails fast, and the owner is expected to throw the whole
 * backend away and connect a fresh one (see PrivAccess).
 */
public final class PrivClient {

    private final DataInputStream in;
    private final DataOutputStream out;
    private boolean broken = false;
    private Runnable onBroken;

    public PrivClient(InputStream rawIn, OutputStream rawOut) throws IOException {
        this.in = new DataInputStream(new BufferedInputStream(rawIn, 64 * 1024));
        this.out = new DataOutputStream(new BufferedOutputStream(rawOut, 64 * 1024));
        PrivProtocol.readHandshake(in);
    }

    /** Called (once) when the conversation breaks. */
    public void setOnBroken(Runnable onBroken) {
        this.onBroken = onBroken;
    }

    private void checkUsable() throws IOException {
        if (broken) throw new IOException("The helper connection was lost. Please try again.");
    }

    private void breakNow() {
        if (!broken) {
            broken = true;
            if (onBroken != null) {
                try { onBroken.run(); } catch (Exception ignored) { }
            }
        }
    }

    public boolean isBroken() {
        return broken;
    }

    /** A cheap round trip proving the helper is alive. */
    public synchronized void ping() throws IOException {
        checkUsable();
        try {
            out.writeByte(PrivProtocol.CMD_PING);
            out.flush();
            PrivProtocol.readStatus(in);
        } catch (IOException e) {
            breakNow();
            throw e;
        }
    }

    /**
     * Streams one app file to the helper, which stages it and runs
     * `pm install -r` on it. Returns normally only when Android
     * accepted the install; throws with the helper's plain-English
     * reason otherwise. The stream is read to its end here; the
     * caller keeps owning it.
     */
    public synchronized void install(String fileName, InputStream apk) throws IOException {
        checkUsable();
        try {
            out.writeByte(PrivProtocol.CMD_INSTALL);
            out.writeUTF(fileName);
            out.flush();
            PrivProtocol.readStatus(in);
            byte[] buf = new byte[PrivProtocol.CHUNK];
            int n;
            while ((n = apk.read(buf)) != -1) {
                if (n == 0) continue;
                out.writeInt(n);
                out.write(buf, 0, n);
                out.flush();
            }
            out.writeInt(0);
            out.flush();
            PrivProtocol.readStatus(in);
        } catch (IOException e) {
            breakNow();
            throw e;
        }
    }

    public void close() {
        breakNow();
        try { out.close(); } catch (Exception ignored) { }
        try { in.close(); } catch (Exception ignored) { }
    }
}
