package com.arman.musicplayer;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;

/** Floating player bubble drawn over other apps: drag it anywhere, tap to open prev / play-pause / next. */
public class FloatService extends Service {
    /** v17.5: TYPE_APPLICATION_OVERLAY exists from API 26; Android 7.x (min SDK 24) rejects it, so use TYPE_PHONE there. */
    @SuppressWarnings("deprecation")
    static int overlayType() {
        return android.os.Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    WindowManager wm;
    LinearLayout root, controls;
    ImageView bubble, play;
    WindowManager.LayoutParams lp;
    final Handler h = new Handler(Looper.getMainLooper());
    boolean expanded;
    float rot;

    static boolean canDraw(Context c) { return Settings.canDrawOverlays(c); }

    static void sync(Context c) {
        boolean want = c.getSharedPreferences("ui", MODE_PRIVATE).getBoolean("floatPlayer", false);
        Intent i = new Intent(c, FloatService.class);
        if (want && canDraw(c)) { try { c.startService(i); } catch (Exception ignored) { AppLog.w("FloatService/sync", ignored); } }
        else c.stopService(i);
    }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        if (!canDraw(this)) { stopSelf(); return; }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int a1 = MainActivity.ACCENT, a2 = MainActivity.ACCENT2;

        root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE16121F); bg.setCornerRadius(dp(Ui.PILL));
        bg.setStroke(dp(1), (a1 & 0xFFFFFF) | 0x66000000);
        root.setBackground(bg);
        root.setElevation(dp(10));

        bubble = new ImageView(this);
        GradientDrawable bb = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{a1, a2});
        bb.setShape(GradientDrawable.OVAL);
        bubble.setBackground(bb);
        bubble.setImageResource(R.drawable.ic_note);
        bubble.setContentDescription(Tr.t("Armusic player controls"));
        bubble.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        bubble.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.addView(bubble, new LinearLayout.LayoutParams(dp(52), dp(52)));

        controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.addView(btn(R.drawable.ic_prev, 44, v -> act(PlayerService.A_PREV)));
        play = btn(R.drawable.ic_play, 50, v -> act(PlayerService.A_TOGGLE));
        controls.addView(play);
        controls.addView(btn(R.drawable.ic_next, 44, v -> act(PlayerService.A_NEXT)));
        controls.addView(btn(R.drawable.ic_close, 36, v -> {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("floatPlayer", false).apply();
            stopSelf();
        }));
        controls.setVisibility(View.GONE);
        root.addView(controls);

        lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        android.content.SharedPreferences p = getSharedPreferences("ui", MODE_PRIVATE);
        lp.x = p.getInt("floatX", dp(8));
        lp.y = p.getInt("floatY", dp(220));

        bubble.setOnClickListener(v -> toggleExpanded());   // v19.0: a tap is a real click (TalkBack can double-tap it)
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; moved = false;
                        bubble.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true;
                        if (moved) { lp.x = ox + (int) dx; lp.y = oy + (int) dy; try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { AppLog.w("FloatService/onTouch", ignored); } }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        bubble.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        if (!moved) { if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick(); } else snap();
                        return true;
                }
                return false;
            }
        });

        try { wm.addView(root, lp); } catch (Exception e) { stopSelf(); return; }
        root.setScaleX(0f); root.setScaleY(0f);
        root.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
        h.post(tick);
    }

    ImageView btn(int res, int size, View.OnClickListener l) {
        ImageView i = new ImageView(this);
        i.setImageResource(res);
        String cd = MoreUi.desc(res);   // v11.0 accessibility
        if (cd != null) i.setContentDescription(Tr.t(cd));
        i.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        int pad = dp(size * 0.24f);
        i.setPadding(pad, pad, pad, pad);
        i.setOnClickListener(v -> { v.animate().scaleX(0.8f).scaleY(0.8f).setDuration(80).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()).start(); l.onClick(v); });
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return i;
    }

    void act(String a) {
        PlayerService s = PlayerService.inst;
        if (s != null) {
            try {
                if (PlayerService.A_TOGGLE.equals(a)) s.toggle();
                else if (PlayerService.A_NEXT.equals(a)) s.next(true);
                else if (PlayerService.A_PREV.equals(a)) s.prev();
            } catch (Exception ignored) { AppLog.w("FloatService/act", ignored); }
        } else PlayerService.send(this, a);
        h.postDelayed(this::refresh, 150);
    }

    void toggleExpanded() {
        expanded = !expanded;
        if (expanded) {
            controls.setVisibility(View.VISIBLE);
            controls.setAlpha(0f); controls.setTranslationX(-dp(20));
            controls.animate().alpha(1f).translationX(0).setDuration(220).start();
        } else {
            controls.animate().alpha(0f).translationX(-dp(20)).setDuration(160).withEndAction(() -> controls.setVisibility(View.GONE)).start();
        }
    }

    /** Glide to the nearest screen edge after a drag. */
    void snap() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        int w = root.getWidth();
        final int from = lp.x, to = (lp.x + w / 2 < sw / 2) ? dp(4) : sw - w - dp(4);
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(260);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(an -> {
            lp.x = (int) (from + (to - from) * (float) an.getAnimatedValue());
            try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { AppLog.w("FloatService/snap", ignored); }
        });
        va.start();
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("floatX", to).putInt("floatY", lp.y).apply();
    }

    android.os.PowerManager pm;
    boolean screenOn() {
        try { if (pm == null) pm = (android.os.PowerManager) getSystemService(POWER_SERVICE); return pm == null || pm.isInteractive(); }
        catch (Throwable t) { return true; }
    }

    int shown = -1;
    void refresh() {
        PlayerService s = PlayerService.inst;
        int playing = s != null && s.isPlaying() ? 1 : 0;
        if (playing != shown) { shown = playing; play.setImageResource(playing == 1 ? R.drawable.ic_pause : R.drawable.ic_play); play.setContentDescription(Tr.t(playing == 1 ? "Pause" : "Play")); }
    }

    final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            PlayerService s = PlayerService.inst;
            boolean playing = s != null && s.isPlaying();
            boolean awake = screenOn();
            if (playing && awake) { rot = (rot + 6) % 360; bubble.setRotation(rot); }
            h.postDelayed(this, playing && awake ? 60 : 500);   // v23.5: no spinning with the screen off or while paused
        }
    };

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (wm != null && root != null) { try { wm.removeView(root); } catch (Exception ignored) { AppLog.w("FloatService/onDestroy", ignored); } }
        super.onDestroy();
    }
}
