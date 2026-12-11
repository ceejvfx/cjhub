package com.cjd.ziijhayhub;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * The helper side of {@link PrivProtocol}: serves folder listings
 * and file streams with plain java.io.File, and — the command the
 * Hub uses — stages a streamed app file and installs it with
 * `pm install -r`, which works because the process this runs in
 * (root, or Shizuku's shell) is allowed to install apps directly.
 *
 * Pure Java — it runs inside the root helper process and inside
 * the Shizuku service process.
 *
 * Safety: this server only ever receives requests from ZiiJhay Hub
 * itself. As a second line of defence, writes and deletes refuse
 * any path containing a ".." step, and installs refuse any file
 * name that is not a plain "*.apk" name.
 */
public final class PrivServer {

    /** Serves until the app side closes the streams. Always writes
     *  the handshake first. */
    public void serve(InputStream rawIn, OutputStream rawOut) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn, 64 * 1024));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(rawOut, 64 * 1024));
        out.writeInt(PrivProtocol.MAGIC);
        out.writeInt(PrivProtocol.VERSION);
        out.flush();
        try {
            while (true) {
                byte cmd = in.readByte();
                switch (cmd) {
                    case PrivProtocol.CMD_LIST: doList(in, out); break;
                    case PrivProtocol.CMD_READ: doRead(in, out); break;
                    case PrivProtocol.CMD_WRITE: doWrite(in, out); break;
                    case PrivProtocol.CMD_STAT: doStat(in, out); break;
                    case PrivProtocol.CMD_MKDIRS: doMakeDirs(in, out); break;
                    case PrivProtocol.CMD_DELETE: doDelete(in, out); break;
                    case PrivProtocol.CMD_PING:
                        PrivProtocol.writeStatus(out, null);
                        break;
                    case PrivProtocol.CMD_INSTALL: doInstall(in, out); break;
                    default:
                        PrivProtocol.writeStatus(out, "Unknown command.");
                        break;
                }
            }
        } catch (IOException closed) {
            // The app went away (or was killed). Nothing to clean up:
            // every command above is self-contained.
        }
    }

    private void doList(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        File dir = new File(path);
        File[] children = dir.isDirectory() ? dir.listFiles() : null;
        if (children == null) {
            PrivProtocol.writeStatus(out, "The folder could not be read: " + path);
            return;
        }
        PrivProtocol.writeStatus(out, null);
        out.writeInt(children.length);
        for (File child : children) {
            boolean isDir = child.isDirectory();
            out.writeUTF(child.getName());
            out.writeBoolean(isDir);
            out.writeLong(isDir ? 0 : child.length());
            out.writeLong(child.lastModified());
        }
        out.flush();
    }

    private void doRead(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        File file = new File(path);
        FileInputStream fis;
        try {
            fis = new FileInputStream(file);
        } catch (IOException e) {
            PrivProtocol.writeStatus(out, "The file could not be opened: " + path);
            return;
        }
        PrivProtocol.writeStatus(out, null);
        String error = null;
        try (InputStream src = fis) {
            byte[] buf = new byte[PrivProtocol.CHUNK];
            int n;
            while ((n = src.read(buf)) > 0) {
                out.writeInt(n);
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException e) {
            error = "The file stopped reading halfway: " + path;
        }
        out.writeInt(0);
        PrivProtocol.writeStatus(out, error);
    }

    private void doWrite(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        if (!isSafeAbsolute(path)) {
            // Still drain nothing — the client waits for the status
            // before sending chunks, so it is safe to answer at once.
            PrivProtocol.writeStatus(out, "That place cannot be written to.");
            return;
        }
        File file = new File(path);
        File parent = file.getParentFile();
        OutputStream dst;
        try {
            if (parent != null && !parent.exists()) parent.mkdirs();
            dst = new FileOutputStream(file);
        } catch (IOException e) {
            PrivProtocol.writeStatus(out, "The file could not be made: " + path);
            return;
        }
        PrivProtocol.writeStatus(out, null);
        String error = null;
        try (OutputStream sink = dst) {
            byte[] buf = new byte[PrivProtocol.CHUNK];
            while (true) {
                int len = in.readInt();
                if (len == 0) break;
                if (len < 0 || len > PrivProtocol.CHUNK) {
                    throw new IOException("Bad chunk size.");
                }
                in.readFully(buf, 0, len);
                sink.write(buf, 0, len);
            }
        } catch (IOException e) {
            error = "The file stopped writing halfway: " + path;
            try { file.delete(); } catch (Exception ignored) { }
        }
        PrivProtocol.writeStatus(out, error);
    }

    /**
     * CMD_INSTALL: receive one app file as chunk frames, stage it
     * in /data/local/tmp (the folder Android's own installer tools
     * stage downloads in, readable by the package manager), run
     * `pm install -r` on it, then remove the staged copy either
     * way. The final status carries the plain result.
     */
    private void doInstall(DataInputStream in, DataOutputStream out) throws IOException {
        String name = in.readUTF();
        if (!isSafeApkName(name)) {
            // The client waits for this status before sending any
            // chunks, so it is safe to answer at once.
            PrivProtocol.writeStatus(out, "That file cannot be installed.");
            return;
        }
        File staged = new File("/data/local/tmp", name);
        OutputStream dst;
        try {
            dst = new FileOutputStream(staged);
        } catch (IOException e) {
            PrivProtocol.writeStatus(out, "The app file could not be staged for install.");
            return;
        }
        PrivProtocol.writeStatus(out, null);
        String error = null;
        try (OutputStream sink = dst) {
            byte[] buf = new byte[PrivProtocol.CHUNK];
            while (true) {
                int len = in.readInt();
                if (len == 0) break;
                if (len < 0 || len > PrivProtocol.CHUNK) {
                    throw new IOException("Bad chunk size.");
                }
                in.readFully(buf, 0, len);
                sink.write(buf, 0, len);
            }
        } catch (IOException e) {
            error = "The app file stopped arriving halfway.";
        }
        if (error == null) {
            error = runPmInstall(staged);
        }
        try { staged.delete(); } catch (Exception ignored) { }
        PrivProtocol.writeStatus(out, error);
    }

    /** Runs `pm install -r <file>`; returns null on success, else
     *  a plain-English reason carrying Android's own verdict. */
    private static String runPmInstall(File file) {
        Process p = null;
        try {
            p = new ProcessBuilder("/system/bin/pm", "install", "-r",
                    file.getAbsolutePath()).redirectErrorStream(true).start();
            final Process proc = p;
            final StringBuilder sb = new StringBuilder();
            Thread drain = new Thread(() -> {
                try (InputStream in = proc.getInputStream()) {
                    byte[] buf = new byte[512];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        synchronized (sb) {
                            sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                        }
                    }
                } catch (IOException ignored) {
                }
            });
            drain.setDaemon(true);
            drain.start();
            if (!p.waitFor(180, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return "The install took too long and was stopped.";
            }
            drain.join(1000);
            String output;
            synchronized (sb) {
                output = sb.toString();
            }
            if (output.contains("Success")) return null;
            String line = "";
            for (String part : output.split("\n")) {
                if (!part.trim().isEmpty()) {
                    line = part.trim();
                    break;
                }
            }
            return line.isEmpty()
                    ? "Android refused the install."
                    : "Android refused the install: " + line;
        } catch (Exception e) {
            return "The install could not be started on this phone.";
        } finally {
            if (p != null && p.isAlive()) p.destroyForcibly();
        }
    }

    /** Install names are plain "*.apk" file names — no folders. */
    private static boolean isSafeApkName(String name) {
        if (name == null || name.isEmpty() || name.length() > 80) return false;
        if (!name.endsWith(".apk")) return false;
        for (String seg : name.split("/")) {
            if (seg.equals("..")) return false;
        }
        return !name.contains("/") && !name.contains("\\");
    }

    private void doStat(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        File file = new File(path);
        PrivProtocol.writeStatus(out, null);
        boolean exists = file.exists();
        out.writeBoolean(exists);
        if (exists) {
            boolean isDir = file.isDirectory();
            out.writeBoolean(isDir);
            out.writeLong(isDir ? 0 : file.length());
            out.writeLong(file.lastModified());
        }
        out.flush();
    }

    private void doMakeDirs(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        if (!isSafeAbsolute(path)) {
            PrivProtocol.writeStatus(out, "That folder cannot be made.");
            return;
        }
        File dir = new File(path);
        boolean ok = dir.isDirectory() || dir.mkdirs();
        PrivProtocol.writeStatus(out, ok ? null : "The folder could not be made: " + path);
    }

    private void doDelete(DataInputStream in, DataOutputStream out) throws IOException {
        String path = in.readUTF();
        if (!isSafeAbsolute(path)) {
            PrivProtocol.writeStatus(out, "That cannot be removed.");
            return;
        }
        File file = new File(path);
        boolean ok = !file.exists() || deleteRecursively(file);
        PrivProtocol.writeStatus(out, ok ? null : "It could not be removed: " + path);
    }

    private static boolean deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        return file.delete();
    }

    /** Writes stay inside real storage paths: no parent steps. */
    private static boolean isSafeAbsolute(String path) {
        if (path == null || !path.startsWith("/")) return false;
        for (String seg : path.split("/")) {
            if (seg.equals("..")) return false;
        }
        return true;
    }
}
