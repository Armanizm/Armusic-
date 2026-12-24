package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Slowly drifting colour glows plus faint rising sparks: a living background for the app. */
public class AuroraView extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    int[] colors;
    float strength;
    boolean running = true, playing;
    float energy; // eases towards 1 while music plays
    final float[][] sparks = new float[26][4]; // x, y, speed, size (14 used unless embers)
    boolean embers; // v6.7 Coral Ember: warm glowing embers rising like the workout app
    final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    final java.util.Random rnd = new java.util.Random(7);
    long last;
    // v18.0: shaders built once (unit radius at the origin) and placed with a reused matrix; the per-frame alpha
    // goes on the paint, so nothing is allocated in onDraw. Glow shaders are rebuilt only when the colours change.
    final RadialGradient[] glowSh = new RadialGradient[3];
    final int[] glowCol = new int[3];
    final RadialGradient[] emberSh = new RadialGradient[3];
    static final int[] EMBER_COL = {0xFFFFD27A, 0xFFFFA24C, 0xFFFF6A5A};
    final android.graphics.Matrix mx = new android.graphics.Matrix();

    public AuroraView(Context c, int a, int b, boolean light) {
        super(c);
        int mid = blend(a, b);
        colors = new int[]{a, b, mid};
        strength = light ? 0.16f : 0.26f;
        dot.setColor(a);
        for (float[] s : sparks) reseed(s, true);
        for (int i = 0; i < 3; i++) {
            int col = EMBER_COL[i];
            emberSh[i] = new RadialGradient(0f, 0f, 1f, new int[]{(col & 0x00FFFFFF) | 0xFF000000, col & 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
        }
    }

    /** Unit glow gradient for one colour: stops 100% / 33% / 0% alpha; the paint alpha scales it per frame. */
    RadialGradient glowShader(int i) {
        int col = colors[i];
        if (glowSh[i] == null || glowCol[i] != col) {
            glowSh[i] = new RadialGradient(0f, 0f, 1f,
                    new int[]{(col & 0x00FFFFFF) | 0xFF000000, (col & 0x00FFFFFF) | (85 << 24), col & 0x00FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            glowCol[i] = col;
        }
        return glowSh[i];
    }

    /** Places a unit shader at (cx, cy) with radius r. Re-set on the paint so older APIs pick up the new matrix. */
    void place(Paint paint, Shader sh, float cx, float cy, float r) {
        mx.setScale(r, r);
        mx.postTranslate(cx, cy);
        sh.setLocalMatrix(mx);
        paint.setShader(sh);
    }

    static int blend(int a, int b) {
        return Color.rgb((Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2);
    }

    void reseed(float[] s, boolean anywhere) {
        s[0] = rnd.nextFloat();
        s[1] = anywhere ? rnd.nextFloat() : 1.05f;
        s[2] = 0.015f + rnd.nextFloat() * 0.03f;
        s[3] = 1.2f + rnd.nextFloat() * 2.2f;
    }

    /** Live colour change (called while animating from one cover's colours to the next). */
    public void setColors(int a, int b) {
        colors[0] = a; colors[1] = b; colors[2] = blend(a, b); dot.setColor(a);
        dot.setAlpha(255);
    }

    public void setEmbers(boolean e) { embers = e; }

    public void setRunning(boolean r) { running = r; if (r) postInvalidateOnAnimation(); }
    public void setPlaying(boolean pl) { playing = pl; if (running) postInvalidateOnAnimation(); }

    // ---------------------------------------------------------------- v20.7 smooth scrolling
    // The glows are three near-screen-size gradients. Redrawn on every frame of a 120 Hz QHD screen (S21 Ultra) they
    // took the GPU time a scrolling list needs. Now: at most ~30 frames a second (the drift is slow, nobody sees the
    // difference) and no frames at all while a list is being dragged or flung; the last frame stays on screen.
    static final long FRAME_MS = 33;
    static boolean listMoving;
    static final java.util.Set<AuroraView> LIVE =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<AuroraView, Boolean>());

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); LIVE.add(this); }
    @Override protected void onDetachedFromWindow() { LIVE.remove(this); super.onDetachedFromWindow(); }

    /** Called by the scrolling lists (main thread): true while dragged or flung, false once they rest. */
    static void listMoving(boolean moving) {
        if (listMoving == moving) return;
        listMoving = moving;
        if (moving) return;
        for (AuroraView v : LIVE) if (v.running) { v.last = 0; v.postInvalidateOnAnimation(); }
        VisualizerView.resumeBackground();
    }

    /** Pure decision, unit-tested: whether the next frame should be scheduled, and after how many ms (-1 = none). */
    static long nextFrameDelay(boolean running, boolean moving, long drawMs) {
        if (!running || moving) return -1;
        return Math.max(0, FRAME_MS - drawMs);
    }

    void scheduleNext(long drawStart) {
        long d = nextFrameDelay(running, listMoving, SystemClock.uptimeMillis() - drawStart);
        if (d < 0) return;
        if (d == 0) postInvalidateOnAnimation(); else postInvalidateDelayed(d);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1000f);
        last = now;
        energy += ((playing ? 1f : 0f) - energy) * Math.min(1f, dt * 1.5f);
        double t = now / 1000.0;
        float dim = Math.max(w, h);
        for (int i = 0; i < 3; i++) {
            double ph = i * 2.1;
            float cx = (float) (w * (0.5 + 0.42 * Math.sin(t * (0.07 + i * 0.023) + ph)));
            float cy = (float) (h * (0.45 + 0.4 * Math.cos(t * (0.055 + i * 0.017) + ph * 1.3)));
            float pulse = 1f + energy * 0.08f * (float) Math.sin(t * 2.2 + i);
            float r = dim * (0.42f + 0.08f * i) * pulse;
            int col = colors[i];
            int alpha = (int) (255 * strength * (0.8f + 0.35f * energy));
            place(p, glowShader(i), cx, cy, r);
            p.setAlpha(Math.min(255, alpha));
            c.drawCircle(cx, cy, r, p);
        }
        // sparks drift upward, faster and brighter while music plays
        float sp = 0.4f + energy;
        float dens = getResources().getDisplayMetrics().density;
        int n = embers ? sparks.length : 14;
        for (int i = 0; i < n; i++) {
            float[] s = sparks[i];
            if (embers) {
                s[1] -= s[2] * (0.5f + energy * 0.8f) * dt;
                if (s[1] < -0.05f) reseed(s, false);
                float x = (float) (s[0] * w + Math.sin(t * 0.6 + s[3] * 3) * 18);
                float flick = 0.75f + 0.25f * (float) Math.sin(t * 5 + i * 1.7);
                float life = Math.min(1f, s[1] * 2.5f);
                int col = EMBER_COL[i % 3];
                int a = (int) (255 * (0.35f + 0.35f * energy) * life * flick);
                a = Math.max(0, Math.min(255, a));
                float rad = s[3] * dens * 1.2f;
                place(halo, emberSh[i % 3], x, s[1] * h, rad * 4);
                halo.setAlpha(a / 3);
                c.drawCircle(x, s[1] * h, rad * 4, halo);
                dot.setColor(col); dot.setAlpha(a);
                c.drawCircle(x, s[1] * h, rad, dot);
                continue;
            }
            s[1] -= s[2] * sp * dt;
            if (s[1] < -0.05f) reseed(s, false);
            float x = (float) (s[0] * w + Math.sin(t * 0.8 + s[3] * 3) * 12);
            int a = (int) (255 * (0.10f + 0.25f * energy) * Math.min(1f, s[1] * 3));
            dot.setAlpha(Math.max(0, Math.min(255, a)));
            c.drawCircle(x, s[1] * h, s[3] * dens, dot);
        }
        scheduleNext(now);
    }
}
