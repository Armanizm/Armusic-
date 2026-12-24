package com.arman.musicplayer;

import android.view.View;
import android.view.ViewGroup;

/**
 * v27.8: the activity's repeating jobs, moved out of MainActivity: the 250 ms progress tick (seek bar, times,
 * mini progress, visualizer, sleep label, lyrics, drive mode), the focus-hub refresh and the karaoke fill frame.
 * Same behaviour as before; MainActivity keeps the fields so every caller is unchanged.
 */
final class UiTicker implements Runnable {
    static final long PERIOD_MS = 250;
    final MainActivity ma;
    UiTicker(MainActivity ma) { this.ma = ma; }

    /** Width of the mini progress bar for a fraction of the song; clamped so a bad position never overflows. Pure. */
    static int progressWidth(int trackWidth, float f) {
        if (trackWidth <= 0 || !(f > 0)) return 0;
        return (int) (trackWidth * Math.min(1f, f));
    }

    @Override public void run() {
        PlayerService s = PlayerService.inst;
        PlayerService.Track t = PlayerService.current();
        boolean live = t != null && t.live;
        if (s != null && !live) {
            int d = s.duration(), p = s.position();
            float f = d > 0 ? p / (float) d : 0;
            if (!ma.npSeek.isDragging()) ma.npSeek.setProgress(f);
            MainActivity.setIfChanged(ma.npCur, MainActivity.fmt(p)); MainActivity.setIfChanged(ma.npTot, MainActivity.fmt(d));   // v23.5: same text -> no layout (and no Persian pass)
            int w = ma.miniProgressTrack.getWidth();
            ViewGroup.LayoutParams lpp = ma.miniProgress.getLayoutParams();
            int nw = progressWidth(w, f);
            if (lpp.width != nw) { lpp.width = nw; ma.miniProgress.setLayoutParams(lpp); }   // v23.5: no layout pass when nothing moved
            ma.npSeek.setAB(PlayerSettings.abA >= 0 && d > 0 ? PlayerSettings.abA / (float) d : -1,
                    PlayerSettings.abB >= 0 && d > 0 ? PlayerSettings.abB / (float) d : -1);
        }
        ma.npVis.playing = s != null && s.isPlaying();
        BgVis.tick(ma, ma.bgVis, ma.resumedNow);
        if (ma.nowPlaying.getVisibility() == View.VISIBLE) ma.nowPlayingUi.updateSleepLabel();
        ma.lyricsScreen.tickLyrics();
        ma.driveMode.tickDrive();
        ma.ui.postDelayed(this, PERIOD_MS);
    }

    /** Rebuilds the Focus hub every 3 s while it shows, only when the generator or Pomodoro started or stopped. */
    static final class FocusHub implements Runnable {
        final MainActivity ma;
        FocusHub(MainActivity ma) { this.ma = ma; }
        @Override public void run() {
            if (ma.onlineMode != 3 || ma.focusView == null || ma.focusView.getVisibility() != View.VISIBLE) return;
            boolean st = Generator.running || Pomodoro.running;
            if (ma.focusPages.size() == 1 && st != ma.lastGenState) ma.focusScreen.fillFocusHub();
            ma.lastGenState = st;
            ma.ui.postDelayed(this, 3000);
        }
    }

    /** One karaoke fill step per frame while the lyrics are on screen and playing. */
    static final class Karaoke implements Runnable {
        final MainActivity ma;
        Karaoke(MainActivity ma) { this.ma = ma; }
        @Override public void run() {
            ma.karaokeRunning = false;
            try {
                if (ma.lyricsView == null || ma.lyricsView.getVisibility() != View.VISIBLE || !ma.resumedNow) return;
                if (ma.lyricActive < 0 || ma.lyricActive >= ma.lyricLines.size() || !(ma.lyricLines.get(ma.lyricActive) instanceof KaraokeLyrics.KLine)) return;
                if (PlayerService.inst == null || PlayerService.current() != ma.lyricsFor || !ma.kPlaying) return;
                long now = android.os.SystemClock.uptimeMillis();
                long p = ma.kSamplePos + Math.min(600, now - ma.kSampleAt);
                if (p > ma.kShown || ma.kShown - p > 400) ma.kShown = p;
                KaraokeLyrics.KLine kl = (KaraokeLyrics.KLine) ma.lyricLines.get(ma.lyricActive);
                kl.setFill(kl.offsetAt(ma.kShown));
                ma.karaokeRunning = true;
                ma.lyricsScroll.postOnAnimation(this);
            } catch (Throwable t) { AppLog.w("karaoke", t); }
        }
    }
}
