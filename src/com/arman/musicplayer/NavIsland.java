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

/** Floating nav island (dock with the mini player). (Moved from V15 in v17.9, code unchanged.) */
final class NavIsland {
    private NavIsland() {}

    // =====================================================================
    // 2. Floating nav island
    // =====================================================================

    static boolean islandOn(MainActivity a) { return pref(a, "navIsland", true); }

    static final class Dock {
        final MainActivity a;
        final LinearLayout col;
        final FrameLayout slot;
        final View island, mini, spacer;
        boolean hidden, top, dragging, cancelSent, inContent;
        boolean side;   // v16.8: short landscape screen -> mini player and island share one row
        int navX;
        float anchor, lastRawX, lastRawY, dragX0, dragY0;
        final int threshold;

        Dock(MainActivity a, FrameLayout root, LinearLayout main, View mini, View nav) {
            this.a = a; this.mini = mini; this.island = nav;
            threshold = a.dp(28);
            nav.setBackground(GlassStyle.glass(a, MainActivity.CARD, Ui.PILL));
            GlassStyle.lift(a, nav, 12);
            if (a.navBar != null) a.navBar.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(4));
            Drawable md = mini.getBackground();
            if (md instanceof GlassStyle.Glass) GlassStyle.lift(a, mini, 8);
            slot = new FrameLayout(a);
            slot.setClipChildren(false);
            slot.setClipToPadding(false);
            slot.setPadding(0, a.dp(4), 0, a.dp(4));
            slot.addView(nav, new FrameLayout.LayoutParams(a.dp(280), WC, Gravity.CENTER_HORIZONTAL));
            col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setClipChildren(false);
            col.setClipToPadding(false);
            top = a.prefs.getBoolean("navTop", false);
            navX = a.prefs.getInt("navX", 0);
            gravity();
            order();
            int at = root.indexOfChild(main);
            root.addView(col, at >= 0 ? at + 1 : root.getChildCount(), new FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM));
            spacer = new View(a);
            main.addView(spacer, new LinearLayout.LayoutParams(MP, 0));
            col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) a.ui.post(this::syncSpacer); });
            View.OnLongClickListener lc = v -> startDrag();
            if (a.navLibrary != null) a.navLibrary.setOnLongClickListener(lc);
            if (a.navOnline != null) a.navOnline.setOnLongClickListener(lc);
            if (a.navQueue != null) a.navQueue.setOnLongClickListener(lc);
        }

        void gravity() {
            FrameLayout.LayoutParams il = (FrameLayout.LayoutParams) island.getLayoutParams();
            il.gravity = navX < 0 ? Gravity.START : navX > 0 ? Gravity.END : Gravity.CENTER_HORIZONTAL;
            il.setMargins(a.dp(14), 0, a.dp(14), 0);
            island.setLayoutParams(il);
        }

        /** v16.8: on a short landscape screen the mini player and the island sit side by side (island on the side
         *  it was dragged to, right by default), which saves a whole bar's height. Portrait is unchanged. */
        void setSide(boolean s) {
            if (side == s || dragging) return;
            if (hidden) { hidden = false; slot.animate().cancel(); slot.setTranslationY(0); slot.setAlpha(1f);
                    slot.setVisibility(View.VISIBLE); mini.setTranslationY(0); }
            side = s;
            order();
            a.ui.post(this::syncSpacer);
        }

        void order() {
            col.removeAllViews();
            if (side) {
                col.setOrientation(LinearLayout.HORIZONTAL);
                col.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, WC, 1);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(WC, WC);
                ml.setMargins(navX < 0 ? 0 : a.dp(12), a.dp(6), navX < 0 ? a.dp(12) : 0, a.dp(8));
                sl.setMargins(0, a.dp(2), 0, a.dp(6));
                if (navX < 0) { col.addView(slot, sl); col.addView(mini, ml); }
                else { col.addView(mini, ml); col.addView(slot, sl); }
                return;
            }
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.NO_GRAVITY);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(MP, WC);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(MP, WC);
            if (top) {
                ml.setMargins(a.dp(12), a.dp(4), a.dp(12), a.dp(10));
                sl.setMargins(0, a.dp(2), 0, 0);
                col.addView(slot, sl);
                col.addView(mini, ml);
            } else {
                ml.setMargins(a.dp(12), a.dp(6), a.dp(12), a.dp(2));
                sl.setMargins(0, 0, 0, a.dp(8));
                col.addView(mini, ml);
                col.addView(slot, sl);
            }
        }

        int shift() {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) slot.getLayoutParams();
            return slot.getHeight() + (p == null ? 0 : p.topMargin + p.bottomMargin);
        }

        void syncSpacer() {
            if (spacer == null) return;
            int h = Math.max(0, col.getHeight() - (hidden && !side ? shift() : 0));   // side by side: the mini player stays, so does the row
            ViewGroup.LayoutParams p = spacer.getLayoutParams();
            if (p.height != h) { p.height = h; spacer.setLayoutParams(p); }
        }

        void setHidden(boolean h) {
            if (hidden == h || dragging) return;
            hidden = h;
            boolean calm = calm(a);
            long d = calm ? 0 : (h ? 220 : 320);
            float s = shift();
            android.animation.TimeInterpolator in = h ? new android.view.animation.AccelerateInterpolator(1.4f)
                    : new android.view.animation.OvershootInterpolator(0.9f);
            if (!h) slot.setVisibility(View.VISIBLE);
            slot.animate().cancel();
            if (side) {   // v16.8: only the island slides away; the mini player keeps its place
                slot.animate().translationY(h ? s : 0).alpha(h ? 0f : 1f).setDuration(d).setInterpolator(in)
                        .withEndAction(() -> { if (hidden) slot.setVisibility(View.INVISIBLE); }).start();
            } else if (!top) {
                slot.animate().translationY(h ? s : 0).alpha(h ? 0f : 1f).setDuration(d).setInterpolator(in)
                        .withEndAction(() -> { if (hidden) slot.setVisibility(View.INVISIBLE); }).start();
                mini.animate().translationY(h ? s : 0).setDuration(d).setInterpolator(in).start();
            } else {
                slot.animate().translationY(h ? a.dp(24) : 0).alpha(h ? 0f : 1f).setDuration(d).setInterpolator(in)
                        .withEndAction(() -> { if (hidden) slot.setVisibility(View.INVISIBLE); }).start();
            }
            if (h) a.ui.postDelayed(this::syncSpacer, d); else syncSpacer();
        }

        boolean overlaysClosed() {
            return a.nowPlaying != null && a.nowPlaying.getVisibility() != View.VISIBLE
                    && (a.lyricsView == null || a.lyricsView.getVisibility() != View.VISIBLE)
                    && (a.eqOverlay == null || a.eqOverlay.getVisibility() != View.VISIBLE)
                    && (a.settingsView == null || a.settingsView.getVisibility() != View.VISIBLE);
        }

        static boolean inside(View v, MotionEvent e) {
            if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() == 0) return false;
            int[] l = new int[2];
            v.getLocationOnScreen(l);
            float x = e.getRawX(), y = e.getRawY();
            return x >= l[0] && x < l[0] + v.getWidth() && y >= l[1] && y < l[1] + v.getHeight();
        }

        /** Sees every touch before the app does. Returns true only while the island is being dragged. */
        boolean touch(MotionEvent e) {
            int act = e.getActionMasked();
            lastRawX = e.getRawX(); lastRawY = e.getRawY();
            if (dragging) { drag(e); return true; }
            switch (act) {
                case MotionEvent.ACTION_DOWN:
                    anchor = e.getRawY();
                    inContent = a.prefs.getBoolean("navAutoHide", true) && overlaysClosed() && inside(a.content, e) && !inside(col, e);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!inContent || e.getPointerCount() > 1) break;
                    float y = e.getRawY();
                    if (!hidden) {
                        anchor = Math.max(anchor, y);
                        if (anchor - y > threshold) { setHidden(true); anchor = y; }
                    } else {
                        anchor = Math.min(anchor, y);
                        if (y - anchor > threshold) { setHidden(false); anchor = y; }
                    }
                    break;
            }
            return false;
        }

        boolean startDrag() {
            if (hidden || dragging) return false;
            dragging = true; cancelSent = false;
            dragX0 = lastRawX; dragY0 = lastRawY;
            island.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            island.animate().cancel();
            island.animate().scaleX(1.06f).scaleY(1.06f).setDuration(160).start();
            return true;
        }

        void drag(MotionEvent e) {
            if (!cancelSent) {
                cancelSent = true;
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                try { a.getWindow().superDispatchTouchEvent(c); } catch (Throwable t) { AppLog.w("dock cancel", t); }
                c.recycle();
            }
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE) {
                float ty = e.getRawY() - dragY0;
                float lim = mini.getHeight() + a.dp(40);
                island.setTranslationX(e.getRawX() - dragX0);
                island.setTranslationY(Math.max(-lim, Math.min(lim, ty)));
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                drop();
            }
        }

        void drop() {
            dragging = false;
            int[] loc = new int[2];
            island.getLocationOnScreen(loc);
            final int ox = loc[0], oy = loc[1];
            float cx = loc[0] + island.getWidth() / 2f;
            int w = a.rootFrame.getWidth();
            int nx = cx < w / 3f ? -1 : cx > w * 2f / 3f ? 1 : 0;
            float ty = island.getTranslationY();
            int mh = Math.max(a.dp(40), mini.getHeight());
            boolean nt = top;
            if (side) { /* v16.8: one row, nothing above or below; only left/right counts */ }
            else if (!top && ty < -mh * 0.5f) nt = true;
            else if (top && ty > mh * 0.5f) nt = false;
            boolean moved = nt != top || nx != navX;
            navX = nx; top = nt;
            a.prefs.edit().putInt("navX", navX).putBoolean("navTop", top).apply();
            island.animate().cancel();
            island.setTranslationX(0); island.setTranslationY(0);
            island.animate().scaleX(1f).scaleY(1f).setDuration(200).start();
            if (moved) { gravity(); order(); mini.setTranslationY(0); }
            settle(ox, oy);
        }

        /** Glide from where the finger left the island to its new slot. */
        void settle(final int ox, final int oy) {
            island.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    island.getViewTreeObserver().removeOnPreDrawListener(this);
                    int[] n = new int[2];
                    island.getLocationOnScreen(n);
                    island.setTranslationX(ox - n[0]);
                    island.setTranslationY(oy - n[1]);
                    island.animate().translationX(0).translationY(0).setDuration(calm(a) ? 0 : 380)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
                    return true;
                }
            });
            island.invalidate();
        }

        void reset() {
            if (navX == 0 && !top) return;
            int[] loc = new int[2];
            island.getLocationOnScreen(loc);
            navX = 0; top = false;
            a.prefs.edit().putInt("navX", 0).putBoolean("navTop", false).apply();
            gravity(); order();
            settle(loc[0], loc[1]);
        }
    }
}
