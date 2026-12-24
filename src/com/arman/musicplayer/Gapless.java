package com.arman.musicplayer;

import static com.arman.musicplayer.PlayerSettings.*;

import android.net.Uri;

/**
 * v27.4: queuing the next song for a gapless join, out of PlayerService. Same behaviour as before: ExoPlayer
 * pre-buffers the next song (local, cached or a preloadable online stream) and joins the two without a gap.
 * The queued state (nextTrack, nextIndex, ...) and cancelNext stay on the service.
 */
final class Gapless {
    private Gapless() {}

    /** Pure: may the next song be queued? Not with crossfade, repeat-one, "stop after this song", an A-B loop,
     *  radio, a one-song queue, gapless turned off, or before the current song is ready. */
    static boolean allowed(boolean on, int crossfadeS, int repeatMode, boolean sleepEndOfSong, int abA,
                           boolean live, int queueSize, boolean prepared) {
        return on && crossfadeS <= 0 && repeatMode != 1 && !sleepEndOfSong && abA < 0 && !live && queueSize >= 2 && prepared;
    }

    /** Pure: is a queued next song no longer right? A setting changed, or the queue moved under it. */
    static boolean staleFor(boolean on, int crossfadeS, int repeatMode, boolean sleepEndOfSong, int abA, boolean queueStillMatches) {
        return crossfadeS > 0 || sleepEndOfSong || repeatMode == 1 || abA >= 0 || !on || !queueStillMatches;
    }

    static boolean stale(PlayerService s) {
        java.util.List<PlayerService.Track> q = PlayerService.PS.queue();
        boolean matches = s.nextIndex < q.size() && q.get(s.nextIndex) == s.nextTrack;
        return staleFor(s.gaplessOn(), crossfade, PlayerService.PS.repeatMode(), sleepEndOfSong, abA, matches);
    }

    static void prepare(PlayerService s) {
        s.cancelNext();
        PlayerService.Track t = PlayerService.current();
        if (t == null || !allowed(s.gaplessOn(), crossfade, PlayerService.PS.repeatMode(), sleepEndOfSong, abA, t.live,
                PlayerService.PS.queue().size(), s.isPrepared())) return;
        int ni = PlayerService.PS.shuffle() ? s.plannedShuffle() : PlayerService.PS.nextInOrder();   // v19.4: the same pick the tag pre-read used
        PlayerService.Track nt = PlayerService.PS.queue().get(ni);
        if (nt.live) return;
        // v22.9: an online song next is queued too, so ExoPlayer starts loading it before this one ends.
        // A song saved by OnlineCache plays from the file.
        String nu = nt.uri;
        boolean online = false;
        if (!PlayerService.isLocalUri(nu)) {
            if (!PlayFormats.canPreloadOnline(nu, nt.source, nt.live)) return;
            java.io.File cf = OnlineCache.cached(s, nt);
            nu = cf != null && cf.length() > 10000 ? Uri.fromFile(cf).toString() : Net.audiusStream(nt.uri);
            online = nu.startsWith("http");
        }
        // v16.5: songs played through MediaPlayer (MIDI & co., or the current one fell back) are not queued.
        if (online ? !s.mp.canQueueOnline(nu) : !s.mp.canQueueNext(nu, nt.path)) return;
        try {
            s.mp.setNext(nu);
            s.nextTrack = nt; s.nextIndex = ni; s.nextReady = true; s.nextOnline = online;
            s.nextSkip = AudioFx.skipTo(s, nt);
            Rg.prefetch(s, nt, null);   // v18.9: its gain is ready when the gapless switch happens
        } catch (Throwable e) { AppLog.w("PlayerService/queueNext", e); s.cancelNext(); }
    }
}
