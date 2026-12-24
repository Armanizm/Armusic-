package com.arman.musicplayer;

import static com.arman.musicplayer.PlayerSettings.*;

/**
 * v27.2: the sleep timer's 10-times-a-second step, out of PlayerService's tick. Same behaviour as before:
 * the last 20 s fade the music down, a moving phone (v11.0) adds 10 minutes, and at zero the music pauses.
 */
final class SleepTimer {
    private SleepTimer() {}

    static final long FADE_MS = 20000, EXTEND_MS = 10 * 60000L, MOVED_WINDOW_MS = 120000;

    /** Pure: the volume factor for the time left. 1 = untouched, 0 = time is up (pause), in between = fading. */
    static float level(long left) {
        if (left <= 0) return 0f;
        if (left >= FADE_MS) return 1f;
        return left / (float) FADE_MS;
    }

    /** Pure: extend instead of fading? Only near the end, and only if the phone moved in the last 2 minutes. */
    static boolean extend(long left, boolean movedRecently) { return left < FADE_MS && movedRecently; }

    static void tick(PlayerService s) {
        if (sleepAt > 0 && AudioFx.moveOn(s)) {
            s.still.start(s, s.h);
            long now = System.currentTimeMillis();
            if (extend(sleepAt - now, s.still.movedWithin(MOVED_WINDOW_MS))) {
                sleepAt = now + EXTEND_MS;
                sleepExtended = now;
                unduck(s, "PlayerService/run");
            }
        } else s.still.stop();
        if (sleepAt > 0) {
            float f = level(sleepAt - System.currentTimeMillis());
            if (f <= 0f) {
                sleepAt = 0; s.sleepDucked = false; s.pause(); Generator.stop(); Mix.sleepF = 1f;
                try { if (s.mp != null) PlayerService.setVol(s.mp, 1f); } catch (Exception e) { AppLog.w("PlayerService/run#2", e); }
            } else if (f < 1f && s.isPrepared() && s.fadeOut == null) {
                s.sleepDucked = true; Mix.sleepF = f;
                try { s.reVolAll(); } catch (Exception e) { AppLog.w("PlayerService/run#3", e); }
            }
        } else unduck(s, "PlayerService/run#4");
    }

    private static void unduck(PlayerService s, String where) {
        if (!s.sleepDucked) return;
        s.sleepDucked = false; Mix.sleepF = 1f;
        try { s.reVolAll(); } catch (Exception e) { AppLog.w(where, e); }
    }
}
