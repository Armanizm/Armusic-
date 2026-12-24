package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.arman.musicplayer.LookPrefs.MP;
import static com.arman.musicplayer.LookPrefs.WC;
import static com.arman.musicplayer.LookPrefs.calm;
import static com.arman.musicplayer.LookPrefs.pref;
import static com.arman.musicplayer.LookPrefs.clamp;

/** Drag-up player sheet. (Moved from V15 in v17.9, code unchanged.) */
final class PlayerSheet {
    private PlayerSheet() {}

    // =====================================================================
    // 3. Drag-up player sheet
    // =====================================================================

    static boolean sheetOn(MainActivity a) { return pref(a, "npDrag", true); }

    static final class Sheet {
        final MainActivity a;
        final int slop;
        float downX, downY, baseTy, radius;
        boolean active;
        android.view.VelocityTracker vt;

        Sheet(MainActivity a) {
            this.a = a;
            slop = android.view.ViewConfiguration.get(a).getScaledTouchSlop();
            final View np = a.nowPlaying;
            np.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
            });
            // one listener for every slide of Now Playing (tap open, drag, close): corners and cover follow it
            np.animate().setUpdateListener(an -> morph());
        }

        void down(MotionEvent e) {
            downX = e.getRawX(); downY = e.getRawY(); active = false;
            if (vt != null) vt.recycle();
            vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
        }

        boolean move(MotionEvent e, View row) {
            if (vt != null) vt.addMovement(e);
            if (!active) {
                float dy = e.getRawY() - downY, dx = e.getRawX() - downX;
                if (dy < -slop && -dy > Math.abs(dx) * 1.2f && PlayerService.current() != null
                        && a.nowPlaying.getVisibility() != View.VISIBLE) begin(e, row);
                else return false;
            }
            float h = Math.max(1, a.rootFrame.getHeight());
            float ty = Math.max(0, Math.min(h, baseTy + (e.getRawY() - downY)));
            a.nowPlaying.setTranslationY(ty);
            morph();
            return true;
        }

        void begin(MotionEvent e, View row) {
            active = true;
            row.setPressed(false);
            row.cancelLongPress();
            row.animate().cancel();
            row.setTranslationX(0);
            if (row.getParent() != null) row.getParent().requestDisallowInterceptTouchEvent(true);
            int[] m = new int[2], r = new int[2];
            a.mini.getLocationInWindow(m);
            a.rootFrame.getLocationInWindow(r);
            baseTy = Math.max(0, m[1] - r[1]);
            downY = e.getRawY();
            a.nowPlaying.animate().cancel();
            a.nowPlaying.setTranslationY(baseTy);
            a.nowPlaying.setVisibility(View.VISIBLE);
            try { a.onPlayerChanged(); } catch (Throwable t) { AppLog.w("sheet begin", t); }
            morph();
        }

        boolean up(MotionEvent e) {
            if (!active) { if (vt != null) { vt.recycle(); vt = null; } return false; }
            active = false;
            float vy = 0;
            if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vy = vt.getYVelocity(); vt.recycle(); vt = null; }
            float h = Math.max(1, a.rootFrame.getHeight());
            float ty = a.nowPlaying.getTranslationY();
            boolean open = e.getActionMasked() == MotionEvent.ACTION_UP && (vy < -900 || (ty < h * 0.62f && vy < 900));
            if (open) a.openNowPlaying(true, vy);
            else a.closeNowPlaying();
            return true;
        }

        /** 0 = closed (at the bottom), 1 = fully open. */
        void morph() {
            View np = a.nowPlaying;
            if (np == null) return;
            float h = Math.max(1, a.rootFrame.getHeight());
            float p = 1f - clamp(np.getTranslationY() / h);
            float rr = a.dp(28) * (1f - p);
            radius = rr;
            boolean clip = rr > 0.5f && np.getVisibility() == View.VISIBLE;
            if (np.getClipToOutline() != clip) np.setClipToOutline(clip);
            if (clip) np.invalidateOutline();
            float e = 1f - (1f - p) * (1f - p);
            float sc = 0.62f + 0.38f * e;
            if (p >= 0.999f) sc = 1f;
            a.npDragScale = sc;
            View sq = a.npSquare;
            if (sq != null) {
                sq.setPivotX(sq.getWidth() / 2f);
                sq.setPivotY(sc >= 1f ? sq.getHeight() / 2f : 0f);
                sq.setScaleX(sc); sq.setScaleY(sc);
            }
            if (a.mini != null) a.mini.setAlpha(np.getVisibility() == View.VISIBLE ? clamp(1f - p * 1.6f) : 1f);
        }

        static long settleMs(float distPx, float vy, float density) {
            float v = Math.max(1600f * density / 2.6f, Math.abs(vy));
            long ms = (long) (distPx / v * 1000f * 1.7f);
            return Math.max(140, Math.min(320, ms));
        }
    }
}
