package com.arman.musicplayer;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.AbsListView;
import android.widget.AbsSeekBar;
import android.widget.AdapterView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * v16.9 touch feel: theme-coloured ripples on everything tappable, a small press-in on cards / tiles / large buttons,
 * the play/pause icon morph, the heart pop and the light haptic tick. Numbers live in {@link Feel}.
 *
 * Ripples are added by a light pass over each window's view tree after layout ({@link #watch}), so every row, card,
 * chip and icon button gets one without touching each builder. A view that already has its own ripple / foreground,
 * text fields, switches, seek bars, the app's custom-drawn views and full-screen tap-to-close layers are left alone.
 * Ripples only follow the pressed state, so clicks, long-press menus, drags and swipes behave exactly as before.
 */
final class Touch {
    private Touch() { }

    // ------------------------------------------------------------------ settings

    static int level(Context c) {
        int pref = Feel.DEFAULT_LEVEL;
        float scale = 1f;
        try { pref = c.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt(Feel.PREF_ANIM, Feel.DEFAULT_LEVEL); } catch (Throwable ignored) { L.d("Touch/level", ignored); }
        try { scale = android.provider.Settings.Global.getFloat(c.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f); }
        catch (Throwable ignored) { L.d("Touch/level#2", ignored); }
        return Feel.effective(pref, scale);
    }

    static boolean hapticsOn(Context c) {
        try { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean(Feel.PREF_HAPTIC, true); } catch (Throwable t) { return true; }
    }

    /** A light tick (play/pause, next/previous, like). Android skips it when the phone's touch vibration is off. */
    static void tick(View v) {
        if (v == null) return;
        try { if (hapticsOn(v.getContext())) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
        catch (Throwable t) { AppLog.w("haptic", t); }
    }

    // ------------------------------------------------------------------ press-in

    /** Views whose press-in we set, with their scale, so a change of the Animations setting can redo them. */
    static final Map<View, Float> PRESSED = new WeakHashMap<>();
    /** Views that must never get our press-in (their scale is driven elsewhere). */
    static final Map<View, Boolean> NO_PRESS = new WeakHashMap<>();

    /** The press-in animator for the current level; null when animations are off. */
    static StateListAnimator pressAnim(Context c, float to) {
        int lvl = level(c);
        if (!Feel.pressIn(lvl)) return null;
        StateListAnimator sla = new StateListAnimator();
        ObjectAnimator down = ObjectAnimator.ofPropertyValuesHolder((Object) null,
                PropertyValuesHolder.ofFloat(View.SCALE_X, to), PropertyValuesHolder.ofFloat(View.SCALE_Y, to));
        down.setDuration(Feel.pressDownMs(lvl));
        if (lvl != Feel.LIVELY) down.setInterpolator(new DecelerateInterpolator());
        ObjectAnimator up = ObjectAnimator.ofPropertyValuesHolder((Object) null,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f));
        up.setDuration(Feel.pressUpMs(lvl));
        float os = Feel.pressOvershoot(lvl);
        up.setInterpolator(os > 0 ? new OvershootInterpolator(os) : new DecelerateInterpolator());
        sla.addState(new int[]{android.R.attr.state_pressed}, down);
        sla.addState(new int[0], up);
        return sla;
    }

    /** Sets (and remembers) the press-in on a view. */
    static void press(View v, float to) {
        if (v == null) return;
        PRESSED.put(v, to);
        v.setStateListAnimator(pressAnim(v.getContext(), to));
    }

    /** After the Animations setting changed: rebuild every press-in we set for the new level. */
    static void relevel(Context c) {
        for (Map.Entry<View, Float> e : new java.util.ArrayList<>(PRESSED.entrySet())) {
            View v = e.getKey();
            if (v == null) continue;
            v.setStateListAnimator(pressAnim(c, e.getValue()));
            if (level(c) == Feel.OFF) { v.setScaleX(1f); v.setScaleY(1f); }
        }
    }

    // ------------------------------------------------------------------ ripples

    /** Our ripple, so the pass can tell it from the system's and keep its colour current. */
    static final class Fx extends RippleDrawable {
        int color;
        Fx(int color, Drawable mask) { super(ColorStateList.valueOf(color), null, mask); this.color = color; }
        void recolor(int c) { if (c != color) { color = c; setColor(ColorStateList.valueOf(c)); } }
    }

