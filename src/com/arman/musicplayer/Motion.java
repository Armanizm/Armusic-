package com.arman.musicplayer;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * v17.0 one shared page / overlay transition (slide + fade), timed by {@link Feel} at the user's animation level.
 * Forward pages come in from the "end" side (right in English, left in Persian) and back goes out toward it.
 * One transition per view: a new one first finishes the running one (its end action runs), so nothing is left
 * half visible. A view on its way out counts as hidden ({@link #shown}) and taps are ignored until it is gone
 * ({@link #blockTouch}), so back / close can't fire twice. {@link #settleAll} jumps everything to its end state
 * (rotation).
 */
final class Motion {
    private Motion() { }

    private static final WeakHashMap<View, ValueAnimator> RUN = new WeakHashMap<>();
    /** Views on their way out. Value: uptime until which a back / close exit blocks new taps (safety net), 0 = no block. */
    private static final WeakHashMap<View, Long> LEAVING = new WeakHashMap<>();

    static boolean rtl(View v) {
        return Feel.rtl(v != null && v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL, Tr.on);
    }

    private static int distance(View v) {
        View p = v.getParent() instanceof View ? (View) v.getParent() : null;
        int w = v.getWidth() > 0 ? v.getWidth() : p != null ? p.getWidth() : 0;
        if (w <= 0) w = v.getResources().getDisplayMetrics().widthPixels;
        return Feel.slideDistance(w, v.getResources().getDisplayMetrics().density);
    }

    private static void plain(View v) { v.setTranslationX(0f); v.setAlpha(1f); if (v.getRotationY() != 0f) v.setRotationY(0f); if (v.getScaleX() != 1f && TURNED.remove(v) != null) { v.setScaleX(1f); v.setScaleY(1f); } }

    /** v24.7: views Motion turned in 3D (only those get their scale reset). */
    private static final WeakHashMap<View, Boolean> TURNED = new WeakHashMap<>();

    private static void turn(View v, float p, boolean fromEnd, int lvl) {
        float[] f = Depth.pageTurn(p, lvl);
        if (f[0] == 0f) return;
        TURNED.put(v, true);
        v.setCameraDistance(10000 * v.getResources().getDisplayMetrics().density);
        boolean r = rtl(v);
        v.setRotationY((fromEnd ^ r) ? -f[0] : f[0]);
        v.setScaleX(f[1]); v.setScaleY(f[1]);
    }

    /** Visible and not on its way out. */
    static boolean shown(View v) { return v != null && v.getVisibility() == View.VISIBLE && !LEAVING.containsKey(v); }

    static boolean running(View v) { return v != null && RUN.containsKey(v); }

    /** Finish v's running transition now (end state, end action run). */
    static void settle(View v) {
        ValueAnimator a = v == null ? null : RUN.get(v);
        if (a != null) a.end();
    }

    /** Finish every running transition (e.g. on rotation, before the re-layout). */
    static void settleAll() {
        for (ValueAnimator a : new ArrayList<>(RUN.values())) { try { a.end(); } catch (Throwable t) { AppLog.w("motion settle", t); } }
        RUN.clear(); LEAVING.clear();
    }

    /** A tap starting now should be ignored: something is still sliding out. */
    static boolean blockTouch() {
        if (LEAVING.isEmpty()) return false;
        long now = SystemClock.uptimeMillis();
        for (Long until : LEAVING.values()) if (until != null && now < until) return true;
        return false;
    }

    /** Hide at once (no transition), finishing any running one first. */
    static void hideNow(View v) {
        if (v == null) return;
        settle(v);
        v.setVisibility(View.GONE);
        plain(v);
    }

    /**
     * Show v (already in the hierarchy) sliding in from the end side (fromEnd, forward) or the start side (a page
     * coming back from underneath, frac = {@link Feel#UNDER}). cross: another page shares the space.
     */
    static void enter(final View v, boolean fromEnd, float frac, final boolean cross) {
        if (v == null) return;
        if (shown(v)) { if (!running(v)) plain(v); return; }   // already there (or already coming in)
        settle(v);
        v.setVisibility(View.VISIBLE);
        int lvl = Touch.level(v.getContext());
        long ms = Feel.pageEnterMs(lvl);
        if (ms <= 0 || !v.isAttachedToWindow() || !v.isShown()) { plain(v); return; }
        final float x0 = Feel.sideX(distance(v), rtl(v), fromEnd, frac);
        float os = Feel.pageOvershoot(lvl, true);
        final android.animation.TimeInterpolator move = os > 0 ? new OvershootInterpolator(os) : new DecelerateInterpolator(1.5f);
        v.setTranslationX(x0); v.setAlpha(Feel.alphaIn(0f, cross));
        run(v, ms, a -> {
            float t = a.getAnimatedFraction();
            v.setTranslationX(x0 * (1f - move.getInterpolation(t)));
            v.setAlpha(Feel.alphaIn(t, cross));
            turn(v, 1f - Math.min(1f, move.getInterpolation(t)), fromEnd, lvl);
        }, () -> plain(v), false);
    }

    /**
     * Slide v out toward the end side (toEnd: back / close) or the start side (pushed under a new page), then run
     * after (which hides or removes it). After the end action v is reset to no offset and full alpha.
     */
    static void exit(final View v, boolean toEnd, float frac, final boolean cross, final Runnable after) {
        if (v == null || LEAVING.containsKey(v)) return;   // already on its way out: never twice
        settle(v);
        int lvl = Touch.level(v.getContext());
        long ms = Feel.pageExitMs(lvl);
        final Runnable done = () -> {
            try { if (after != null) after.run(); } catch (Throwable t) { AppLog.w("motion after", t); }
            plain(v);
        };
        if (ms <= 0 || !v.isAttachedToWindow() || !v.isShown()) { done.run(); return; }
        final float x1 = Feel.sideX(distance(v), rtl(v), toEnd, frac);
        final android.animation.TimeInterpolator move = new android.view.animation.AccelerateInterpolator(1.5f);
        LEAVING.put(v, toEnd ? SystemClock.uptimeMillis() + ms + 400 : 0L);   // only back / close blocks taps
        run(v, ms, a -> {
            float t = a.getAnimatedFraction();
            v.setTranslationX(x1 * move.getInterpolation(t));
            v.setAlpha(Feel.alphaOut(t, cross));
            turn(v, Math.min(1f, move.getInterpolation(t)), toEnd, lvl);
        }, done, true);
    }

    private static void run(final View v, long ms, ValueAnimator.AnimatorUpdateListener step, final Runnable end, final boolean leaving) {
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(step);
        a.addListener(new AnimatorListenerAdapter() {
            boolean fired;
            @Override public void onAnimationEnd(Animator an) {
                if (fired) return;
                fired = true;
                if (RUN.get(v) == a) RUN.remove(v);
                if (leaving) LEAVING.remove(v);
                end.run();
            }
        });
        RUN.put(v, a);
        a.start();
    }
}
