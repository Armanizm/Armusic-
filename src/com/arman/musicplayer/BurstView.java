package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Particles that burst out from behind the artwork on each beat, plus a breathing glow. */
public class BurstView extends View {
    public interface Beat { void onBeat(float strength); }
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), g = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final int MAX = 90;
    final float[] x = new float[MAX], y = new float[MAX], vx = new float[MAX], vy = new float[MAX], life = new float[MAX], size = new float[MAX];
    final int[] col = new int[MAX];
    final java.util.Random rnd = new java.util.Random();
    int c1, c2;
    View anchor; VisualizerView vis; Beat beat;
    boolean running, playing;
    float avg = 0.2f, glow, glowTarget, cool, beatCool; double breath;
    long last; double synth;
    final int[] loc = new int[2], me = new int[2];
    // v18.0: glow shader built at unit radius once per colour pair, placed with a reused matrix (no onDraw allocation)
    RadialGradient glowSh; int shC1, shC2;
    final android.graphics.Matrix mx = new android.graphics.Matrix();

    public BurstView(Context c, int a, int b) { super(c); c1 = a; c2 = b; }

    public void start() { if (!running) { running = true; last = 0; postInvalidateOnAnimation(); } }
    public void stop() { running = false; }

    void emit(float cx, float cy, float rad, int n, float power) {
        float d = getResources().getDisplayMetrics().density;
        for (int k = 0, i = 0; i < MAX && k < n; i++) {
            if (life[i] > 0) continue;
            double a = rnd.nextDouble() * Math.PI * 2;
            x[i] = cx + (float) Math.cos(a) * rad * 0.9f;
            y[i] = cy + (float) Math.sin(a) * rad * 0.9f;
            float sp = (60 + rnd.nextFloat() * 160) * d * power;
            vx[i] = (float) Math.cos(a) * sp; vy[i] = (float) Math.sin(a) * sp;
            life[i] = 1f; size[i] = (1.5f + rnd.nextFloat() * 3f) * d;
            col[i] = rnd.nextBoolean() ? c1 : c2;
            k++;
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (anchor == null || anchor.getWidth() == 0) { if (running) postInvalidateOnAnimation(); return; }
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        anchor.getLocationInWindow(loc); getLocationInWindow(me);
        float cx = loc[0] - me[0] + anchor.getWidth() / 2f, cy = loc[1] - me[1] + anchor.getHeight() / 2f;
        float rad = anchor.getWidth() / 2f;

        // energy: real visualizer data when attached, otherwise a gentle synthetic pulse
        float e;
        if (vis != null && vis.real && vis.getVisibility() == VISIBLE) e = vis.energy;
        else if (playing) { synth += dt * 2.1 * Math.PI; e = 0.25f + 0.25f * (float) Math.pow(Math.max(0, Math.sin(synth)), 8); }
        else e = 0;
        avg += (e - avg) * Math.min(1f, dt * 2f);
        cool -= dt;
        if (playing && cool <= 0 && e > avg * 1.18f && e > 0.12f) {
            float s = Math.min(1.6f, (e - avg) / Math.max(0.05f, avg) * 2f + 0.6f);
            emit(cx, cy, rad, (int) (8 + 10 * s), s);
            glowTarget = Math.max(glowTarget, 0.55f + 0.2f * Math.min(1f, s));
            cool = 0.22f;
            if (beat != null && beatCool <= 0) { beat.onBeat(s); beatCool = 1.6f; }
        }
        beatCool -= dt;
        // slow breathing: a ~7 s sine, beats only nudge it, and everything fades in and out softly
        breath += dt * (2 * Math.PI / 7.0);
        float base = playing ? 0.32f + 0.12f * (float) Math.sin(breath) : 0f;
        glowTarget += (base - glowTarget) * Math.min(1f, dt * 0.4f);
        if (glowTarget < base) glowTarget = base;
        float rate = glowTarget > glow ? 0.9f : 0.5f;
        glow += (glowTarget - glow) * Math.min(1f, dt * rate);

        // breathing glow behind the artwork
        float gr = rad * (1.25f + 0.25f * glow);
        int ga = (int) (110 * glow);
        if (glowSh == null || shC1 != c1 || shC2 != c2) {
            glowSh = new RadialGradient(0f, 0f, 1f, new int[]{(c1 & 0xFFFFFF) | 0xFF000000, (c2 & 0xFFFFFF) | (0x80 << 24), c2 & 0xFFFFFF},
                    new float[]{0.55f, 0.8f, 1f}, Shader.TileMode.CLAMP);
            shC1 = c1; shC2 = c2;
        }
        mx.setScale(gr, gr);
        mx.postTranslate(cx, cy);
        glowSh.setLocalMatrix(mx);
        g.setShader(glowSh);
        g.setAlpha(ga);
        c.drawCircle(cx, cy, gr, g);

        boolean any = false;
        for (int i = 0; i < MAX; i++) {
            if (life[i] <= 0) continue;
            any = true;
            life[i] -= dt * 0.9f;
            vx[i] *= (1 - dt * 1.2f); vy[i] *= (1 - dt * 1.2f);
            x[i] += vx[i] * dt; y[i] += vy[i] * dt;
            p.setColor(col[i]);
            p.setAlpha((int) (230 * Math.max(0, life[i])));
            c.drawCircle(x[i], y[i], size[i] * (0.5f + life[i] * 0.5f), p);
        }
        if (running || any) postInvalidateOnAnimation();
    }
}
