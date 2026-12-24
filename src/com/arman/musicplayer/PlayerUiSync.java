package com.arman.musicplayer;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Environment;
import android.widget.PopupMenu;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.arman.musicplayer.MainActivity.*;

import static com.arman.musicplayer.MainActivity.*;

/** Keeps the mini player, Now Playing and the rest of the screen in step with the player (onPlayerChanged). Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class PlayerUiSync {
    private String miniFor;   // v24.8: the song the mini cover last showed
    final MainActivity ma; final UiKit kit;

    PlayerUiSync(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    void onPlayerChanged() {
        PlayerService s = PlayerService.inst;
        PlayerService.Track t = PlayerService.current();
        boolean playing = s != null && s.isPlaying();
        ma.maybeAskNotifications(playing);
        VisCycle.maybeCycle(ma, t);
        SleepNudge.sleepNudge(ma, t, playing);
        ma.miniPlayer.animateMini(t, playing);
        if (ma.aurora != null) ma.aurora.setPlaying(playing);
        if (ma.npBurst != null) ma.npBurst.playing = playing;
        if (ma.npDeck != null) ma.npDeck.setRingPlaying(playing);   // v15.4 spinning ring
        if (ma.npLastPlaying == null || ma.npLastPlaying != playing) {
            float sc = playing || t == null ? 1f : 0.86f;
            ma.npArt.animate().scaleX(sc).scaleY(sc).setDuration(ma.npLastPlaying == null ? 0 : 420)
                    .setInterpolator(playing ? new android.view.animation.OvershootInterpolator(1.4f) :
                            new android.view.animation.DecelerateInterpolator()).start();
            if (ma.npLastPlaying != null && Feel.playBounce(Touch.level(ma))) {   // v16.9: the bounce is the Lively look
                ma.npPlay.setScaleX(0.75f); ma.npPlay.setScaleY(0.75f);
                ma.npPlay.animate().scaleX(1f).scaleY(1f).setDuration(280)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
            }
            ma.npLastPlaying = playing;
        }
        if (ma.npSpin != null) {
            if (playing && ma.nowPlaying.getVisibility() == View.VISIBLE) { if (!ma.npSpin.isStarted()) ma.npSpin.start();
                    else if (ma.npSpin.isPaused()) ma.npSpin.resume(); }
            else if (ma.npSpin.isRunning()) ma.npSpin.pause();
        }
        if (t == null) {
            if (ma.npIcy != null) ma.npIcy.setVisibility(View.GONE);
            Tr.text(ma.miniTitle, "Nothing playing"); Tr.text(ma.miniSub, "Pick a song or a station");
            ImageLoader.load(ma, null, ma.miniArt, R.drawable.art_placeholder, 160);
        } else {
            String sub = PlayerService.status.isEmpty() ? MoreUi.sub(t, t.subtitle) : PlayerService.status;
            if (ma.npIcy != null) ma.npIcy.setVisibility(Icy.now(t) != null ? View.VISIBLE : View.GONE);
            Tr.raw(ma.miniTitle).setText(t.title); Tr.raw(ma.miniSub).setText(Bidi.iso(sub));   // v21.8
            if (ma.npTitleFor != null && !ma.npTitleFor.equals(t.uri) && ma.nowPlaying.getVisibility() == View.VISIBLE) {
                final String nt0 = t.title, ns0 = sub;
                if (ma.nowPlayingUi.liquid != null) ma.nowPlayingUi.liquid.drip();   // v21.0 test
                for (View tv : new View[]{ma.npTitle, ma.npSub}) {
                    tv.animate().cancel();
                    tv.animate().alpha(0f).translationY(-kit.dp(12)).setDuration(130).withEndAction(() -> {
                        if (tv == ma.npTitle) ma.npTitle.setText(nt0); else ma.npSub.setText(ns0);
                        tv.setTranslationY(kit.dp(14));
                        tv.animate().alpha(1f).translationY(0).setDuration(320).setStartDelay(tv == ma.npSub ? 60 : 0)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                    }).setStartDelay(0).start();
                }
            } else if (ma.npTitle.getAlpha() == 1f) { Tr.raw(ma.npTitle).setText(t.title); Tr.raw(ma.npSub).setText(sub); }
            ma.npTitleFor = t.uri;
            String nt = ma.nowPlayingUi.noteFor(t);
            Tr.text(ma.npNote, "✎ " + nt);
            ma.npNote.setVisibility(nt.isEmpty() ? View.GONE : View.VISIBLE);
            ImageView mv = ma.miniArt;
            ImageLoader.load(ma, t.art, mv, new Depth.Monogram(ma, t.title), R.drawable.art_placeholder, 160);
            if (miniFor != null && !miniFor.equals(t.uri)) Depth.coin(mv);   // v24.8
            miniFor = t.uri;
            if (!String.valueOf(t.art).equals(ma.lastArt)) {
                ma.lastArt = String.valueOf(t.art);
                ImageLoader.load(ma, t.art, ma.npArt, R.drawable.art_placeholder, 900);
                ma.npSeek.setSeed(t.uri.hashCode());
                ma.nowPlayingUi.tintNowPlaying(ma.lastArt);
                ma.artTint.coverColors(t.art);
            }
        }
        boolean live = t != null && t.live;
        ma.npSeek.setSeekEnabled(!live);
        if (live) { ma.npSeek.setProgress(1); Tr.text(ma.npCur, "LIVE"); Tr.text(ma.npTot, ""); ma.miniProgress.getLayoutParams().width = 0; }
        int playRes = playing ? R.drawable.ic_pause : R.drawable.ic_play;
        Touch.setPlayIcon(ma.miniPlay, playRes);   // v16.9: cross-fade / turn between play and pause
        Touch.setPlayIcon(ma.npPlay, playRes);
        String playCd = Tr.t(playing ? "Pause" : "Play");
        ma.miniPlay.setContentDescription(playCd); ma.npPlay.setContentDescription(playCd);
        ma.npShuffle.setContentDescription(Tr.t(PlaybackState.get().shuffle() ? "Shuffle on" : "Shuffle off"));
        ma.npRepeat.setContentDescription(Tr.t(PlaybackState.get().repeatMode() == 1 ? "Repeat one" : "Repeat all"));
        ma.npShuffle.setImageTintList(ColorStateList.valueOf(PlaybackState.get().shuffle() ? ACCENT : SUB));
        ma.npRepeat.setImageResource(PlaybackState.get().repeatMode() == 1 ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        ma.npRepeat.setImageTintList(ColorStateList.valueOf(PlaybackState.get().repeatMode() == 1 ? ACCENT : SUB));
        kit.setPill(ma.npAB, PlayerSettings.abA >= 0);
        Tr.text(ma.npSpeed, (PlayerSettings.speed == (int) PlayerSettings.speed ? String.format(java.util.Locale.US, "%.1f",
                PlayerSettings.speed) : String.valueOf(PlayerSettings.speed)) + "x");
        kit.setPill(ma.npSpeed, Math.abs(PlayerSettings.speed - 1f) > 0.01f);
        ma.npSpeed.setVisibility(live ? View.GONE : View.VISIBLE);
        ma.npLyrics.setVisibility(live ? View.GONE : View.VISIBLE);
        boolean spoken = t != null && ("Podcast".equals(t.source) || "Audiobook".equals(t.source));
        ma.npBack.setVisibility(spoken ? View.VISIBLE : View.GONE);
        ma.npFwd.setVisibility(spoken ? View.VISIBLE : View.GONE);
        ma.npMark.setVisibility(spoken ? View.VISIBLE : View.GONE);
        ma.driveMode.updateDrive();
        ma.npAB.setText(PlayerSettings.abB >= 0 ? "A-B ✓" : PlayerSettings.abA >= 0 ? "A-…" : "A-B");
        ma.npVis.playing = playing;
        boolean fav = t != null && ma.playlistOps.isFav(t);
        ma.npFav.setImageResource(fav ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
        ma.npFav.setContentDescription(Tr.t(fav ? "Remove from favorites" : "Add to favorites"));
        ma.npFav.setImageTintList(ColorStateList.valueOf(fav ? ACCENT : TXT));
        ma.npDl.setVisibility(t != null && ma.trackMenu.canDownload(t) ? View.VISIBLE : View.GONE);
        ma.nowPlayingUi.attachVisualizer();
        ma.songsAdapter.notifyDataSetChanged();
        ma.detailAdapter.notifyDataSetChanged();
        ma.stationsAdapter.notifyDataSetChanged();
        ma.favAdapter.notifyDataSetChanged();
        if (ma.eqOverlay != null && ma.eqOverlay.getVisibility() == View.VISIBLE && ma.eqBody.getChildCount() == 1 && s != null &&
                s.fx.eq != null) ma.eqScreen.refreshEq();
        if (ma.currentTab == 2) ma.queueScreen.refreshQueue();
    }
}