    /** A bounded theme ripple shaped like {@code shapeOf} (or with corner radius r px when there is no shape). */
    static Fx bounded(int color, Drawable shapeOf, float r) {
        GradientDrawable m = new GradientDrawable();
        m.setColor(0xFFFFFFFF);
        if (!copyShape(shapeOf, m)) m.setCornerRadius(r);
        return new Fx(color, m);
    }

    /** Theme ripple colour on a given surface; on accent-filled buttons the on-accent colour. */
    static int colorFor(Drawable bg) {
        if (isAccentFill(bg)) return Feel.rippleColor(MainActivity.ON_ACC, MainActivity.ACCENT, MainActivity.ON_ACC);
        int surface = solidOf(bg);
        if (surface == 0 || (surface >>> 24) < 0xC0) surface = MainActivity.CARD;
        return cachedRipple(MainActivity.ACCENT, surface, MainActivity.TXT);
    }

    private static final java.util.HashMap<Long, Integer> RC = new java.util.HashMap<>();
    private static int cachedRipple(int accent, int surface, int text) {
        long k = ((long) accent << 32) ^ (surface & 0xFFFFFFFFL) ^ ((long) text * 31L);
        Integer v = RC.get(k);
        if (v == null) { v = Feel.rippleColor(accent, surface, text); if (RC.size() > 64) RC.clear(); RC.put(k, v); }
        return v;
    }

    private static GradientDrawable gradOf(Drawable d) {
        for (int depth = 0; d != null && depth < 4; depth++) {
            if (d instanceof GradientDrawable) return (GradientDrawable) d;
            if (d instanceof LayerDrawable) d = ((LayerDrawable) d).getNumberOfLayers() > 0 ? ((LayerDrawable) d).getDrawable(0) : null;
            else if (d instanceof InsetDrawable) d = ((InsetDrawable) d).getDrawable();
            else return null;
        }
        return null;
    }

    private static boolean copyShape(Drawable from, GradientDrawable to) {
        GradientDrawable g = gradOf(from);
        if (g == null) return false;
        try {
            if (g.getShape() == GradientDrawable.OVAL) { to.setShape(GradientDrawable.OVAL); return true; }
            float[] radii = g.getCornerRadii();
            if (radii != null) { to.setCornerRadii(radii); return true; }
            to.setCornerRadius(g.getCornerRadius());
            return true;
        } catch (Throwable t) { return false; }
    }

    private static int solidOf(Drawable d) {
        GradientDrawable g = gradOf(d);
        if (g == null) return 0;
        try {
            int[] cs = g.getColors();
            if (cs != null && cs.length > 0) return cs[0];
            ColorStateList c = g.getColor();
            return c == null ? 0 : c.getDefaultColor();
        } catch (Throwable t) { return 0; }
    }

    private static boolean isAccentFill(Drawable d) {
        GradientDrawable g = gradOf(d);
        if (g == null) return false;
        try {
            int[] cs = g.getColors();
            if (cs != null) for (int c : cs) if ((c | 0xFF000000) == (MainActivity.ACCENT | 0xFF000000) || (c | 0xFF000000) == (MainActivity.ACCENT2 | 0xFF000000)) return true;
            ColorStateList c = g.getColor();
            if (c != null) { int x = c.getDefaultColor() | 0xFF000000; return x == (MainActivity.ACCENT | 0xFF000000) || x == (MainActivity.DANGER | 0xFF000000); }
        } catch (Throwable ignored) { L.d("Touch/isAccentFill", ignored); }
        return false;
    }

