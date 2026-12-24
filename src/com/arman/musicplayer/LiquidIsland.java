package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

/**
 * v21.0: a black liquid drop that swells out of the camera hole, falls and melts into the cover.
 * v21.2: pulling Now Playing down stretches a sticky string from the hole to the cover and it springs
 * back on release; the drop takes the theme accent as it nears the cover; the cover dips on landing.
 * Idea after MehdiSekoba/Metaball (no code taken; that repo has no license). Drawn with an AGSL
 * metaball field on Android 13+; if the shader cannot run, a plain Canvas drop is drawn instead.
 */
final class LiquidIsland extends View {
    static final long DURATION = 1250;
    static final float LAND_AT = 0.8f;

    // smooth-min union of: the hole (pill), a neck (capsule hole->drop), the drop, and the cover. The cover itself
    // is never painted, only the liquid that reaches it, so the art stays untouched.
    static final String SHADER =
            "uniform float2 hole; uniform float2 holeHalf; uniform float2 dropC; uniform float dropR; uniform float neck;\n"
          + "uniform float4 cover; uniform float coverR; uniform float oval; uniform float k; uniform float swell; uniform float tint;\n"
          + "layout(color) uniform half4 col; layout(color) uniform half4 col2;\n"
          + "float box(float2 p, float2 c, float2 h, float r) { float2 q = abs(p - c) - h + r; return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }\n"
          + "float seg(float2 p, float2 a, float2 b) { float2 pa = p - a, ba = b - a; float h = clamp(dot(pa, ba) / max(dot(ba, ba), 0.001), 0.0, 1.0); return length(pa - ba * h); }\n"
          + "float smin(float a, float b, float kk) { float h = clamp(0.5 + 0.5 * (b - a) / kk, 0.0, 1.0); return mix(b, a, h) - kk * h * (1.0 - h); }\n"
          + "half4 main(float2 p) {\n"
          + "  float2 hh = holeHalf * (1.0 + swell);\n"
          + "  float dh = box(p, hole, hh, min(hh.x, hh.y));\n"
          + "  float dd = length(p - dropC) - dropR;\n"
          + "  float dn = neck > 0.01 ? seg(p, hole, dropC) - neck : 1e5;\n"
          + "  float2 cc = (cover.xy + cover.zw) * 0.5; float2 ch = (cover.zw - cover.xy) * 0.5;\n"
          + "  float dc = oval > 0.5 ? length(p - cc) - min(ch.x, ch.y) : box(p, cc, ch, coverR);\n"
          + "  float d = smin(smin(smin(dh, dn, k * 0.5), dd, k), dc, k * 0.8);\n"
          + "  float a = clamp(0.5 - d, 0.0, 1.0) * clamp(0.5 + dc, 0.0, 1.0);\n"
          + "  float g = tint * smoothstep(hole.y, cover.y, p.y);\n"
          + "  return mix(col, col2, half(g)) * half(a);\n"
          + "}\n";

    private final Paint paint = new Paint();
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Object shader;            // android.graphics.RuntimeShader, kept untyped so the class loads on old phones
    private boolean failed;
    private View cover;
    private boolean ovalCover;
    private float coverRadius;
    private int accent = 0xFF000000;
    private long start = -1;
    private boolean landed;
    private float pull;               // 0..1, how far the finger stretched the string
    private android.animation.ValueAnimator release;
    Runnable onLand;
    private final int[] me = new int[2], cv = new int[2];

