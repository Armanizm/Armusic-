package com.arman.musicplayer;

import android.os.SystemClock;
import android.view.View;

/**
 * v26.0: views that move a fixed step per frame (visualizers, the mini EQ bars) ran twice as fast on 120 Hz screens.
 * This asks for the next frame about 16.7 ms after the last one, so they move at the same speed on any screen.
 */
final class FramePace {
    private FramePace() { }
    static final long FRAME_MS = 16;

    /** How long to wait before asking for the next frame, given the time since the last one. Pure. */
    static long waitFor(long sinceLast) {
        long w = FRAME_MS - sinceLast;
        return w >= 3 ? w : 0;
    }

    /** Call at the end of onDraw with the time the previous frame was drawn; returns this frame's time. */
    static long next(View v, long lastAt) {
        long now = SystemClock.uptimeMillis();
        long w = lastAt == 0 ? 0 : waitFor(now - lastAt);
        if (w > 0) v.postInvalidateDelayed(w); else v.postInvalidateOnAnimation();
        return now;
    }
}
