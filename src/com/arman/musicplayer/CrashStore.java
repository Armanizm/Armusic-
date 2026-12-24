package com.arman.musicplayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * v18.8: the last few crashes, kept on the phone only (app-private files/crashes, never sent anywhere by itself).
 * One file per crash: "crash-&lt;millis&gt;[-n].txt" = time, thread, then the full stack trace. Only the newest KEEP
 * are kept. A crash that closed the app also leaves a "pending" marker, so the next launch can offer
 * "Report a problem". Plain java.io so it runs in JVM tests; written synchronously because the process is dying.
 */
final class CrashStore {
    private CrashStore() {}

    static final int KEEP = 3;
    static final int MAX_TRACE = 16000;
    static final String PENDING = "pending";

    static final class Crash {
        final long time; final String thread; final String trace;
        Crash(long time, String thread, String trace) { this.time = time; this.thread = thread; this.trace = trace; }
    }

    static File dir(android.content.Context c) { return new File(c.getFilesDir(), "crashes"); }

    /** Saves one crash and drops the oldest beyond KEEP. fatal = the app is about to close. Never throws. */
    static synchronized void record(File dir, long time, String thread, String trace, boolean fatal) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            String t = trace == null ? "" : trace;
            if (t.length() > MAX_TRACE) t = t.substring(0, MAX_TRACE) + "\n… (cut)";
            File f = new File(dir, "crash-" + time + ".txt");
            for (int n = 1; f.exists(); n++) f = new File(dir, "crash-" + time + "-" + n + ".txt");
            write(f, time + "\n" + (thread == null ? "?" : thread) + "\n" + t);
            if (fatal) write(new File(dir, PENDING), String.valueOf(time));
            List<File> all = files(dir);
            for (int i = KEEP; i < all.size(); i++) //noinspection ResultOfMethodCallIgnored
                all.get(i).delete();
        } catch (Throwable ignored) { /* a crash handler must never throw */ }
    }

    /** Saved crashes, newest first. */
    static List<Crash> list(File dir) {
        List<Crash> out = new ArrayList<>();
        for (File f : files(dir)) {
            try {
                String s = read(f);
                int a = s.indexOf('\n'), b = a < 0 ? -1 : s.indexOf('\n', a + 1);
                if (a < 0 || b < 0) continue;
                out.add(new Crash(Long.parseLong(s.substring(0, a).trim()), s.substring(a + 1, b), s.substring(b + 1)));
            } catch (Exception ignored) { /* skip a half-written file */ }
        }
        return out;
    }

    static boolean pending(File dir) { return new File(dir, PENDING).exists(); }

    /**
     * v19.0: a crash on a background thread doesn't close the app, but the work it was doing is gone, so it also
     * marks the next-launch prompt ("bg" + time). A marker left by a closing (main-thread) crash is never replaced.
     */
    static synchronized void markBackground(File dir, long time) {
        try {
            if (pending(dir)) return;
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            write(new File(dir, PENDING), "bg " + time);
        } catch (Throwable ignored) { /* a crash handler must never throw */ }
    }

    /** The pending marker came from a background-thread crash (the app kept running). */
    static boolean pendingBackground(File dir) {
        try { return pending(dir) && read(new File(dir, PENDING)).startsWith("bg"); } catch (Throwable e) { return false; }
    }

    static void clearPending(File dir) { //noinspection ResultOfMethodCallIgnored
        new File(dir, PENDING).delete(); }

    static void clear(File dir) {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** Crash files, newest first (by the time in the name, then the -n counter). */
    static List<File> files(File dir) {
        List<File> out = new ArrayList<>();
        File[] fs = dir.listFiles();
        if (fs == null) return out;
        for (File f : fs) if (f.getName().startsWith("crash-") && f.getName().endsWith(".txt")) out.add(f);
        out.sort((x, y) -> {
            long[] a = key(x.getName()), b = key(y.getName());
            int c = Long.compare(b[0], a[0]);
            return c != 0 ? c : Long.compare(b[1], a[1]);
        });
        return out;
    }

    static long[] key(String name) {
        String s = name.substring(6, name.length() - 4);
        int d = s.indexOf('-');
        try {
            return d < 0 ? new long[]{Long.parseLong(s), 0} : new long[]{Long.parseLong(s.substring(0, d)), Long.parseLong(s.substring(d + 1))};
        } catch (NumberFormatException e) { return new long[]{0, 0}; }
    }

    static void write(File f, String s) throws java.io.IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
    }

    static String read(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}
