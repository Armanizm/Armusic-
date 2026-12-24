package com.arman.musicplayer;

/**
 * v26.8: the paused-player timer, out of PlayerService. Paused with the notification detached for 10 minutes,
 * and no sleep timer or Focus run going: the service saves its spot and stops (PlayerService.stopIdle).
 * Same rules and timing as v18.1.
 */
final class Idle {
    static final long STOP_MS = 10 * 60_000L;

    private final PlayerService s;
    long pausedSince = 0;   // uptime when the notification was detached, 0 = not idle

    Idle(PlayerService s) { this.s = s; }

    /** Pure: should the service stay in the foreground? */
    static boolean keepForeground(boolean playing, boolean loading, boolean fading, boolean focusPaused, boolean pomodoroPausesMusic) {
        return playing || loading || fading || focusPaused || pomodoroPausesMusic;
    }

    /** Pure: stop the paused service now? Not while foreground, not with a sleep timer set or a Focus (Pomodoro) run. */
    static boolean due(long pausedSince, long now, boolean foreground, boolean sleepTimerSet, boolean focusRunning) {
        return pausedSince > 0 && !foreground && !sleepTimerSet && !focusRunning && now - pausedSince >= STOP_MS;
    }

    final Runnable check = new Runnable() {
        @Override public void run() {
            long now = android.os.SystemClock.uptimeMillis();
            if (due(pausedSince, now, s.fg || s.isPlaying(), PlayerSettings.sleepAt > 0 || PlayerSettings.sleepEndOfSong, Pomodoro.running)) s.stopIdle();
            else if (pausedSince > 0 && !s.fg) s.h.postDelayed(this, 60_000L);   // e.g. a sleep timer is still set: look again
        }
    };

    void schedule() {
        if (pausedSince > 0) return;
        pausedSince = android.os.SystemClock.uptimeMillis();
        s.h.removeCallbacks(check);
        s.h.postDelayed(check, STOP_MS);
    }

    void cancel() {
        pausedSince = 0;
        s.h.removeCallbacks(check);
    }
}
