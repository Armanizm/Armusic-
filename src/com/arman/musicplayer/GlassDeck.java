package com.arman.musicplayer;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v15.2: the Now Playing control row (shuffle, previous, play, next, repeat) sits on a raised
 * 3D glass panel: frosted fill tinted by the cover colours, a bright bevel on the top-left edge and a
 * darker one bottom-right, a light rim, a soft painted shadow, and a slow drifting sheen.
 * When switched off it is the plain row it always was (same children, IDs and listeners).
 *
 * v15.3: clearer glass (about half the fill, tinted from the theme background and the cover so it blends
 * with what is behind it, softer bevel/rim/shadow), and a second slim style that frames the row of small
 * pills under the controls. In the slim style the pills become compact and flow inside the panel
 * (see ChipRow) so none of them sticks out; switched off they go back into their old horizontal scroller.
 */
final class GlassDeck extends LinearLayout {
    final MainActivity a;
    final boolean slim;   // v15.3: the slimmer panel around the pill row
    GlassDeck partner;    // the other panel, so the one switch turns both on/off
    HorizontalScrollView scroller;   // slim only: the old scroller the pills live in when glass is off
    ChipRow chips;                   // slim only: the pill row itself
    boolean on;
    int colA, colB;

    final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG), tint = new Paint(Paint.ANTI_ALIAS_FLAG),
            gloss = new Paint(Paint.ANTI_ALIAS_FLAG), hi = new Paint(Paint.ANTI_ALIAS_FLAG),
            lo = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG),
            sheen = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF panel = new RectF(), tmp = new RectF();
    final Path path = new Path(), inner = new Path();
    final Matrix sheenM = new Matrix();
    LinearGradient sheenShader;
    float radius, sheenPos = 0.3f;
    ValueAnimator drift;
    boolean shown;
    PlayRing ring;   // v15.4: spinning ring around the play button (main row only)

    // panel inset inside the view, so the shadow under it is never clipped by the parent
    final int inL, inT, inR, inB;

    GlassDeck(MainActivity a) { this(a, false); }

    GlassDeck(MainActivity a, boolean slim) {
        super(a);
        this.a = a;
        this.slim = slim;
        setGravity(Gravity.CENTER);
        setWillNotDraw(false);
        setClipChildren(false);   // the play button's press-in shadow and bounce may poke past the row
        if (slim) { inL = a.dp(3); inR = a.dp(3); inT = a.dp(8); inB = a.dp(9); radius = a.dp(20); }
        else { inL = a.dp(3); inR = a.dp(3); inT = a.dp(4); inB = a.dp(12); radius = a.dp(30); }
        for (Paint p : new Paint[]{hi, lo, rim}) p.setStyle(Paint.Style.STROKE);
        hi.setStrokeWidth(a.dp(slim ? 1.5f : 2f));
        lo.setStrokeWidth(a.dp(slim ? 1.5f : 2f));
        rim.setStrokeWidth(Math.max(1f, a.dp(1)));
        colA = MainActivity.ACCENT; colB = MainActivity.ACCENT2;
    }

    static boolean enabled(MainActivity a) { return LookPrefs.pref(a, "npGlass", true); }

    /** Turns the panel on or off; padding and the button looks follow. Safe to call any time. */
    void setOn(boolean v) {
        on = v;
        if (slim) {
            if (on) setPadding(inL + a.dp(8), inT + a.dp(8), inR + a.dp(8), inB + a.dp(8));
            else setPadding(0, 0, 0, 0);
            placeChips();
        } else {
            if (on) setPadding(inL + a.dp(10), inT + a.dp(12), inR + a.dp(10), inB + a.dp(12));
            else setPadding(0, a.dp(14), 0, ring != null ? ring.reach() : 0);   // v15.4: room for the ring below
            styleButtons();
        }
        rebuildShaders();
        requestLayout();
        invalidate();
        syncDrift();
    }

    /** Turns this panel and its partner on/off together (the one "Glass control panel" switch). */
    void setOnBoth(boolean v) {
        setOn(v);
        if (partner != null && partner != this) { try { partner.setOn(v); } catch (Throwable t) { AppLog.w("glass partner", t); } }
    }

    // ---------------------------------------------------------------- slim: the pill row

    /** Slim style: the scroller (old layout) and the pill row; must be called before setOn. */
    void attachChips(HorizontalScrollView s, ChipRow c) {
        scroller = s; chips = c;
        if (s != null && s.getParent() == null) addView(s, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    /** Glass on: the pills sit straight in the panel, compact and wrapping. Off: back in the scroller, as before. */
    void placeChips() {
        if (chips == null || scroller == null) return;
        chips.setWrap(on);
        android.view.ViewParent p = chips.getParent();
        if (on) {
            if (p != this) {
                if (p instanceof android.view.ViewGroup) ((android.view.ViewGroup) p).removeView(chips);
                addView(chips, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            scroller.setVisibility(GONE);
            chips.setPadding(0, 0, 0, 0);
        } else {
            if (p != scroller) {
                if (p instanceof android.view.ViewGroup) ((android.view.ViewGroup) p).removeView(chips);
                scroller.addView(chips, new android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            scroller.setVisibility(VISIBLE);
            chips.setPadding(0, a.dp(20), 0, 0);
        }
        for (int i = 0; i < chips.getChildCount(); i++) {
            View c = chips.getChildAt(i);
            if (!(c instanceof TextView)) continue;
            TextView t = (TextView) c;
            boolean act = t.getCurrentTextColor() == MainActivity.ON_ACC && MainActivity.ON_ACC != MainActivity.SUB;
            if (on) { t.setTextSize(Ui.TEXT_CAPTION); t.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4)); }
            else { t.setTextSize(Ui.TEXT_SMALL); t.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); }
            t.setSingleLine(true);
            a.setPill(t, act);
        }
    }

    /** True for a pill that currently sits in a glass panel (MainActivity.setPill gives it a clear background). */
    static boolean inGlass(View t) {
        return t != null && t.getParent() instanceof ChipRow && ((ChipRow) t.getParent()).wrap;
    }

    /** Cover colours, called on every step of the app's colour glide so it changes smoothly. */
    void setColors(int ca, int cb) {
        if (ca == 0) ca = MainActivity.ACCENT;
        if (cb == 0) cb = MainActivity.ACCENT2;
        if (ca == colA && cb == colB) return;
        colA = ca; colB = cb;
        if (on) { rebuildShaders(); invalidate(); }
        if (ring != null) { ring.setColors(ca, cb); invalidate(); }
        if (partner != null && partner != this && (partner.colA != ca || partner.colB != cb)) partner.setColors(ca, cb);
    }

    static int alpha(int c, int al) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, al)) << 24); }

    // ---------------------------------------------------------------- buttons

    void styleButtons() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c == null) continue;
            if (c == a.npPlay) {
                ImageView p = a.npPlay;
                if (on) {
                    p.setBackground(new LayerDrawable(new Drawable[]{a.gradient(38), new PlayGloss(a)}));
                    Touch.PRESSED.remove(p);
                    p.setStateListAnimator(depthPress(a.dp(8), a.dp(-6)));
                } else {
                    Touch.press(p, 0.94f);   // v16.9: the big play button sinks a little (Settings › Animations)
                    p.setTranslationZ(0f);
                    p.setBackground(a.gradient(38));
                    p.setElevation(a.dp(8));
                }
            } else {
                if (on) Touch.press(c, 0.84f);
                else { Touch.PRESSED.remove(c); c.setStateListAnimator(null); c.setScaleX(1f); c.setScaleY(1f); }
            }
        }
    }

    /** The play button sinks into the glass while pressed (its shadow shrinks) and pops back. */
    static android.animation.StateListAnimator depthPress(float elev, float downZ) {
        android.animation.StateListAnimator s = new android.animation.StateListAnimator();
        android.animation.ObjectAnimator down = android.animation.ObjectAnimator.ofPropertyValuesHolder((Object) null, android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Z, downZ));
        down.setDuration(110);
        android.animation.ObjectAnimator up = android.animation.ObjectAnimator.ofPropertyValuesHolder((Object) null, android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Z, 0f));
        up.setDuration(260);
        up.setInterpolator(new android.view.animation.OvershootInterpolator(2f));
        s.addState(new int[]{android.R.attr.state_pressed}, down);
        s.addState(new int[0], up);
        return s;
    }

    /** Glossy overlay for the round play button: a curved highlight on top, a shade below, a bright rim. */
    static final class PlayGloss extends Drawable {
        final Paint top = new Paint(Paint.ANTI_ALIAS_FLAG), bot = new Paint(Paint.ANTI_ALIAS_FLAG),
                ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF(), t = new RectF();
        final float sw;

        PlayGloss(MainActivity a) {
            sw = Math.max(1f, a.dp(1.2f));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(sw);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            if (b.isEmpty()) return;
            r.set(b);
            t.set(b.left + b.width() * 0.16f, b.top + b.height() * 0.05f, b.right - b.width() * 0.16f, b.top + b.height() * 0.55f);
            top.setShader(new LinearGradient(0, t.top, 0, t.bottom, 0x8CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            bot.setShader(new LinearGradient(0, b.top + b.height() * 0.55f, 0, b.bottom, 0x00000000, 0x38000000, Shader.TileMode.CLAMP));
            ring.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{0xCCFFFFFF, 0x26FFFFFF, 0x59FFFFFF}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas c) {
            if (getBounds().isEmpty()) return;
            c.drawOval(r, bot);
            c.drawOval(t, top);
            tmp.set(r); tmp.inset(sw / 2f, sw / 2f);
            c.drawOval(tmp, ring);
        }
        final RectF tmp = new RectF();

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---------------------------------------------------------------- layout

    /** Fits the buttons on narrow phones: the gaps between them shrink before anything gets cut off. */
    @Override protected void onMeasure(int wSpec, int hSpec) {
        if (slim) { super.onMeasure(wSpec, hSpec); return; }   // the pill row lays itself out
        if (on && MeasureSpec.getMode(wSpec) != MeasureSpec.UNSPECIFIED) {
            int n = 0, sum = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c == null || c.getVisibility() == GONE || !(c.getLayoutParams() instanceof LayoutParams)) continue;
                LayoutParams p = (LayoutParams) c.getLayoutParams();
                sum += Math.max(0, p.width);
                n++;
            }
            if (n > 0) {
                int side = a.dp(10);
                int avail = MeasureSpec.getSize(wSpec) - inL - inR - 2 * side;
                if (avail < sum) {   // very narrow: give back some of the panel's side padding
                    side = a.dp(3);
                    avail = MeasureSpec.getSize(wSpec) - inL - inR - 2 * side;
                    if (getPaddingLeft() != inL + side) setPadding(inL + side, getPaddingTop(), inR + side, getPaddingBottom());
                } else if (getPaddingLeft() != inL + side) setPadding(inL + side, getPaddingTop(), inR + side, getPaddingBottom());
                int m = Math.max(0, Math.min(a.dp(10), (avail - sum) / (2 * n)));
                for (int i = 0; i < getChildCount(); i++) {
                    View c = getChildAt(i);
                    if (c == null || !(c.getLayoutParams() instanceof LayoutParams)) continue;
                    LayoutParams p = (LayoutParams) c.getLayoutParams();
                    p.leftMargin = m; p.rightMargin = m;
                    p.setMarginStart(m); p.setMarginEnd(m);
                }
            }
        } else if (!on) {
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c == null || !(c.getLayoutParams() instanceof LayoutParams)) continue;
                LayoutParams p = (LayoutParams) c.getLayoutParams();
                int m = a.dp(7);
                p.leftMargin = m; p.rightMargin = m; p.setMarginStart(m); p.setMarginEnd(m);
            }
        }
        super.onMeasure(wSpec, hSpec);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuildShaders();
    }

    void rebuildShaders() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        panel.set(inL, inT, w - inR, h - inB);
        radius = Math.min(a.dp(32), panel.height() / 2f);
        path.reset();
        path.addRoundRect(panel, radius, radius, Path.Direction.CW);
        boolean light = MainActivity.LIGHT;
        float L = panel.left, T = panel.top, R = panel.right, B = panel.bottom;

        // v15.3 clear glass. The body is mostly see-through: a thin veil mixed from the theme background
        // and the cover colours (what is actually behind the panel: the blurred cover over the theme
        // background), so it reads as a pane over the screen rather than a plate on top of it.
        // v15.5: everything is scaled by the "Glass transparency" setting (0-100 %). DEFAULT_CLEAR is
        // exactly the v15.3 look; above it the body fades to nothing and the rim/bevel to a faint edge,
        // below it the veil thickens to an opaque frosted plate with stronger tint, gloss and shadow.
        int bg = MainActivity.BG;
        int mid = MainActivity.blend(colA, colB, 0.5f);
        int behind = MainActivity.blend(bg, mid, light ? 0.18f : 0.28f);
        boolean amoled = !light && (Color.red(bg) + Color.green(bg) + Color.blue(bg)) < 12;
        float k = slim ? 0.85f : 1f;   // the slim panel is a touch lighter still
        int clear = clarity(a);
        float body, edge, shade, opaque;   // multipliers; opaque = 0..1 how far towards a solid plate
        if (clear >= DEFAULT_CLEAR) {
            float u = (100 - clear) / (float) (100 - DEFAULT_CLEAR);   // 1 at default, 0 at 100 %
            body = u; edge = 0.25f + 0.75f * u; shade = 0.2f + 0.8f * u; opaque = 0f;
        } else {
            opaque = (DEFAULT_CLEAR - clear) / (float) DEFAULT_CLEAR;   // 0 at default, 1 at 0 %
            body = 1f; edge = 1f + 0.15f * opaque; shade = 1f + 1.2f * opaque;
        }
        shadowMul = shade;
        int veil = light ? 0x4D : amoled ? 0x1A : 0x2E;   // v15.2 was 0x99 / 0x66
        int veilA = (int) (veil * k * body + (255 - veil * k) * opaque);
        if (light) frost.setColor(alpha(MainActivity.blend(0xFFFFFFFF, behind, 0.35f), veilA));
        else frost.setColor(alpha(behind, veilA));
        float tb = body * (1f + 0.8f * opaque), gb = body * (1f + 0.6f * opaque), sb = body * (1f + 0.4f * opaque);
        tint.setShader(new LinearGradient(L, T, R, B,
                new int[]{alpha(MainActivity.blend(colA, bg, 0.25f), (int) ((light ? 0x1C : amoled ? 0x2A : 0x24) * k * tb)),
                        alpha(MainActivity.blend(mid, bg, 0.4f), (int) ((light ? 0x10 : 0x16) * k * tb)),
                        alpha(MainActivity.blend(colB, bg, 0.25f), (int) ((light ? 0x1C : amoled ? 0x2A : 0x24) * k * tb))},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        // faint gloss on the upper half, like light caught on a curved pane
        gloss.setShader(new LinearGradient(0, T, 0, T + panel.height() * 0.5f,
                fa(light ? 0x38FFFFFF : 0x14FFFFFF, gb), 0x00FFFFFF, Shader.TileMode.CLAMP));
        // 3D bevel, softer than v15.2: bright top-left edge, gentle shade bottom-right
        hi.setShader(new LinearGradient(L, T, L + panel.width() * 0.45f, B,
                new int[]{fa(light ? 0xB3FFFFFF : 0x73FFFFFF, edge), fa(light ? 0x33FFFFFF : 0x1AFFFFFF, edge), 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        lo.setShader(new LinearGradient(R - panel.width() * 0.45f, T, R, B,
                new int[]{0x00000000, fa(light ? 0x0D000000 : 0x14000000, edge), fa(light ? 0x1F000000 : amoled ? 0x26000000 : 0x40000000, edge)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        // thin clear rim with a hint of the cover colour: it is what draws the edge when the body is this clear
        rim.setShader(new LinearGradient(L, T, R, B,
                new int[]{fa(light ? 0xB3FFFFFF : 0x80FFFFFF, edge), alpha(colA, (int) ((light ? 0x40 : 0x55) * edge)),
                        alpha(colB, (int) ((light ? 0x33 : 0x40) * edge)), fa(light ? 0x59FFFFFF : 0x2EFFFFFF, edge)},
                new float[]{0f, 0.4f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        // drifting specular band (moved with a matrix, never re-created per frame)
        float bw = panel.width() * 0.35f;
        sheenShader = new LinearGradient(0, 0, bw, bw * 0.35f,
                new int[]{0x00FFFFFF, fa(light ? 0x33FFFFFF : 0x1FFFFFFF, sb), 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        sheen.setShader(sheenShader);
        // shadow: very light under Light themes, a faint cover-tinted glow under dark ones (AMOLED included)
        shadow.setColor(light ? fa(0x09000000, shade) : alpha(MainActivity.blend(colA, 0xFF000000, 0.35f), (int) ((slim ? 0x0A : 0x0E) * shade)));
    }

    /** Scales the alpha channel of a colour by f (clamped to 0..255). */
    static int fa(int c, float f) { return alpha(c, Math.round((c >>> 24) * f)); }

    // ---------------------------------------------------------------- v15.5 transparency setting

    static final int DEFAULT_CLEAR = 70;   // the v15.3 look
    float shadowMul = 1f;

    /** Glass transparency in percent (0 = solid frosted plate, 100 = only a faint edge), steps of 5. */
    static int clarity(MainActivity a) {
        int v;
        try { v = a.prefs.getInt("npGlassClear", DEFAULT_CLEAR); } catch (Throwable t) { v = DEFAULT_CLEAR; }
        return Math.max(0, Math.min(100, v));
    }

    /** Re-tints this panel and its partner after the transparency setting changed (live while dragging). */
    void refreshClarityBoth() {
        rebuildShaders(); invalidate();
        if (partner != null && partner != this) { try { partner.rebuildShaders(); partner.invalidate(); } catch (Throwable t) { AppLog.w("glass partner", t); } }
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!on || panel.isEmpty()) return;
        boolean light = MainActivity.LIGHT;
        // 1. soft shadow under the panel (stacked rounded rects, kept outside the glass so it doesn't muddy it)
        int save = c.save();
        try {
            if (Build.VERSION.SDK_INT >= 26) c.clipOutPath(path);
            else c.clipPath(path, Region.Op.DIFFERENCE);
            float off = a.dp(slim ? 2.5f : 4);
            int layers = slim ? 3 : 5;
            for (int k = 1; k <= layers; k++) {
                float g = a.dp(1.5f) * k;
                tmp.set(panel.left - g * 0.6f, panel.top + off - g * 0.3f, panel.right + g * 0.6f, panel.bottom + off + g);
                c.drawRoundRect(tmp, radius + g, radius + g, shadow);
            }
            if (!light) {   // a thin dark contact shadow right under the glass for depth on bright covers
                tmp.set(panel.left + a.dp(6), panel.top + a.dp(3), panel.right - a.dp(6), panel.bottom + a.dp(2.5f));
                Paint p = shadow; int keep = p.getColor();
                p.setColor(fa(slim ? 0x14000000 : 0x1F000000, shadowMul));
                c.drawRoundRect(tmp, radius, radius, p);
                p.setColor(keep);
            }
        } catch (Throwable t) { /* clip op not allowed on this device: skip the shadow */ }
        c.restoreToCount(save);

        // 2. glass body
        save = c.save();
        c.clipPath(path);
        c.drawRoundRect(panel, radius, radius, frost);
        c.drawRoundRect(panel, radius, radius, tint);
        c.drawRect(panel.left, panel.top, panel.right, panel.top + panel.height() * 0.5f, gloss);
        if (sheenShader != null) {
            float travel = panel.width() * 1.7f;
            sheenM.setTranslate(panel.left - panel.width() * 0.5f + travel * sheenPos, panel.top);
            sheenShader.setLocalMatrix(sheenM);
            c.drawRect(panel, sheen);
        }
        // 3. bevel edges just inside the rim
        float i1 = a.dp(1.5f);
        tmp.set(panel); tmp.inset(i1, i1);
        c.drawRoundRect(tmp, radius - i1, radius - i1, hi);
        c.drawRoundRect(tmp, radius - i1, radius - i1, lo);
        c.restoreToCount(save);
        // 4. rim
        float h = rim.getStrokeWidth() / 2f;
        tmp.set(panel); tmp.inset(h, h);
        c.drawRoundRect(tmp, radius - h, radius - h, rim);
    }

    // ---------------------------------------------------------------- v15.4 spinning play ring

    /** Turns the spinning ring around the play button on/off (Settings > Now Playing look). */
    void setRingOn(boolean v) {
        if (slim) return;
        if (v == (ring != null)) return;
        if (v) {
            ring = new PlayRing(a);
            ring.setColors(colA, colB);
            try { PlayerService s = PlayerService.inst; ring.setPlaying(s != null && s.isPlaying()); } catch (Throwable t) { /* starts paused */ }
        } else ring = null;
        if (!on) setPadding(0, a.dp(14), 0, ring != null ? ring.reach() : 0);
        requestLayout();
        invalidate();
    }

    void setRingPlaying(boolean p) {
        if (ring == null) return;
        boolean wasCalm = ring.calm;
        if (p != ring.playing) { ring.setPlaying(p); invalidate(); }
        else { ring.refreshCalm(); if (ring.calm != wasCalm) { ring.setPlaying(p); invalidate(); } }
    }

    void ringBeat(float strength) {
        if (ring == null) return;
        ring.pulse(strength);
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas c) {
        boolean more = false;
        if (ring != null && a.npPlay != null && a.npPlay.getParent() == this) {
            try { more = ring.draw(c, a.npPlay); }   // under the button, so the icon is never covered
            catch (Throwable t) { AppLog.w("play ring", t); ring = null; }
        }
        super.dispatchDraw(c);
        if (more) postInvalidateOnAnimation();   // stops by itself once nothing draws this row (Now Playing closed, app hidden)
    }

    // ---------------------------------------------------------------- sheen motion

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        shown = isVisible;
        syncDrift();
        if (ring != null && isVisible) { ring.refreshCalm(); ring.last = 0; invalidate(); }   // v15.4: pick the spin back up
    }

    @Override protected void onDetachedFromWindow() {
        shown = false;
        syncDrift();
        super.onDetachedFromWindow();
    }

    /** The sheen drifts only while the panel is on screen, and never with battery saver or animations off. */
    void syncDrift() {
        boolean run = on && shown && isAttachedToWindow() && !LookPrefs.calm(getContext());
        if (run) {
            if (drift == null) {
                drift = ValueAnimator.ofFloat(0f, 1f);
                drift.setDuration(9000);
                drift.setRepeatMode(ValueAnimator.REVERSE);
                drift.setRepeatCount(ValueAnimator.INFINITE);
                drift.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                drift.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    long last;
                    @Override public void onAnimationUpdate(ValueAnimator an) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - last < 33) return;   // ~30 fps is plenty for a slow sheen
                        last = now;
                        sheenPos = (float) an.getAnimatedValue();
                        invalidate();
                    }
                });
                drift.setCurrentPlayTime((long) (sheenPos * 9000));
                drift.start();
            } else if (drift.isPaused()) drift.resume();
        } else if (drift != null) {
            if (!isAttachedToWindow()) { drift.cancel(); drift = null; }
            else if (drift.isRunning()) drift.pause();
        }
    }
}
