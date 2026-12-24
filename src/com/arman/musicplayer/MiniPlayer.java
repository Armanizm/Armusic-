package com.arman.musicplayer;

import android.annotation.SuppressLint;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Mini player bar and its animations.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class MiniPlayer {
    final MainActivity ma; final UiKit kit;

    MiniPlayer(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // ---------- mini player ----------
    // v19.0: the mini player's touch listener only adds swipe/drag; a plain tap falls through to the row's own
    // click (returns false), so performClick runs as usual. TalkBack gets next/previous as actions instead of swipes.
    @SuppressLint("ClickableViewAccessibility")
    View buildMini() {
        ma.mini = new LinearLayout(ma);
        ma.mini.setOrientation(LinearLayout.VERTICAL);
        ma.mini.setBackground(GlassStyle.glass(ma, MainActivity.CARD, 26));
        if (GlassStyle.glassOn(ma)) GlassStyle.lift(ma, ma.mini, 6);
        LinearLayout.LayoutParams ml = kit.lp(MainActivity.MP, MainActivity.WC, 0);
        ml.setMargins(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(2));
        ma.mini.setLayoutParams(ml);
        ma.mini.setClipToOutline(true);

        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.miniArt = kit.art(Ui.MEDIUM);
        row.addView(ma.miniArt, kit.lp(kit.dp(50), kit.dp(50), 0));
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(kit.dp(12), 0, kit.dp(8), 0);
        ma.miniTitle = kit.text("Nothing playing", Ui.TEXT_LEAD, MainActivity.TXT, true);
        ma.miniTitle.setSingleLine(true); ma.miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        ma.miniSub = kit.text("Pick a song or a station", Ui.TEXT_SMALL, MainActivity.SUB, false);
        ma.miniSub.setSingleLine(true); ma.miniSub.setEllipsize(TextUtils.TruncateAt.END);
        ma.miniTitle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);   // v20.7: Persian titles start where English ones do
        ma.miniSub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout titleRow = new LinearLayout(ma);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        ma.miniEq = new EqBars(ma);
        LinearLayout.LayoutParams eql = kit.lp(kit.dp(14), kit.dp(12), 0); eql.setMarginEnd(kit.dp(6));
        titleRow.addView(ma.miniEq, eql);
        ma.miniEq.setVisibility(View.GONE);
        titleRow.addView(ma.miniTitle, kit.lp(0, MainActivity.WC, 1));
        tx.addView(titleRow); tx.addView(ma.miniSub);
        ma.miniText = tx;
        row.addView(tx, kit.lp(0, MainActivity.WC, 1));
        ma.miniPlay = kit.icon(R.drawable.ic_play, 44, MainActivity.ON_ACC);
        ma.miniPlay.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.miniPlay.setBackground(kit.gradient(22));
        row.addView(ma.miniPlay);
        ImageView next = kit.icon(R.drawable.ic_next, 40, MainActivity.TXT);
        next.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        LinearLayout.LayoutParams nl = kit.lp(kit.dp(40), kit.dp(40), 0); nl.setMarginStart(kit.dp(6));
        row.addView(next, nl);
        ma.mini.addView(row);

        ma.miniProgressTrack = new FrameLayout(ma);
        ma.miniProgressTrack.setBackgroundColor((MainActivity.TXT & 0x00FFFFFF) | 0x22000000);
        ma.miniProgress = new View(ma);
        ma.miniProgressBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{MainActivity.ACCENT, MainActivity.ACCENT2});
        ma.miniProgress.setBackground(ma.miniProgressBg);
        ma.miniProgressTrack.addView(ma.miniProgress, new FrameLayout.LayoutParams(0, MainActivity.MP));
        ma.mini.addView(ma.miniProgressTrack, kit.lp(MainActivity.MP, kit.dp(3), 0));

        row.setOnClickListener(v -> { if (PlayerService.current() != null) ma.nowPlayingUi.openNowPlaying(); });
        final float[] down = new float[2];
        final int swipe = kit.dp(60);
        row.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down[0] = e.getRawX(); down[1] = e.getRawY(); if (ma.sheet != null) ma.sheet.down(e); break;
                case MotionEvent.ACTION_MOVE: {
                    if (ma.sheet != null && ma.sheet.move(e, v)) return true;   // v15.0: drag up to pull Now Playing open
                    float dx = e.getRawX() - down[0];
                    if (Math.abs(dx) > Math.abs(e.getRawY() - down[1])) v.setTranslationX(dx * 0.4f);
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (ma.sheet != null && ma.sheet.up(e)) { v.setPressed(false); return true; }
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    v.animate().translationX(0).setDuration(150).start();
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dx) > swipe && Math.abs(dx) > Math.abs(dy) * 1.5f && PlayerService.current() != null) {
                        v.setPressed(false);
                        ma.miniDir = dx < 0 ? 1 : -1;
                        Touch.tick(v);
                        PlayerService.send(ma, dx < 0 ? PlayerService.A_NEXT : PlayerService.A_PREV);
                        return true;
                    }
                    break;
                }
            }
            return false;
        });
        A11y.songActions(row, () -> { ma.miniDir = 1; PlayerService.send(ma, PlayerService.A_NEXT); },
                () -> { ma.miniDir = -1; PlayerService.send(ma, PlayerService.A_PREV); });
        ma.miniPlay.setOnClickListener(v -> { Touch.tick(v); Depth.shock(v); togglePlay(); });
        next.setOnClickListener(v -> { if (PlayerService.current() != null) { Touch.tick(v); ma.miniDir = 1; PlayerService.send(ma, PlayerService.A_NEXT); } });
        return ma.mini;
    }

    void togglePlay() {
        if (PlayerService.current() == null) {
            if (!ma.shownSongs.isEmpty()) PlayerService.playQueue(ma, ma.shownSongs, 0);
            else ma.toast("Pick a song or a station first");
        } else if (PlayerService.inst == null) PlayerService.send(ma, PlayerService.A_PLAY);
        else PlayerService.send(ma, PlayerService.A_TOGGLE);
    }

    /** Mini player motion: slide on song change, pulsing art and bars while playing, bounce on play/pause. */
    void animateMini(PlayerService.Track t, boolean playing) {
        if (ma.miniText == null) return;
        String uri = t == null ? null : t.uri;
        boolean changed = !String.valueOf(uri).equals(String.valueOf(ma.miniLastUri));
        if (changed && ma.miniLastUri != null && uri != null) {
            float off = kit.dp(40) * ma.miniDir;
            ma.miniText.setTranslationX(off); ma.miniText.setAlpha(0f);
            ma.miniText.animate().translationX(0).alpha(1f).setDuration(260)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            ma.miniArt.setScaleX(0.8f); ma.miniArt.setScaleY(0.8f); ma.miniArt.setAlpha(0.3f);
            ma.miniArt.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                    .withEndAction(() -> setMiniPulse(PlayerService.inst != null && PlayerService.inst.isPlaying())).start();
            ma.miniDir = 1;
        }
        ma.miniLastUri = uri;
        if (ma.miniLastPlaying != null && ma.miniLastPlaying != playing && Feel.playBounce(Touch.level(ma))) {   // v16.9: Lively only
            ma.miniPlay.animate().cancel();
            ma.miniPlay.setScaleX(0.75f); ma.miniPlay.setScaleY(0.75f);
            ma.miniPlay.animate().scaleX(1f).scaleY(1f).setDuration(280)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
        }
        ma.miniLastPlaying = playing;
        ma.miniEq.setVisibility(t != null ? View.VISIBLE : View.GONE);
        ma.miniEq.setPlaying(playing);
        if (!changed) setMiniPulse(playing);
    }

    void setMiniPulse(boolean on) {
        if (on) {
            if (ma.miniPulse != null && ma.miniPulse.isRunning()) return;
            ma.miniPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(ma.miniArt,
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.07f),
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.07f));
            ma.miniPulse.setDuration(900);
            ma.miniPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            ma.miniPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            ma.miniPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            ma.miniPulse.start();
        } else {
            if (ma.miniPulse != null) { ma.miniPulse.cancel(); ma.miniPulse = null; }
            ma.miniArt.animate().scaleX(1f).scaleY(1f).setDuration(200).start();
        }
    }
}
