package com.arman.musicplayer;

import static com.arman.musicplayer.PlayerSettings.*;

/**
 * v26.9: crossfade between songs, out of PlayerService. Same behaviour as before (v11.0 smart length): near the
 * end of a song the playing player becomes the fading one, the next song starts silent and the two volumes swap
 * over the fade. The players themselves (mp, fadeOut) stay on the service.
 */
final class Crossfade {
    private Crossfade() {}

    /** Pure: how far an active fade is, 0..1. */
    static float progress(long now, long start, int xfadeMs, int settingMs) {
        return Math.min(1f, (now - start) / (float) Math.max(1, xfadeMs > 0 ? xfadeMs : settingMs));
    }

    /** Pure: a crossfade of xms should start now: the song is long enough (over twice the fade) and within xms of its end. */
    static boolean due(int dur, int pos, int xms) { return !(dur <= xms * 2 || dur - pos > xms); }

    /** Pure: may this song crossfade at all? Not radio, repeat-one, an A-B loop, a one-song queue or "stop after this song". */
    static boolean allowed(boolean live, int repeatMode, int abA, int queueSize, boolean sleepEndOfSong) {
        return !live && repeatMode != 1 && abA < 0 && queueSize >= 2 && !sleepEndOfSong;
    }

    static void tick(PlayerService s) {
        long now = System.currentTimeMillis();
        int ms = crossfade * 1000;
        // ramp an active fade
        if (s.fadeOut != null && s.fadeStart > 0) {
            float f = progress(now, s.fadeStart, s.xfadeMs, ms);
            try { PlayerService.setVol(s.fadeOut, 1f - f); } catch (Exception e) { AppLog.w("PlayerService/crossfadeTick", e); }
            if (s.isPrepared()) try { PlayerService.setVol(s.mp, f); } catch (Exception e) { AppLog.w("PlayerService/crossfadeTick#2", e); }
            if (f >= 1f) end(s);
            return;
        }
        if (ms <= 0 || s.fadeOut != null || !s.isPlaying()) return;
        PlayerService.Track t = PlayerService.current();
        if (t == null || !allowed(t.live, PlayerService.PS.repeatMode(), abA, PlayerService.PS.queue().size(), sleepEndOfSong)) return;
        // v11.0 smart crossfade: the length follows both songs' energy (next one known unless shuffling)
        PlayerService.Track peek = PlayerService.PS.shuffle() ? null : PlayerService.PS.queue().get(PlayerService.PS.nextInOrder());
        int xms = AudioFx.smartFadeMs(s, ms, t, peek);
        if (!due(s.duration(), s.position(), xms)) return;
        s.xfadeMs = xms;
        // start crossfade into the next song
        s.cancelNext();   // the fading player must end, not roll into a queued gapless song
        s.savePodPos(); s.podUri = null;
        Xp out = s.mp;
        s.fadeOut = out;
        out.setOnCompletionListener(p -> end(s));
        out.setOnErrorListener((p, e) -> end(s));
        out.setOnAdvanceListener(null);
        out.setOnIcyListener(null);
        out.setOnNextFailedListener(null);
        s.mp = null; s.prepared = false;
        s.fadePending = true;
        s.advanceIndex();
        s.playCurrent();
    }

    static void end(PlayerService s) {
        if (s.fadeOut != null) { try { s.fadeOut.release(); } catch (Exception e) { AppLog.w("PlayerService/endFade", e); } s.fadeOut = null; }
        s.fadeStart = 0; s.fadePending = false;
        if (s.isPrepared()) try { PlayerService.setVol(s.mp, 1f); } catch (Exception e) { AppLog.w("PlayerService/endFade#2", e); }
    }
}
