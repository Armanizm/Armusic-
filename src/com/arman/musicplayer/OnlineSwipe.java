package com.arman.musicplayer;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/**
 * v25.0: holds the Online panes and lets a sideways swipe move to the next or previous segment.
 * The pane leans with the finger, then the cube turn plays. Touches that start on something that
 * scrolls sideways (shelves, carousels, chips) are left alone.
 */
final class OnlineSwipe extends FrameLayout {
    interface Go { boolean go(float dx); }

    Go listener;
    private final int slop;
    private final float density;
    private float downX, downY, dx;
    private boolean tracking, dragging;
    private View edgeShelf;   // v27.0: the sideways scroller under the finger, when there is one
    private VelocityTracker vt;

    OnlineSwipe(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        density = c.getResources().getDisplayMetrics().density;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        try {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX(); downY = e.getY(); dx = 0; dragging = false;
                    edgeShelf = listener == null ? null : sideScroller(this, e.getX(), e.getY());
                    tracking = listener != null;
                    track(e, true);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!tracking) break;
                    track(e, false);
                    float mx = e.getX() - downX, my = e.getY() - downY;
                    if (Math.abs(my) > slop * 1.5f && Math.abs(my) > Math.abs(mx)) { tracking = false; break; }
                    if (edgeShelf != null) {
                        // v27.0: a shelf already at its end that way hands the swipe to the segments, the way
                        // nested pagers do; a shelf that can still scroll keeps the touch as before.
                        if (!edgeHandOff(mx, my, slop, edgeShelf.canScrollHorizontally(1), edgeShelf.canScrollHorizontally(-1), edgeShelf instanceof android.widget.SeekBar)) {
                            if (Math.abs(mx) > slop) tracking = false;
                            break;
                        }
                    }
                    if (edgeShelf != null || isSwipe(mx, my, slop)) { dragging = true; downX = e.getX() - Math.signum(mx) * slop; getParent().requestDisallowInterceptTouchEvent(true); return true; }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    tracking = false; recycle();
                    break;
            }
        } catch (Throwable t) { AppLog.w("swipe", t); tracking = false; }
        return false;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")   // a swipe, not a click
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return super.onTouchEvent(e);
        try {
            View pane = shown();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    track(e, false);
                    dx = e.getX() - downX;
                    if (pane != null) follow(pane, dx);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float vx = 0f;
                    if (vt != null) { vt.computeCurrentVelocity(1000); vx = vt.getXVelocity() / density; }
                    dragging = false; tracking = false; recycle();
                    boolean commit = e.getActionMasked() == MotionEvent.ACTION_UP && commits(dx, vx, getWidth() / density, density);
                    boolean moved = false;
                    if (commit && pane != null) {
                        pane.animate().cancel();
                        pane.setTranslationX(0f); pane.setRotationY(0f);
                        moved = listener.go(dx != 0 ? dx : -vx);
                    }
                    if (!moved && pane != null) settle(pane);
                    return true;
                }
            }
        } catch (Throwable t) { AppLog.w("swipe", t); dragging = false; }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }   // a11y click path kept

    private void follow(View pane, float dx) {
        int lvl = Depth.level(getContext());
        pane.setCameraDistance(10000 * density);
        pane.setPivotX(dx < 0 ? 0f : pane.getWidth());
        pane.setPivotY(pane.getHeight() / 2f);
        pane.setTranslationX(dx * 0.35f);
        pane.setRotationY(lvl == Feel.OFF ? 0f : followAngle(dx, getWidth(), lvl));
    }

    private void settle(View pane) {
        pane.animate().translationX(0f).rotationY(0f).setDuration(320)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .withEndAction(() -> pane.setPivotX(pane.getWidth() / 2f)).start();
    }

    private View shown() {
        for (int i = getChildCount() - 1; i >= 0; i--) if (getChildAt(i).getVisibility() == View.VISIBLE) return getChildAt(i);
        return null;
    }

    private void track(MotionEvent e, boolean fresh) {
        if (fresh || vt == null) { recycle(); vt = VelocityTracker.obtain(); }
        vt.addMovement(e);
    }

    private void recycle() { if (vt != null) { vt.recycle(); vt = null; } }

    /** Is there a view under (x, y) inside g that scrolls sideways? */
    static boolean sideScrollerAt(ViewGroup g, float x, float y) { return sideScroller(g, x, y) != null; }

    /** The innermost-first view under (x, y) inside g that scrolls sideways (or a SeekBar), else null. */
    static View sideScroller(ViewGroup g, float x, float y) {
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            float lx = x + g.getScrollX() - c.getLeft() - c.getTranslationX();
            float ly = y + g.getScrollY() - c.getTop() - c.getTranslationY();
            if (lx < 0 || ly < 0 || lx >= c.getWidth() || ly >= c.getHeight()) continue;
            if (c instanceof ViewGroup) { View in = sideScroller((ViewGroup) c, lx, ly); if (in != null) return in; }
            if (c.canScrollHorizontally(1) || c.canScrollHorizontally(-1)) return c;
            if (c instanceof android.widget.SeekBar) return c;
        }
        return null;
    }

    // ------------------------------------------------------------------ pure helpers (tested)

    /** A clear sideways move: past twice the slop and mostly horizontal. */
    static boolean isSwipe(float dx, float dy, float slop) {
        return Math.abs(dx) > slop * 2f && Math.abs(dx) > Math.abs(dy) * 2f;
    }

    /** v27.0, pure: may a drag that began on a sideways scroller turn the segment? Only when the scroller is
     *  already at its end in the finger's direction (finger left = content would move right), the move is clearly
     *  sideways and past the slop, and never on a slider. canFwd / canBack = canScrollHorizontally(1 / -1). */
    static boolean edgeHandOff(float dx, float dy, float slop, boolean canFwd, boolean canBack, boolean slider) {
        if (slider || Math.abs(dx) <= slop || Math.abs(dx) < Math.abs(dy) * 2f) return false;
        return dx < 0 ? !canFwd : !canBack;
    }

    /** Does a released drag move to the next segment? Distance past 22% of the width, or a quick flick. dp units. */
    static boolean commits(float dxPx, float vxDp, float widthDp, float density) {
        float dDp = dxPx / Math.max(0.5f, density);
        if (Math.abs(dDp) > widthDp * 0.22f) return true;
        return Math.abs(vxDp) > 650f && Math.signum(vxDp) == Math.signum(dDp) && Math.abs(dDp) > 16f;
    }

    /** Lean while dragging, in degrees, capped by level. */
    static float followAngle(float dx, float width, int level) {
        float max = level == Feel.LIVELY ? 22f : 12f;
        float a = -dx / Math.max(1f, width) * max * 1.6f;
        return Math.max(-max, Math.min(max, a));
    }

    /** The segment a swipe lands on, skipping hidden ones; -1 when there is none that way. */
    static int target(boolean[] visible, int cur, float dx, boolean rtl) {
        if (visible == null || dx == 0) return -1;
        boolean forward = (dx < 0) ^ rtl;
        int step = forward ? 1 : -1;
        for (int i = cur + step; i >= 0 && i < visible.length; i += step) if (visible[i]) return i;
        return -1;
    }
}