    LiquidIsland(Context c) {
        super(c);
        setWillNotDraw(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static boolean supported() { return Build.VERSION.SDK_INT >= 33; }

    void setCover(View v, boolean oval, float radiusPx) { cover = v; ovalCover = oval; coverRadius = radiusPx; }

    void setAccent(int argb) { accent = argb | 0xFF000000; }

    private boolean animOff() {
        return android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    /** Plays one drip. Safe to call any time; does nothing where unsupported. */
    void drip() {
        if (!supported() || cover == null || !isAttachedToWindow() || animOff()) return;
        start = android.os.SystemClock.uptimeMillis();
        landed = false;
        postInvalidateOnAnimation();
    }

    /** The finger's pull, in px; the string reaches the cover at about 180 dp. */
    void setPullPx(float px) {
        if (!supported() || cover == null) return;
        if (release != null) { release.cancel(); release = null; }
        pull = pullFor(px, getResources().getDisplayMetrics().density);
        invalidate();
    }

    static float pullFor(float px, float density) { return clamp01(px / (150f * density)); }

    /** Finger let go: the string springs back up into the hole. */
    void releasePull() {
        if (pull <= 0.001f) { pull = 0; return; }
        if (release != null) release.cancel();
        release = android.animation.ValueAnimator.ofFloat(pull, 0f);
        release.setDuration(420);
        release.setInterpolator(new android.view.animation.OvershootInterpolator(1.4f));
        release.addUpdateListener(a -> { pull = Math.max(0f, (float) a.getAnimatedValue()); invalidate(); });
        release.start();
    }

    static float clamp01(float x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }
    static float easeIn(float x) { return x * x * x; }
    static float bump(float x) { x = clamp01(x); return (float) Math.sin(Math.PI * x); }

    /** Drip at progress t (0..1): {fall 0..1, radius scale, hole swell, neck scale}. Kept pure for tests. */
    static float[] phase(float t) {
        t = clamp01(t);
        float swell = 0.55f * bump(t / 0.45f);                       // hole bulges first
        float fall = easeIn(clamp01((t - 0.18f) / 0.62f));          // then the drop drops
        float r = 0.55f + 0.6f * bump(t / 0.5f) - 0.35f * clamp01((t - LAND_AT) / 0.2f);
        float neck = 0.35f * (1f - clamp01((fall - 0.05f) / 0.25f)) * clamp01(t / 0.2f);   // snaps once it falls
        return new float[]{fall, Math.max(0f, r), swell, neck};
    }

    /** Pull state for p (0..1): same layout as {@link #phase}; the neck stays attached. */
    static float[] pulled(float p) {
        p = clamp01(p);
        float fall = p * 0.92f;
        return new float[]{fall, 0.8f + 0.4f * p, 0.3f + 0.5f * p, 0.45f - 0.2f * p};
    }

    /** Camera hole in this view's coordinates: {cx, cy, halfW, halfH}. Falls back to a small dot top-center. */
    float[] hole() {
        float d = getResources().getDisplayMetrics().density;
        getLocationInWindow(me);
        WindowInsets wi = getRootWindowInsets();
        // v22.0: getDisplayCutout is Android 9+; on 7 and 8 it crashed the island, now it falls back to the dot
        DisplayCutout dc = null;
        if (wi != null && android.os.Build.VERSION.SDK_INT >= 28) dc = wi.getDisplayCutout();
        if (dc != null && android.os.Build.VERSION.SDK_INT >= 28) {
            for (Rect r : dc.getBoundingRects()) {
                if (r.top < 50 * d && r.width() < getWidth() * 0.5f) {
                    float hw = r.width() / 2f, hh = r.height() / 2f, m = Math.min(hw, hh);
                    return new float[]{r.exactCenterX() - me[0], r.exactCenterY() - me[1], Math.min(hw, m * 1.2f), m * 0.85f};
                }
            }
        }
        return new float[]{getWidth() / 2f, 14 * d - me[1], 7 * d, 7 * d};
    }

    @Override protected void onDraw(Canvas c) {
        if (!supported() || cover == null) return;
        float[] ph = null;
        if (start >= 0) {
            float t = (android.os.SystemClock.uptimeMillis() - start) / (float) DURATION;
            if (t >= 1f) start = -1;
            else {
                ph = phase(t);
                if (!landed && t >= LAND_AT) { landed = true; if (onLand != null) onLand.run(); }
                postInvalidateOnAnimation();
            }
        }
        if (ph == null && pull > 0.005f) ph = pulled(pull);
        if (ph == null) return;
        if (failed) { drawPlain(c, ph); return; }
        try {
            draw33(c, ph);
        } catch (Throwable e) {
            AppLog.w("liquid island", e);
            failed = true;
            drawPlain(c, ph);
        }
    }

    @android.annotation.TargetApi(33)
    private void draw33(Canvas c, float[] ph) {
        android.graphics.RuntimeShader s = (android.graphics.RuntimeShader) shader;
        if (s == null) { s = new android.graphics.RuntimeShader(SHADER); shader = s; }
        float d = getResources().getDisplayMetrics().density;
        float[] h = hole();
        getLocationInWindow(me);
        cover.getLocationInWindow(cv);
        float l = cv[0] - me[0], tp = cv[1] - me[1], rr = l + cover.getWidth() * cover.getScaleX(), bb = tp + cover.getHeight() * cover.getScaleY();
        float base = Math.max(h[3], 6 * d) * 1.15f;
        float dy = h[1] + (tp + base * 0.3f - h[1]) * ph[0];
        s.setFloatUniform("hole", h[0], h[1]);
        s.setFloatUniform("holeHalf", h[2], h[3]);
        s.setFloatUniform("dropC", h[0], dy);
        s.setFloatUniform("dropR", base * ph[1]);
        s.setFloatUniform("neck", base * ph[3]);
        s.setFloatUniform("cover", l, tp, rr, bb);
        s.setFloatUniform("coverR", coverRadius);
        s.setFloatUniform("oval", ovalCover ? 1f : 0f);
        s.setFloatUniform("k", 22 * d);
        s.setFloatUniform("swell", ph[2]);
        s.setFloatUniform("tint", 0.85f);
        s.setColorUniform("col", 0xFF000000);
        s.setColorUniform("col2", accent);
        paint.setShader(s);
        c.drawRect(0, 0, getWidth(), Math.min(getHeight(), tp + 40 * d), paint);
    }

    /** Plain Canvas version: hole bulge, neck and falling drop, no goo. Used only when the shader cannot run. */
    private void drawPlain(Canvas c, float[] ph) {
        float d = getResources().getDisplayMetrics().density;
        float[] h = hole();
        getLocationInWindow(me); cover.getLocationInWindow(cv);
        float tp = cv[1] - me[1];
        float base = Math.max(h[3], 6 * d) * 1.15f;
        float dy = h[1] + (tp + base * 0.3f - h[1]) * ph[0];
        plain.setColor(0xFF000000);
        c.drawCircle(h[0], h[1], Math.min(h[2], h[3]) * (1f + ph[2]), plain);
        if (ph[3] > 0.01f) { plain.setStrokeWidth(base * ph[3] * 2f); plain.setStrokeCap(Paint.Cap.ROUND); c.drawLine(h[0], h[1], h[0], dy, plain); }
        c.drawCircle(h[0], dy, base * ph[1], plain);
    }
}
