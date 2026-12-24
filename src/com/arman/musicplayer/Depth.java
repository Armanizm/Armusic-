package com.arman.musicplayer;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.WeakHashMap;

/**
 * v24.5 "Depth": the 3D layer of the look. Cards lean toward your finger with a glossy light sweep, the cover on
 * Now Playing floats with the phone's tilt and flips like a card when you change song, page content rises in
 * one after another, and songs without a cover get a coloured monogram tile.
 * Everything follows Settings > Appearance > Animations (Off / Subtle / Lively) and stops in battery saver;
 * the tilt sensor runs only while Now Playing is on screen.
 */
final class Depth {
    private Depth() {}

    /** 0 = off, 1 = subtle, 2 = lively. v25.2: battery saver or a hot phone = off; low battery (not charging) caps at subtle. */
    static int level(Context c) {
        if (c == null) return Feel.OFF;
        return Math.min(capFor(Touch.level(c), phoneState(c)), JankGuard.cap());   // v25.3: stutter guard
    }

    // v25.2: the phone's state, read at most every 20 s (level() runs on every scroll frame)
    static final int OK = 0, LOW = 1, SAVE = 2;
    private static volatile int state = OK;
    private static volatile long stateAt = 0;

    static int phoneState(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - stateAt < 20_000 && stateAt != 0) return state;
        stateAt = now;
        int st = OK;
        try {
            Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
            boolean save = pm != null && pm.isPowerSaveMode();
            boolean hot = pm != null && android.os.Build.VERSION.SDK_INT >= 29
                    && pm.getCurrentThermalStatus() >= android.os.PowerManager.THERMAL_STATUS_SEVERE;
            int pct = -1; boolean charging = false;
            android.os.BatteryManager bm = (android.os.BatteryManager) app.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                pct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
                charging = bm.isCharging();
            }
            st = stateOf(save, hot, pct, charging);
        } catch (Throwable t) { st = OK; }
        state = st;
        return st;
    }

    static void showUpright(View v) {
        if (v == null) return;
        v.setRotationX(0f); v.setScaleX(1f); v.setScaleY(1f);
        v.setVisibility(View.VISIBLE);
    }

    /** v25.3: Now Playing pulled down by dy px of h: tilt in degrees (up to 14 lively, 7 subtle). Pure. */
    static float pullTilt(float dy, int h, int lvl) {
        if (lvl == Feel.OFF || h <= 0 || dy <= 0) return 0f;
        float f = Math.min(1f, dy / (h * 0.5f));
        return f * (lvl == Feel.LIVELY ? 14f : 7f);
    }

    /** v25.3: and its scale (down to 0.92 lively, 0.96 subtle). Pure. */
    static float pullScale(float dy, int h, int lvl) {
        if (lvl == Feel.OFF || h <= 0 || dy <= 0) return 1f;
        float f = Math.min(1f, dy / (h * 0.5f));
        return 1f - f * (lvl == Feel.LIVELY ? 0.08f : 0.04f);
    }

    /** OK / LOW / SAVE from what the phone reports. pct < 0 = unknown. Pure. */
    static int stateOf(boolean powerSave, boolean hot, int pct, boolean charging) {
        if (powerSave || hot) return SAVE;
        if (!charging && pct >= 0 && pct <= 20) return LOW;
        return OK;
    }

    /** The animation level allowed in that state. Pure. */
    static int capFor(int chosen, int st) {
        if (st == SAVE) return Feel.OFF;
        if (st == LOW) return Math.min(chosen, Feel.SUBTLE);
        return chosen;
    }

    // ------------------------------------------------------------------ pure helpers (tested)

    /** Lean angles for a touch at (x, y) in a w x h card: {rotationX, rotationY}; the touched side goes down. */
    static float[] lean(float x, float y, float w, float h, float maxDeg) {
        if (w <= 0 || h <= 0) return new float[]{0f, 0f};
        float nx = clamp((x / w) * 2f - 1f, -1f, 1f), ny = clamp((y / h) * 2f - 1f, -1f, 1f);
        return new float[]{ny * maxDeg, -nx * maxDeg};
    }

    static float maxLean(int level) { return level == Feel.OFF ? 0f : level == Feel.SUBTLE ? 6f : 10f; }

    /** Tilt of the phone (gravity x, y in m/s^2) to the cover's angles {rotationX, rotationY}. */
    static float[] tiltFromGravity(float gx, float gy, float maxDeg) {
        float rx = clamp((gy - 6.5f) / 4f, -1f, 1f) * maxDeg;   // phone held at a usual reading angle = level
        float ry = clamp(gx / 4f, -1f, 1f) * maxDeg;
        return new float[]{-rx, ry};
    }

    /** Low-pass step so the cover glides instead of shaking. */
    static float smoothStep(float prev, float target, float k) { return prev + (target - prev) * k; }

    /** Two gradient colours picked from a title, the same every time for the same title. */
    static int[] monoColors(String title) {
        int h = title == null ? 0 : title.hashCode();
        float hue = ((h >>> 1) % 360);
        float hue2 = (hue + 40f + ((h >>> 9) % 50)) % 360f;
        return new int[]{Color.HSVToColor(new float[]{hue, 0.62f, 0.78f}), Color.HSVToColor(new float[]{hue2, 0.70f, 0.48f})};
    }

    /** The letter shown on the tile: first letter or digit (Persian included), else a note. */
    static String monoLetter(String title) {
        if (title != null) {
            for (int i = 0; i < title.length(); ) {
                int cp = title.codePointAt(i);
                if (Character.isLetterOrDigit(cp)) return new String(Character.toChars(Character.toUpperCase(cp)));
                i += Character.charCount(cp);
            }
        }
        return "♪";
    }

    static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    // ------------------------------------------------------------------ cards: lean + light sweep

    private static final WeakHashMap<View, ValueAnimator> SHEEN = new WeakHashMap<>();

    /** A card that leans toward the finger and catches a sweep of light when touched. Clicks work as before. */
    @SuppressLint("ClickableViewAccessibility")
    static void card(final View v) {
        if (v == null) return;
        final float dens = v.getResources().getDisplayMetrics().density;
        v.setCameraDistance(9000 * dens);
        Touch.NO_PRESS.put(v, true);   // the lean replaces the flat press-in
        final Sheen sheen = new Sheen();
        v.setForeground(sheen);
        v.setOnTouchListener((view, e) -> {
            int lvl = level(view.getContext());
            if (lvl != Feel.OFF) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sweep(view, sheen, lvl);
                        // fall through
                    case MotionEvent.ACTION_MOVE: {
                        float[] r = lean(e.getX(), e.getY(), view.getWidth(), view.getHeight(), maxLean(lvl));
                        float[] b = base(view);
                        HELD.put(view, true);
                        view.animate().cancel();
                        view.animate().rotationX(r[0]).rotationY(b[0] + r[1]).scaleX(b[1] * 0.975f).scaleY(b[1] * 0.975f).setDuration(e.getActionMasked() == MotionEvent.ACTION_DOWN ? 120 : 60).start();
                        break;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        HELD.remove(view);
                        float[] b0 = base(view);
                        view.animate().cancel();
                        view.animate().rotationX(0f).rotationY(b0[0]).scaleX(b0[1]).scaleY(b0[1]).setDuration(lvl == Feel.LIVELY ? 420 : 260)
                                .setInterpolator(new OvershootInterpolator(lvl == Feel.LIVELY ? 2.2f : 1.2f)).start();
                        break;
                    default: break;
                }
            }
            return view.onTouchEvent(e);   // the card's own click / long press / ripple
        });
    }

    private static void sweep(View v, Sheen s, int lvl) {
        ValueAnimator old = SHEEN.remove(v);
        if (old != null) old.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(-0.4f, 1.4f);
        a.setDuration(lvl == Feel.LIVELY ? 650 : 520);
        a.setInterpolator(new DecelerateInterpolator(1.4f));
        a.addUpdateListener(an -> { s.pos = (float) an.getAnimatedValue(); s.invalidateSelf(); });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) { s.pos = -1f; s.invalidateSelf(); SHEEN.remove(v); }
        });
        SHEEN.put(v, a);
        a.start();
    }

    /** A diagonal band of soft light that crosses the card once (pos -0.4..1.4; below -0.5 = hidden). */
    static final class Sheen extends Drawable {
        float pos = -1f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            if (pos < -0.5f) return;
            Rect b = getBounds();
            float w = b.width(), cx = b.left + pos * w, band = w * 0.35f;
            p.setShader(new LinearGradient(cx - band, b.top, cx + band, b.bottom,
                    new int[]{0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------------ content rising in

    /** The children of a freshly built page rise in one after another with a slight 3D lean. */
    static void rise(final ViewGroup col) {
        if (col == null) return;
        int lvl = level(col.getContext());
        if (lvl == Feel.OFF) return;
        float d = col.getResources().getDisplayMetrics().density;
        int n = Math.min(col.getChildCount(), 10);
        for (int i = 0; i < n; i++) {
            View c = col.getChildAt(i);
            c.setCameraDistance(9000 * d);
            c.setAlpha(0f);
            c.setTranslationY(22 * d);
            c.setRotationX(lvl == Feel.LIVELY ? 14f : 8f);
            c.animate().alpha(1f).translationY(0f).rotationX(0f).setStartDelay(i * (lvl == Feel.LIVELY ? 45L : 30L))
                    .setDuration(lvl == Feel.LIVELY ? 460 : 340).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> { c.setAlpha(1f); c.setTranslationY(0f); c.setRotationX(0f); }).start();
        }
    }

    // ------------------------------------------------------------------ the cover: card flip on song change

    static final WeakHashMap<View, Boolean> FLIPPING = new WeakHashMap<>();

    /** Flip the cover away like a card, run mid (change song), and flip the new one in. Returns false when off. */
    static boolean flip(final View art, final boolean next, final Runnable mid) {
        int lvl = level(art.getContext());
        if (lvl == Feel.OFF) return false;
        float d = art.getResources().getDisplayMetrics().density;
        art.setCameraDistance(12000 * d);
        final float w = art.getWidth();
        final float ang = lvl == Feel.LIVELY ? 70f : 55f;
        FLIPPING.put(art, true);
        art.animate().cancel();
        art.animate().rotationY(next ? -ang : ang).translationX(next ? -w * 0.45f : w * 0.45f).alpha(0f).setDuration(170)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.3f)).withEndAction(() -> {
                    try { mid.run(); } catch (Throwable t) { AppLog.w("Depth/flip", t); }
                    art.setRotationY(next ? ang : -ang);
                    art.setTranslationX(next ? w * 0.45f : -w * 0.45f);
                    art.animate().rotationY(0f).translationX(0f).alpha(1f).setDuration(lvl == Feel.LIVELY ? 380 : 260)
                            .setInterpolator(new OvershootInterpolator(lvl == Feel.LIVELY ? 1.4f : 0.8f))
                            .withEndAction(() -> FLIPPING.remove(art)).start();
                }).start();
        return true;
    }

    // ------------------------------------------------------------------ the cover: floating with the phone's tilt

    /** Leans a view with the phone's tilt. start() while it is on screen, stop() when it leaves. */
    static final class Float3D implements SensorEventListener {
        final View target;
        private SensorManager sm;
        private float rx, ry;
        private boolean on;
        /** Opposite shift for the backdrop (px), so the cover seems to hover above it. */
        float px, py;

        Float3D(View target) { this.target = target; }

        void start() {
            if (on || target == null) return;
            int lvl = level(target.getContext());
            if (lvl == Feel.OFF) return;
            try {
                sm = (SensorManager) target.getContext().getSystemService(Context.SENSOR_SERVICE);
                Sensor g = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
                if (g == null && sm != null) g = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (g == null) return;
                target.setCameraDistance(12000 * target.getResources().getDisplayMetrics().density);
                on = sm.registerListener(this, g, SensorManager.SENSOR_DELAY_UI);
            } catch (Throwable t) { AppLog.w("Depth/float", t); }
        }

        void stop() {
            if (!on) return;
            on = false;
            try { sm.unregisterListener(this); } catch (Throwable t) { AppLog.w("Depth/float stop", t); }
            if (!FLIPPING.containsKey(target)) target.animate().rotationX(0f).rotationY(0f).setDuration(250).start();
            rx = ry = 0f;
            px = py = 0f;
        }

        @Override public void onSensorChanged(SensorEvent e) {
            if (!on || FLIPPING.containsKey(target) || !target.isShown()) return;
            int lvl = level(target.getContext());
            float[] r = tiltFromGravity(e.values[0], e.values[1], lvl == Feel.LIVELY ? 9f : 5f);
            rx = smoothStep(rx, r[0], 0.12f);
            ry = smoothStep(ry, r[1], 0.12f);
            target.setRotationX(rx);
            target.setRotationY(ry);
            float dp = target.getResources().getDisplayMetrics().density;
            px = -ry * 3.2f * dp;
            py = rx * 3.2f * dp;
        }

        @Override public void onAccuracyChanged(Sensor s, int a) { }
    }

    // ------------------------------------------------------------------ monogram tiles for songs without a cover

    /** A rounded gradient tile with the title's first letter, used where a cover is missing. */
    static final class Monogram extends Drawable {
        private final String letter;
        private final int[] cols;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG), gl = new Paint(Paint.ANTI_ALIAS_FLAG);

        Monogram(Context c, String title) {
            letter = monoLetter(title);
            cols = monoColors(title);
            tx.setColor(0xF2FFFFFF);
            tx.setTextAlign(Paint.Align.CENTER);
            Typeface tf = null; try { tf = Fonts.get(c, Ui.W_BOLD); } catch (Throwable ignored) { L.d("Depth/font", ignored); }
            if (tf != null) tx.setTypeface(tf); else tx.setFakeBoldText(true);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            bg.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, cols[0], cols[1], Shader.TileMode.CLAMP));
            c.drawRect(b, bg);
            // a soft light from the top-left corner gives the tile a little depth
            gl.setShader(new android.graphics.RadialGradient(b.left + w * 0.2f, b.top + h * 0.15f, Math.max(w, h) * 0.8f,
                    0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(b, gl);
            tx.setTextSize(h * 0.46f);
            tx.setShadowLayer(h * 0.06f, 0, h * 0.03f, 0x55000000);
            Paint.FontMetrics fm = tx.getFontMetrics();
            c.drawText(letter, b.exactCenterX(), b.exactCenterY() - (fm.ascent + fm.descent) / 2f, tx);
        }
        @Override public void setAlpha(int a) { bg.setAlpha(a); tx.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ------------------------------------------------------------------ v24.6: more effects

    /** A quick 3D pop: the view jumps toward you and settles with a little bounce. */
    static void pop(View v) {
        if (v == null) return;
        int lvl = level(v.getContext());
        if (lvl == Feel.OFF) return;
        v.animate().cancel();
        v.setScaleX(0.86f); v.setScaleY(0.86f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(lvl == Feel.LIVELY ? 420 : 300)
                .setInterpolator(new OvershootInterpolator(lvl == Feel.LIVELY ? 3f : 2f)).start();
    }

    /** Bottom bar: the tapped item hops up and its icon spins once like a coin. */
    static void hop(View item) {
        if (item == null) return;
        int lvl = level(item.getContext());
        if (lvl == Feel.OFF) return;
        float d = item.getResources().getDisplayMetrics().density;
        View icon = item instanceof ViewGroup && ((ViewGroup) item).getChildCount() > 0 ? ((ViewGroup) item).getChildAt(0) : item;
        icon.setCameraDistance(8000 * d);
        icon.animate().cancel();
        icon.setRotationY(0f);
        icon.animate().rotationY(360f).translationY(-6 * d).setDuration(lvl == Feel.LIVELY ? 520 : 380)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .withEndAction(() -> icon.animate().translationY(0f).setDuration(220)
                        .setInterpolator(new OvershootInterpolator(2.5f)).withEndAction(() -> icon.setRotationY(0f)).start()).start();
    }

    /** Lists: rows fold in from below in 3D, one after another, when the list first fills or its tab opens. */
    static void listIntro(android.widget.AbsListView l) {
        if (l == null || level(l.getContext()) == Feel.OFF) return;
        android.view.animation.LayoutAnimationController c = new android.view.animation.LayoutAnimationController(new FoldIn(), 0.08f);
        c.setOrder(android.view.animation.LayoutAnimationController.ORDER_NORMAL);
        l.setLayoutAnimation(c);
        l.setLayoutAnimationListener(null);
    }

    /** Replay the fold-in on the visible list(s) under this holder (a Library tab change). */
    static void replay(ViewGroup holder) {
        if (holder == null || level(holder.getContext()) == Feel.OFF) return;
        for (int i = 0; i < holder.getChildCount(); i++) {
            View c = holder.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            if (c instanceof android.widget.AdapterView) ((ViewGroup) c).scheduleLayoutAnimation();
            else if (c instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) c;
                for (int k = 0; k < g.getChildCount(); k++)
                    if (g.getChildAt(k) instanceof android.widget.AdapterView && g.getChildAt(k).getVisibility() == View.VISIBLE)
                        ((ViewGroup) g.getChildAt(k)).scheduleLayoutAnimation();
            }
        }
    }

    /** A row folding up from a 3D lean while it fades in. */
    static final class FoldIn extends android.view.animation.Animation {
        private final android.graphics.Camera cam = new android.graphics.Camera();
        private float h, w;
        FoldIn() { setDuration(380); setInterpolator(new DecelerateInterpolator(1.8f)); }
        @Override public void initialize(int width, int height, int pw, int ph) { super.initialize(width, height, pw, ph); w = width; h = height; }
        @Override protected void applyTransformation(float t, android.view.animation.Transformation tr) {
            float ang = 38f * (1f - t);
            android.graphics.Matrix m = tr.getMatrix();
            cam.save(); cam.rotateX(ang); cam.getMatrix(m); cam.restore();
            m.preTranslate(-w / 2f, 0f);
            m.postTranslate(w / 2f, h * 0.6f * (1f - t));
            tr.setAlpha(t);
        }
    }

    /** A ring of light that ripples out from a button (play / pause). */
    static void shock(View v) {
        if (v == null || !v.isAttachedToWindow()) return;
        int lvl = level(v.getContext());
        if (lvl == Feel.OFF) return;
        final View root = v.getRootView();
        int[] a = new int[2], r = new int[2];
        v.getLocationInWindow(a); root.getLocationInWindow(r);
        final float cx = a[0] - r[0] + v.getWidth() / 2f, cy = a[1] - r[1] + v.getHeight() / 2f;
        final float r0 = Math.max(v.getWidth(), v.getHeight()) / 2f, r1 = r0 * (lvl == Feel.LIVELY ? 2.6f : 2f);
        final Ring ring = new Ring(cx, cy, MainActivity.ACCENT);
        ring.setBounds(0, 0, root.getWidth(), root.getHeight());
        root.getOverlay().add(ring);
        ValueAnimator an = ValueAnimator.ofFloat(0f, 1f);
        an.setDuration(lvl == Feel.LIVELY ? 620 : 480);
        an.setInterpolator(new DecelerateInterpolator(1.5f));
        an.addUpdateListener(x -> { float t = (float) x.getAnimatedValue(); ring.rad = r0 + (r1 - r0) * t; ring.alpha = 1f - t; ring.invalidateSelf(); });
        an.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { root.getOverlay().remove(ring); }
        });
        an.start();
    }

    static final class Ring extends Drawable {
        final float cx, cy; float rad, alpha = 1f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Ring(float cx, float cy, int color) { this.cx = cx; this.cy = cy; p.setStyle(Paint.Style.STROKE); p.setColor(color); }
        @Override public void draw(Canvas c) {
            p.setStrokeWidth(Math.max(2f, rad * 0.08f * alpha));
            p.setAlpha((int) (200 * alpha));
            c.drawCircle(cx, cy, rad, p);
        }
        @Override public void setAlpha(int x) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Little hearts and sparks burst out of a button (a like). */
    static void burst(View v) {
        if (v == null || !v.isAttachedToWindow()) return;
        int lvl = level(v.getContext());
        if (lvl == Feel.OFF) return;
        final View root = v.getRootView();
        int[] a = new int[2], r = new int[2];
        v.getLocationInWindow(a); root.getLocationInWindow(r);
        float d = v.getResources().getDisplayMetrics().density;
        final Sparks sp = new Sparks(a[0] - r[0] + v.getWidth() / 2f, a[1] - r[1] + v.getHeight() / 2f, lvl == Feel.LIVELY ? 14 : 9, d, MainActivity.ACCENT);
        sp.setBounds(0, 0, root.getWidth(), root.getHeight());
        root.getOverlay().add(sp);
        ValueAnimator an = ValueAnimator.ofFloat(0f, 1f);
        an.setDuration(lvl == Feel.LIVELY ? 900 : 700);
        an.addUpdateListener(x -> { sp.t = (float) x.getAnimatedValue(); sp.invalidateSelf(); });
        an.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { root.getOverlay().remove(sp); }
        });
        an.start();
    }

    /** Where spark i of n is at time t (0..1): flies out at its angle, slows, and falls a little. Pure, tested. */
    static float[] sparkAt(int i, int n, float t, float speed) {
        double ang = (Math.PI * 2 * i) / Math.max(1, n) - Math.PI / 2;
        float dist = speed * (1f - (1f - t) * (1f - t));      // ease out
        float fall = speed * 0.35f * t * t;
        return new float[]{(float) Math.cos(ang) * dist, (float) Math.sin(ang) * dist + fall};
    }

    static final class Sparks extends Drawable {
        final float cx, cy, d; final int n; float t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] cols;
        Sparks(float cx, float cy, int n, float d, int accent) {
            this.cx = cx; this.cy = cy; this.n = n; this.d = d;
            cols = new int[]{accent, 0xFFFF4D8D, 0xFFFFC857, 0xFF7CF5FF};
            tx.setTextAlign(Paint.Align.CENTER);
        }
        @Override public void draw(Canvas c) {
            int al = (int) (255 * (1f - t));
            for (int i = 0; i < n; i++) {
                float[] o = sparkAt(i, n, t, 56 * d * (i % 2 == 0 ? 1f : 0.7f));
                if (i % 3 == 0) {
                    tx.setColor(cols[1]); tx.setAlpha(al); tx.setTextSize(14 * d * (1f - 0.4f * t));
                    c.drawText("♥", cx + o[0], cy + o[1], tx);
                } else {
                    p.setColor(cols[i % cols.length]); p.setAlpha(al);
                    c.drawCircle(cx + o[0], cy + o[1], 3.2f * d * (1f - 0.6f * t), p);
                }
            }
        }
        @Override public void setAlpha(int x) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------------ v24.7: cover flow, 3D pages, cover zoom

    /** Resting rotationY / scale a shelf gives each card (cover flow), so a touch lean comes back to it. */
    private static final WeakHashMap<View, float[]> BASE = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> HELD = new WeakHashMap<>();

    static float[] base(View v) { float[] b = BASE.get(v); return b != null ? b : new float[]{0f, 1f}; }

    /** Cover flow: a card's turn and size for its distance from the shelf's middle (offset -1..1). Pure, tested. */
    static float[] flowAt(float offset, int level) {
        if (level == Feel.OFF) return new float[]{0f, 1f};
        float o = clamp(offset, -1f, 1f);
        float deg = level == Feel.LIVELY ? 24f : 15f;
        return new float[]{-o * deg, 1f - Math.abs(o) * (level == Feel.LIVELY ? 0.10f : 0.06f)};
    }

    /** Shelf cards turn toward the middle like a 3D wall as you scroll. */
    static void coverFlow(final android.widget.HorizontalScrollView hs, final ViewGroup row) {
        if (hs == null || row == null) return;
        final float d = hs.getResources().getDisplayMetrics().density;
        final Runnable apply = () -> {
            int lvl = level(hs.getContext());
            float mid = hs.getScrollX() + hs.getWidth() / 2f, span = Math.max(1f, hs.getWidth() * 0.6f);
            for (int i = 0; i < row.getChildCount(); i++) {
                View c = row.getChildAt(i);
                float cc = row.getLeft() + c.getLeft() + c.getWidth() / 2f;
                float[] f = flowAt((cc - mid) / span, lvl);
                BASE.put(c, f);
                if (HELD.containsKey(c)) continue;
                c.setCameraDistance(9000 * d);
                c.setRotationY(f[0]);
                c.setScaleX(f[1]); c.setScaleY(f[1]);
            }
        };
        hs.setOnScrollChangeListener((v, x, y, ox, oy) -> apply.run());
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(apply));
    }

    /** Now Playing opens: the cover swings up out of the depth. */
    static void zoomIn(View cover) {
        if (cover == null) return;
        int lvl = level(cover.getContext());
        if (lvl == Feel.OFF) return;
        cover.setCameraDistance(12000 * cover.getResources().getDisplayMetrics().density);
        cover.setRotationX(lvl == Feel.LIVELY ? 38f : 24f);
        cover.setAlpha(0.3f);
        cover.animate().rotationX(0f).alpha(1f).setStartDelay(60).setDuration(lvl == Feel.LIVELY ? 620 : 440)
                .setInterpolator(new OvershootInterpolator(lvl == Feel.LIVELY ? 1.3f : 0.7f))
                .withEndAction(() -> { cover.setRotationX(0f); cover.setAlpha(1f); }).start();
    }

    /** Pages: how far a page is turned (degrees) and shrunk while it slides, for progress p (1 = away, 0 = in place). Pure. */
    static float[] pageTurn(float p, int level) {
        if (level == Feel.OFF) return new float[]{0f, 1f};
        float deg = level == Feel.LIVELY ? 16f : 9f;
        return new float[]{deg * p, 1f - (level == Feel.LIVELY ? 0.08f : 0.05f) * p};
    }

    // ------------------------------------------------------------------ v24.8: cube turn, coin flip, sheet swing

    /** A pane turns in like the side of a cube (Online: Music / Radio / Podcasts / Focus). */
    static void cubeIn(View pane, boolean forward, boolean rtl) {
        if (pane == null) return;
        int lvl = level(pane.getContext());
        if (lvl == Feel.OFF || !pane.isAttachedToWindow()) return;
        float d = pane.getResources().getDisplayMetrics().density;
        float[] s = cubeStart(forward, rtl, lvl);
        pane.setCameraDistance(10000 * d);
        pane.animate().cancel();
        pane.setPivotX(s[2] > 0 ? 0f : pane.getWidth());
        pane.setPivotY(pane.getHeight() / 2f);
        pane.setRotationY(s[0]);
        pane.setTranslationX(s[1] * d);
        pane.setAlpha(0.2f);
        pane.animate().rotationY(0f).translationX(0f).alpha(1f).setDuration(lvl == Feel.LIVELY ? 460 : 340)
                .setInterpolator(new DecelerateInterpolator(1.7f))
                .withEndAction(() -> { pane.setRotationY(0f); pane.setTranslationX(0f); pane.setAlpha(1f);
                    pane.setPivotX(pane.getWidth() / 2f); }).start();
    }

    /** Start of a cube turn: {rotationY, translationX in dp, pivot side (+1 = left edge, -1 = right edge)}. Pure. */
    static float[] cubeStart(boolean forward, boolean rtl, int level) {
        if (level == Feel.OFF) return new float[]{0f, 0f, 1f};
        boolean fromRight = forward ^ rtl;
        float deg = level == Feel.LIVELY ? 55f : 35f, dx = level == Feel.LIVELY ? 60f : 36f;
        return fromRight ? new float[]{-deg, dx, 1f} : new float[]{deg, -dx, -1f};
    }

    /** The mini player's cover spins once like a coin when the song changes. */
    static void coin(View art) {
        if (art == null) return;
        int lvl = level(art.getContext());
        if (lvl == Feel.OFF || !art.isShown()) return;
        art.setCameraDistance(8000 * art.getResources().getDisplayMetrics().density);
        art.animate().cancel();
        art.setRotationY(0f);
        art.animate().rotationY(360f).setDuration(lvl == Feel.LIVELY ? 700 : 520)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> art.setRotationY(0f)).start();
    }

    /** A bottom sheet swings up like a lid opening. */
    static void swingUp(View card) {
        if (card == null) return;
        int lvl = level(card.getContext());
        if (lvl == Feel.OFF) return;
        card.setCameraDistance(12000 * card.getResources().getDisplayMetrics().density);
        card.setPivotY(card.getHeight() > 0 ? card.getHeight() : 1000f);
        card.setRotationX(lvl == Feel.LIVELY ? 28f : 16f);
        card.animate().rotationX(0f).setDuration(lvl == Feel.LIVELY ? 520 : 380)
                .setInterpolator(new OvershootInterpolator(lvl == Feel.LIVELY ? 1.2f : 0.6f)).start();
    }

    // ------------------------------------------------------------------ v24.9: tile spin, scroll bend, long-press lift

    /** Album / artist grids: tiles spin in on their vertical axis in a diagonal wave. */
    static void gridIntro(android.widget.GridView g) {
        if (g == null || level(g.getContext()) == Feel.OFF) return;
        android.view.animation.GridLayoutAnimationController c =
                new android.view.animation.GridLayoutAnimationController(new TileSpin(), 0.25f, 0.25f);
        c.setDirection(android.view.animation.GridLayoutAnimationController.DIRECTION_TOP_TO_BOTTOM
                | android.view.animation.GridLayoutAnimationController.DIRECTION_LEFT_TO_RIGHT);
        c.setDirectionPriority(android.view.animation.GridLayoutAnimationController.PRIORITY_NONE);
        g.setLayoutAnimation(c);
    }

    /** A tile turning to face you, like a card on a spinning stand. */
    static final class TileSpin extends android.view.animation.Animation {
        private final android.graphics.Camera cam = new android.graphics.Camera();
        private float h, w;
        TileSpin() { setDuration(460); setInterpolator(new OvershootInterpolator(0.9f)); }
        @Override public void initialize(int width, int height, int pw, int ph) { super.initialize(width, height, pw, ph); w = width; h = height; }
        @Override protected void applyTransformation(float t, android.view.animation.Transformation tr) {
            float ang = 80f * (1f - t), s = 0.82f + 0.18f * t;
            android.graphics.Matrix m = tr.getMatrix();
            cam.save(); cam.rotateY(ang); cam.getMatrix(m); cam.restore();
            m.preTranslate(-w / 2f, -h / 2f);
            m.postScale(s, s);
            m.postTranslate(w / 2f, h / 2f);
            tr.setAlpha(Math.min(1f, t * 1.6f));
        }
    }

    /** Lists bend back a little while they fly and settle when they stop. Wraps the list's own scroll listener. */
    static final class Bend implements android.widget.AbsListView.OnScrollListener {
        private final android.widget.AbsListView.OnScrollListener inner;
        private int lastFirst = -1, lastTop;
        private float ang;
        Bend(android.widget.AbsListView.OnScrollListener inner) { this.inner = inner; }

        @Override public void onScrollStateChanged(android.widget.AbsListView v, int st) {
            if (inner != null) inner.onScrollStateChanged(v, st);
            if (st == SCROLL_STATE_IDLE) {
                ang = 0f; lastFirst = -1;
                v.animate().rotationX(0f).setDuration(420).setInterpolator(new OvershootInterpolator(2f)).start();
            }
        }

        @Override public void onScroll(android.widget.AbsListView v, int first, int vis, int total) {
            if (inner != null) inner.onScroll(v, first, vis, total);
            int lvl = level(v.getContext());
            if (lvl == Feel.OFF || v.getChildCount() == 0) return;
            int top = v.getChildAt(0).getTop();
            if (lastFirst >= 0) {
                int rowH = Math.max(1, v.getChildAt(0).getHeight());
                float delta = (first - lastFirst) * rowH + (lastTop - top);
                ang = bendAngle(ang, delta, v.getResources().getDisplayMetrics().density, lvl);
                if (v.getCameraDistance() < 9000 * v.getResources().getDisplayMetrics().density)
                    v.setCameraDistance(12000 * v.getResources().getDisplayMetrics().density);
                v.setPivotY(v.getHeight() / 2f);
                v.setRotationX(ang);
            }
            lastFirst = first; lastTop = top;
        }
    }

    /** Next bend angle from the scroll step in px: eased toward the speed, capped by level. Pure. */
    static float bendAngle(float prev, float deltaPx, float density, int level) {
        if (level == Feel.OFF) return 0f;
        float max = level == Feel.LIVELY ? 7f : 3.5f;
        float target = -deltaPx / Math.max(0.5f, density) * 0.18f;
        if (target > max) target = max; else if (target < -max) target = -max;
        return prev + (target - prev) * 0.35f;
    }

    /** A long-pressed row lifts toward you before its menu or selection starts. */
    static void lift(View row) {
        if (row == null) return;
        int lvl = level(row.getContext());
        if (lvl == Feel.OFF) return;
        float d = row.getResources().getDisplayMetrics().density;
        row.setCameraDistance(8000 * d);
        row.animate().cancel();
        row.animate().scaleX(1.04f).scaleY(1.04f).rotationX(lvl == Feel.LIVELY ? -9f : -5f).translationZ(10 * d).setDuration(140)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> row.animate().scaleX(1f).scaleY(1f).rotationX(0f).translationZ(0f).setDuration(320)
                        .setInterpolator(new OvershootInterpolator(2.2f)).start()).start();
    }
}
