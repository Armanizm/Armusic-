package com.arman.musicplayer;

import android.os.Handler;
import android.os.Looper;

/** v24.4: notices when the screen freezes (the main thread is blocked for 5 s or more) and keeps the
 *  main thread's stack in the crash list as a non-fatal "freeze", so the problem report shows where it hung.
 *  Runs only while the app is on screen; one background thread, a tick every 2 s. */
final class MainWatchdog {
    static final long TICK_MS = 2000L, FREEZE_MS = 5000L;
    private static Thread thread;
    private static volatile long lastBeat;
    private static volatile boolean reported;

    private MainWatchdog() {}

    /** Pure: is this a freeze worth recording? Not again for the same freeze. */
    static boolean frozen(long now, long lastBeat, boolean alreadyReported) {
        return !alreadyReported && lastBeat > 0 && now - lastBeat >= FREEZE_MS;
    }

    static synchronized void start(final android.content.Context app) {
        if (thread != null) return;
        final Handler main = new Handler(Looper.getMainLooper());
        lastBeat = android.os.SystemClock.uptimeMillis();
        reported = false;
        final Runnable beat = () -> { lastBeat = android.os.SystemClock.uptimeMillis(); reported = false; };
        thread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                main.post(beat);
                try { Thread.sleep(TICK_MS); } catch (InterruptedException e) { return; }
                long now = android.os.SystemClock.uptimeMillis();
                if (frozen(now, lastBeat, reported)) {
                    reported = true;
                    try {
                        StringBuilder sb = new StringBuilder("Screen froze for ").append((now - lastBeat) / 1000).append(" s\n");
                        for (StackTraceElement el : Looper.getMainLooper().getThread().getStackTrace()) sb.append("    at ").append(el).append('\n');
                        CrashStore.record(CrashStore.dir(app), System.currentTimeMillis(), "main (freeze)", sb.toString(), false);
                    } catch (Throwable ignored) { /* never let the watchdog itself crash the app */ }
                }
            }
        }, "armusic-watchdog");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    static synchronized void stop() {
        if (thread != null) { thread.interrupt(); thread = null; }
    }
}
