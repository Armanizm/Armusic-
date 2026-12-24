package com.arman.musicplayer;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Window;

/**
 * v25.3: if the effects make the phone stutter, ease them off by themselves.
 * Reads only frames the app really draws (no cost while idle). Over a window of 90 frames, when more than
 * a quarter are slow, Lively drops to Subtle for 3 minutes; if it still stutters at Subtle, effects pause.
 */
final class JankGuard {
    private JankGuard() {}

    static final int WINDOW = 90;
    static final long HOLD_MS = 60_000L;   // v26.0: was 3 min

    private static volatile int cap = Feel.LIVELY;
    private static volatile long capUntil = 0;
    private static int frames = 0, slow = 0;
    /** v27.7: slow frames by place for App health, and where the user is right now (set by the activity). */
    static final FrameStats stats = new FrameStats();
    static volatile java.util.function.Supplier<String> where;
    private static Window.OnFrameMetricsAvailableListener listener;
    private static Window watched;

    /** The highest level allowed right now. */
    static int cap() {
        if (cap != Feel.LIVELY && SystemClock.elapsedRealtime() > capUntil) cap = Feel.LIVELY;
        return cap;
    }

    /**
     * A frame is slow when it took more than twice a 60 Hz budget (33 ms), whatever the screen's rate. Pure.
     * v26.0: on 120 Hz screens the old rule (twice a 120 Hz budget, 16.7 ms) counted ordinary frames as slow
     * and switched the animations off for no reason.
     */
    static boolean isSlow(long frameNanos, float refreshHz) {
        return frameNanos > 33_400_000L;
    }

    /**
     * The cap after a window: more than a third of the frames slow steps Lively down to Subtle. Pure.
     * v26.0: it never turns the animations fully off by itself any more; that stays the user's choice.
     */
    static int nextCap(int inUse, int slowFrames, int total) {
        if (total <= 0 || slowFrames * 3 <= total || inUse != Feel.LIVELY) return -1;
        return Feel.SUBTLE;
    }

    /** Back to the user's own setting now (App health › Turn effects back on). */
    static void reset() { cap = Feel.LIVELY; capUntil = 0; frames = 0; slow = 0; }

    static void start(Activity a) {
        try {
            stop();
            final Window w = a.getWindow();
            final float hz = a.getWindowManager().getDefaultDisplay().getRefreshRate();
            listener = (win, m, dropped) -> {
                try {
                    if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1) return;
                    frames++;
                    boolean sl = isSlow(m.getMetric(FrameMetrics.TOTAL_DURATION), hz);
                    if (sl) slow++;
                    java.util.function.Supplier<String> wh = where;
                    stats.add(wh == null ? null : wh.get(), sl);
                    if (frames >= WINDOW) {
                        int inUse = Math.min(Touch.level(a), cap());
                        int next = nextCap(inUse, slow, frames);
                        if (next >= 0) {
                            cap = next;
                            capUntil = SystemClock.elapsedRealtime() + HOLD_MS;
                            AppLog.i(a, "JankGuard: stutter " + slow + "/" + frames + ", effects capped at " + next);
                        }
                        frames = 0; slow = 0;
                    }
                } catch (Throwable t) { /* never let the watcher hurt the app */ }
            };
            w.addOnFrameMetricsAvailableListener(listener, new Handler(Looper.getMainLooper()));
            watched = w;
        } catch (Throwable t) { listener = null; watched = null; }
    }

    static void stop() {
        try { if (watched != null && listener != null) watched.removeOnFrameMetricsAvailableListener(listener); }
        catch (Throwable ignored) { }
        watched = null; listener = null; frames = 0; slow = 0;
    }
}
