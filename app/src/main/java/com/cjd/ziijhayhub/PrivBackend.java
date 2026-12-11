package com.cjd.ziijhayhub;

import java.io.IOException;
import java.io.InputStream;

/**
 * One privileged way of installing an app file without the system
 * installer's screen. Two implementations:
 *
 *   - ROOT — a helper process running as root (RootBackend);
 *   - SHIZUKU — a helper service in Shizuku's shell process
 *     (ShizukuBackend).
 *
 * Both talk to a {@link PrivServer} through {@link PrivClient};
 * the install flow cannot tell the difference, which is the
 * point. (Ported from Pack by CJVFX, whose backend interface also
 * lists, reads and writes game folders. The Hub only ever needs
 * this one job, so its interface carries only this.)
 *
 * Implementations are used from one thread at a time.
 */
public interface PrivBackend {

    /**
     * Streams the app file to the helper, which stages it and
     * installs it with `pm install -r`. Throws with a plain
     * message when the install does not go through.
     */
    void install(InputStream apk, String fileName) throws IOException;

    /** Releases the helper (process / service binding), if any. */
    void close();
}