    /** Watch a window's view tree: after each layout (at most every 120 ms) new tappable views get their feedback. */
    static void watch(final View root) {
        if (root == null) return;
        final boolean[] pending = {false};
        final Runnable pass = new Runnable() {
            @Override public void run() {
                pending[0] = false;
                try { dress(root); } catch (Throwable t) { AppLog.w("touch fx", t); }
            }
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                if (pending[0]) return;
                pending[0] = true;
                root.postDelayed(pass, 120);
            }
        });
        root.post(pass);
    }

    static void dress(View root) {
        DisplayMetrics dm = root.getResources().getDisplayMetrics();
        walk(root, false, dm, Feel.pressIn(level(root.getContext())));
    }

    private static void walk(View v, boolean listChild, DisplayMetrics dm, boolean pressOk) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) Fonts.adopt((TextView) v);   // v17.3: any TextView made outside ma.text() gets the app font
        boolean tappable = listChild || v.hasOnClickListeners() || (v.isLongClickable() && !(v instanceof TextView));
        if (tappable && v.getWidth() > 0 && v.getHeight() > 0) {
            try { decorate(v, listChild, dm, pressOk); } catch (Throwable t) { AppLog.w("touch fx view", t); }
            // v17.6: small icons / chips get an invisible 48 dp touch area (rows of a list are already tall enough)
            if (!listChild && !skipped(v)) {
                try { TouchTarget.ensure(v, dm.density); } catch (Throwable t) { AppLog.w("touch target", t); }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            boolean rows = v instanceof AbsListView && (((AbsListView) v).getOnItemClickListener() != null || ((AbsListView) v).getOnItemLongClickListener() != null);
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), rows, dm, pressOk);
        }
    }

    private static boolean skipped(View v) {
        if (v instanceof EditText || v instanceof CompoundButton || v instanceof AbsSeekBar || v instanceof AdapterView
                || v instanceof ScrollView || v instanceof HorizontalScrollView) return true;
        Class<?> cl = v.getClass();
        // the app's own drawn views (visualizer, wave seek bar, glass deck, ring, ...) keep their own look
        return cl.getName().startsWith("com.arman.") && !cl.isAnonymousClass();
    }

    private static void decorate(View v, boolean listChild, DisplayMetrics dm, boolean pressOk) {
        if (skipped(v)) return;
        int w = v.getWidth(), h = v.getHeight();
        // full-screen tap-to-close layers and big artwork get no ripple
        if (h >= dm.heightPixels * 0.6f || (w >= dm.widthPixels * 0.85f && h >= dm.heightPixels * 0.4f)) return;
        Drawable fg = v.getForeground(), bg = v.getBackground();
        float d = dm.density;
        if (fg instanceof Fx) { ((Fx) fg).recolor(colorFor(bg)); }
        else if (bg instanceof Fx) { ((Fx) bg).recolor(colorFor(null)); }
        else if (fg == null && !(bg instanceof RippleDrawable)) {
            boolean icon = v instanceof ImageView && bg == null && w <= 72 * d && h <= 72 * d && Math.abs(w - h) <= 10 * d;
            if (icon && !projectsUnderCustomDraw(v)) {   // round icon button: borderless ripple
                Fx r = new Fx(colorFor(null), null);
                r.setRadius((int) (Math.max(w, h) / 2f + 2 * d));
                v.setBackground(r);
            } else {
                float rad = v instanceof ImageView ? Math.min(w, h) / 2f : v instanceof TextView ? 10 * d : 14 * d;
                Fx r = bounded(colorFor(bg), bg, rad);
                if (bg == null && isTile(v)) {   // album / artist tile: the ripple covers the tile, not its gap
                    r.setLayerInset(0, v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom());
                }
                v.setForeground(r);
            }
        }
        // press-in: cards, album tiles and large buttons only (rows and chips just ripple)
        if (pressOk && !listChild && !PRESSED.containsKey(v) && !NO_PRESS.containsKey(v) && v.getStateListAnimator() == null
                && v.getScaleX() == 1f && v.getScaleY() == 1f && w >= 96 * d && h >= 72 * d && (bg != null || isTile(v))) {
            press(v, 0.97f);
        }
    }

    /**
     * A borderless ripple is drawn on the nearest ancestor that has a background. If one of the app's own drawn views
     * (the glass control panel, ...) sits in between, its drawing would cover the ripple, so such icons get a round
     * ripple of their own instead (same look, kept inside the button).
     */
    private static boolean projectsUnderCustomDraw(View v) {
        Object p = v.getParent();
        for (int i = 0; p instanceof View && i < 12; i++, p = ((View) p).getParent()) {
            View pv = (View) p;
            if (pv.getBackground() != null) return false;
            Class<?> cl = pv.getClass();
            if (cl.getName().startsWith("com.arman.") && !cl.isAnonymousClass()) return true;
        }
        return false;
    }

    /** A vertical tile whose first child is clipped artwork (album / artist / playlist cards). */
    private static boolean isTile(View v) {
        if (!(v instanceof LinearLayout) || ((LinearLayout) v).getOrientation() != LinearLayout.VERTICAL) return false;
        LinearLayout l = (LinearLayout) v;
        return l.getChildCount() >= 2 && l.getChildAt(0) instanceof ImageView && l.getChildAt(0).getClipToOutline();
    }

    // ------------------------------------------------------------------ play / pause morph

    private static final Map<ImageView, Integer> SHOWN = new WeakHashMap<>();
    private static final Map<ImageView, ValueAnimator> RUNNING = new WeakHashMap<>();

    /** Shows the play or pause icon; a change on screen cross-fades and turns between them. */
    static void setPlayIcon(final ImageView v, final int res) {
        if (v == null) return;
        Integer cur = SHOWN.get(v);
        if (cur != null && cur == res) return;
        SHOWN.put(v, res);
        ValueAnimator old = RUNNING.remove(v);
        if (old != null) old.cancel();
        int lvl = level(v.getContext());
        Drawable from = v.getDrawable();
        if (from instanceof Morph) from = ((Morph) from).to;
        if (cur == null || lvl == Feel.OFF || from == null || !v.isAttachedToWindow() || !v.isShown()) { v.setImageResource(res); return; }
        Drawable to;
        try { to = v.getContext().getDrawable(res).mutate(); } catch (Throwable t) { v.setImageResource(res); return; }
        final Morph m = new Morph(from, to, lvl);
        v.setImageDrawable(m);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Feel.morphMs(lvl));
        a.setInterpolator(new DecelerateInterpolator(1.4f));
        a.addUpdateListener(an -> { m.t = (float) an.getAnimatedValue(); m.invalidateSelf(); });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (RUNNING.get(v) == x) RUNNING.remove(v);
                if (!cancelled && v.getDrawable() == m) v.setImageResource(res);
            }
        });
        RUNNING.put(v, a);
        a.start();
    }

    /** Two icons, the old one turning away and fading while the new one turns in. */
    static final class Morph extends Drawable {
        final Drawable from, to;
        final int level;
        float t;
        Morph(Drawable from, Drawable to, int level) {
            this.from = from; this.to = to; this.level = level;
        }
        @Override public void draw(Canvas c) {
            float[] f = Feel.morphFrame(t, level);
            Rect b = getBounds();
            draw(c, from, b, f[0], f[1], f[2]);
            draw(c, to, b, f[3], f[4], f[5]);
        }
        private void draw(Canvas c, Drawable d, Rect b, float alpha, float scale, float angle) {
            if (alpha <= 0.01f) return;
            int s = c.save();
            c.rotate(angle, b.exactCenterX(), b.exactCenterY());
            c.scale(scale, scale, b.exactCenterX(), b.exactCenterY());
            d.setAlpha((int) (255 * alpha));
            d.setBounds(b);
            d.draw(c);
            d.setAlpha(255);
            c.restoreToCount(s);
        }
        @Override protected void onBoundsChange(Rect b) { from.setBounds(b); to.setBounds(b); }
        @Override public int getIntrinsicWidth() { return to.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return to.getIntrinsicHeight(); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { from.setColorFilter(cf); to.setColorFilter(cf); }
        @Override public void setTintList(ColorStateList tint) { from.setTintList(tint); to.setTintList(tint); }
        @Override public void setTintMode(PorterDuff.Mode mode) { from.setTintMode(mode); to.setTintMode(mode); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public Drawable mutate() { return this; }
    }

    // ------------------------------------------------------------------ heart

    /** The heart after a tap: Lively keeps the old bounce; Subtle pops only when liked; Off stays still. */
    static void likePop(View v, boolean nowLiked) {
        if (v == null) return;
        int lvl = level(v.getContext());
        if (lvl == Feel.OFF) return;
        v.animate().cancel();
        if (lvl == Feel.LIVELY) {
            v.setScaleX(0.6f); v.setScaleY(0.6f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(Feel.popMs(lvl)).setInterpolator(new OvershootInterpolator(4f)).start();
            return;
        }
        if (!nowLiked) { v.setScaleX(1f); v.setScaleY(1f); return; }
        final View fv = v;
        float peak = Feel.popPeak(lvl);
        long half = Feel.popMs(lvl) * 2 / 5;
        v.animate().scaleX(peak).scaleY(peak).setDuration(half).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> fv.animate().scaleX(1f).scaleY(1f).setDuration(Feel.popMs(Feel.SUBTLE) - half)
                        .setInterpolator(new DecelerateInterpolator()).start()).start();
    }
}
