package com.arman.musicplayer;

/**
 * v27.3: the per-tick bookkeeping of a playing song, out of PlayerService's tick. Same behaviour as before:
 * a song counts as played after half its length (at most 30 s, a minute for radio), listening time is
 * saved every 30 s or on pause, and a long online song is handed to the cache at 90%.
 */
final class PlayCount {
    private PlayCount() {}

    static final int STEP_MS = 100;

    /** Pure: how long a song must play before it counts. */
    static int need(boolean live, int durMs) {
        return live ? 60000 : (durMs > 0 ? Math.min(30000, durMs / 2) : 30000);
    }

    /** Pure: hand a streaming song to the offline cache now? Only songs over a minute, once past 90%. */
    static boolean cacheDue(int durMs, int posMs) { return durMs > 60000 && posMs > durMs * 0.9; }

    /** Pure: write the listening time now? Every 30 s, or as soon as playback stops. */
    static boolean flushDue(long listenMs, boolean playing) { return listenMs >= 30000 || (!playing && listenMs > 0); }

    static void tick(PlayerService s) {
        boolean playing = s.isPlaying();
        if (playing) {
            s.listenMs += STEP_MS;
            PlayerService.Track ct = PlayerService.current();
            if (!s.cacheAsked && s.streaming && OnlineCache.eligible(ct) && cacheDue(s.duration(), s.position())) {
                s.cacheAsked = true; OnlineCache.save(s, ct);
            }
            if (!s.counted && ct != null) {
                s.playedMs += STEP_MS;
                if (s.playedMs >= need(ct.live, s.duration())) {
                    s.counted = true; Stats.countPlay(s, ct); Taste.onlineSignal(s, ct, 1); Learn.onPlay(s, ct);
                }
            }
        }
        if (flushDue(s.listenMs, playing)) { Stats.addTime(s, s.listenMs); s.listenMs = 0; }
    }
}
