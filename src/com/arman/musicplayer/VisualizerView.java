package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.view.View;

import java.util.Random;

public class VisualizerView extends View {
    public static final String[] NAMES = {"Spectrum", "Mirror", "Wave", "Circle", "Pulse", "Off"};
    public int mode = 0;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final Random rnd = new Random();

    static final int N = 48;
    final float[] mags = new float[N];      // smoothed 0..1
    final float[] target = new float[N];
    final float[] wave = new float[128];    // -1..1
    float energy = 0;
    float phase = 0;

    Visualizer vis;
    int attachedSession = -1;
    boolean real = false;
    public boolean playing = false;
    int c1 = 0xFFFF4F6D, c2 = 0xFFFFA24C;

    public VisualizerView(Context c) {
        super(c);
        p.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.STROKE);
    }

    public void setColors(int a, int b) { c1 = a; c2 = b; }

    /** Attach to the player session. Needs RECORD_AUDIO; otherwise falls back to a simulated animation. */
    public void attach(int session, boolean hasPermission) {
        if (!hasPermission || session == 0) { release(); real = false; return; }
        if (vis != null && attachedSession == session) return;
        release();
        try {
            vis = new Visualizer(session);
            vis.setCaptureSize(Math.min(512, Visualizer.getCaptureSizeRange()[1]));
            vis.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] w, int rate) {
                    if (w == null || w.length == 0) return;   // v16.1: a phone call can hand over empty buffers
                    for (int i = 0; i < wave.length; i++) {
                        int idx = i * w.length / wave.length;
                        wave[i] = ((w[idx] & 0xFF) - 128) / 128f;
                    }
                }
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int rate) {
                    if (fft == null || fft.length < 8) return;   // v16.1
                    int bins = fft.length / 2;
                    float sum = 0;
                    for (int i = 0; i < N; i++) {
                        // log-ish distribution of bins
                        int lo = (int) (Math.pow((double) i / N, 2.0) * (bins - 2)) + 1;
                        int hi = Math.max(lo + 1, (int) (Math.pow((double) (i + 1) / N, 2.0) * (bins - 2)) + 1);
                        float m = 0;
                        for (int k = lo; k < hi && k < bins; k++) {
                            float re = fft[2 * k], im = fft[2 * k + 1];
                            m = Math.max(m, (float) Math.hypot(re, im));
                        }
                        float db = (float) (Math.log10(1 + m) / 2.2);
                        target[i] = Math.min(1f, db);
                        sum += target[i];
                    }
                    energy = sum / N;
                }
            }, Math.min(Visualizer.getMaxCaptureRate(), 20000), true, true);
            vis.setEnabled(true);
            attachedSession = session;
            real = true;
        } catch (Throwable e) {
            release();
            real = false;
        }
    }

    public void release() {
        if (vis != null) { try { vis.setEnabled(false); vis.release(); } catch (Throwable ignored) { AppLog.w("VisualizerView/release", ignored); } vis = null; }
        attachedSession = -1;
    }

    @Override protected void onDetachedFromWindow() { release(); super.onDetachedFromWindow(); }

    void simulate() {
        phase += 0.08f;
        float sum = 0;
        for (int i = 0; i < N; i++) {
            if (playing) {
                float base = (float) (0.55 * Math.exp(-i / 18.0) + 0.15);
                float beat = (float) (0.25 * Math.max(0, Math.sin(phase * 2.2)));
                target[i] = Math.min(1f, base + beat * (1 - i / (float) N) + rnd.nextFloat() * 0.25f);
            } else target[i] = 0;
            sum += target[i];
        }
        energy = sum / N;
        for (int i = 0; i < wave.length; i++)
            wave[i] = playing ? (float) (Math.sin(i * 0.25 + phase * 3) * 0.5 * energy + (rnd.nextFloat() - 0.5) * 0.3 * energy) : 0;
    }

    @Override protected void onDraw(Canvas c) {
        if (mode < 0) return;
        renderTo(c, getWidth(), getHeight());
        if (!background) { paceAt = FramePace.next(this, paceAt); return; }   // v26.0: same speed on 60 and 120 Hz
        // v20.7: the blurred copy behind the app (BgVis) runs at ~30 fps and rests while a list is moving, like the
        // aurora; a full-screen blur on every 120 Hz frame was what made Library stutter on QHD phones.
        if (!AuroraView.listMoving) postInvalidateDelayed(AuroraView.FRAME_MS);
    }

    private long paceAt;

    /** v20.7: true for the blurred background copy made by BgVis. */
    boolean background;
    static final java.util.Set<VisualizerView> BACKGROUND =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<VisualizerView, Boolean>());

    /** A list came to rest: start the background copies drawing again. */
    static void resumeBackground() {
        for (VisualizerView v : BACKGROUND) if (v.getVisibility() == VISIBLE) v.postInvalidateOnAnimation();
    }

    /** v11.0: also used by the live wallpaper (ArmusicWallpaper), which has no view on screen. */
    float extEnergy = -1;
    void renderTo(Canvas c, float w, float h) {
        if (!real) simulate();
        if (!real && extEnergy >= 0 && energy > 0.01f) {   // wallpaper: follow the energy the app's visualizer last heard
            float k = Math.min(2.5f, extEnergy / energy);
            for (int i = 0; i < N; i++) target[i] = Math.min(1f, target[i] * k);
            energy = Math.min(1f, energy * k);
        }
        if (!playing) for (int i = 0; i < N; i++) target[i] = 0;
        for (int i = 0; i < N; i++) mags[i] += (target[i] - mags[i]) * (target[i] > mags[i] ? 0.5f : 0.15f);

        if (mode <= 4) {
            // the classic modes now share the psychedelic palette: a rainbow that slowly flows
            tick();
            int[] rb = new int[7];
            for (int k = 0; k < 7; k++) rb[k] = hue(flow * 40 + k * 60, 1f);
            if (mode == 3 || mode == 4) {
                android.graphics.SweepGradient sg = new android.graphics.SweepGradient(w / 2, h / 2, rb, null);
                android.graphics.Matrix mx = new android.graphics.Matrix();
                mx.setRotate(flow * 30, w / 2, h / 2);
                sg.setLocalMatrix(mx);
                p.setShader(sg);
            } else p.setShader(new LinearGradient(0, h, w, 0, rb, null, Shader.TileMode.MIRROR));
        } else p.setShader(new LinearGradient(0, h, w, 0, c1, c2, Shader.TileMode.CLAMP));
        switch (mode) {
            case 0: drawSpectrum(c, w, h); break;
            case 1: drawMirror(c, w, h); break;
            case 2: drawWave(c, w, h); break;
            case 3: drawCircle(c, w, h); break;
            case 4: drawPulse(c, w, h); break;
            case 5: drawKaleido(c, w, h); break;
            case 6: drawFractal(c, w, h); break;
            case 7: drawTunnel(c, w, h); break;
            case 8: drawPlasma(c, w, h); break;
            case 9: drawMandala(c, w, h); break;
            case 10: drawPrism(c, w, h); break;
            case 11: drawBloom(c, w, h); break;
            case 12: drawSpiro(c, w, h); break;
            case 13: drawStars(c, w, h); break;
            case 14: drawVortex(c, w, h); break;
            case 15: drawRings(c, w, h); break;
            case 16: drawRibbons(c, w, h); break;
            case 17: drawBreathe(c, w, h); break;
        }
        if (real && playing) { liveEnergy = energy; liveAt = System.currentTimeMillis(); }
    }

    void drawSpectrum(Canvas c, float w, float h) {
        float gap = w / N;
        float bw = gap * 0.62f;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < N; i++) {
            float bh = Math.max(bw, mags[i] * h * 0.95f);
            float x = i * gap + (gap - bw) / 2;
            r.set(x, h - bh, x + bw, h);
            c.drawRoundRect(r, bw / 2, bw / 2, p);
        }
    }

    void drawMirror(Canvas c, float w, float h) {
        float gap = w / N;
        float bw = gap * 0.55f;
        float mid = h / 2;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < N; i++) {
            int k = i < N / 2 ? (N / 2 - 1 - i) * 2 : (i - N / 2) * 2;
            float m = mags[Math.min(N - 1, k)];
            float bh = Math.max(bw / 2, m * h * 0.48f);
            float x = i * gap + (gap - bw) / 2;
            r.set(x, mid - bh, x + bw, mid + bh);
            c.drawRoundRect(r, bw / 2, bw / 2, p);
        }
    }

    void drawWave(Canvas c, float w, float h) {
        p.setStyle(Paint.Style.STROKE);
        float mid = h / 2;
        for (int layer = 0; layer < 3; layer++) {
            path.reset();
            float amp = h * (0.45f - layer * 0.12f);
            for (int i = 0; i < wave.length; i++) {
                float x = i * w / (wave.length - 1);
                float y = mid + wave[(i + layer * 7) % wave.length] * amp;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            p.setStrokeWidth(dp(3 - layer));
            p.setAlpha(255 - layer * 80);
            c.drawPath(path, p);
        }
        p.setAlpha(255);
    }

    void drawCircle(Canvas c, float w, float h) {
        float cx = w / 2, cy = h / 2;
        float rad = Math.min(w, h) * 0.22f * (1 + energy * 0.25f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(4));
        int bars = N * 2;
        for (int i = 0; i < bars; i++) {
            float m = mags[i < N ? i : bars - 1 - i];
            double a = 2 * Math.PI * i / bars - Math.PI / 2;
            float len = dp(6) + m * Math.min(w, h) * 0.26f;
            float x1 = cx + (float) Math.cos(a) * rad, y1 = cy + (float) Math.sin(a) * rad;
            float x2 = cx + (float) Math.cos(a) * (rad + len), y2 = cy + (float) Math.sin(a) * (rad + len);
            c.drawLine(x1, y1, x2, y2, p);
        }
        p.setStrokeWidth(dp(2));
        c.drawCircle(cx, cy, rad - dp(6), p);
    }

    void drawPulse(Canvas c, float w, float h) {
        float cx = w / 2, cy = h / 2;
        float max = Math.min(w, h) / 2;
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 5; i++) {
            float t = ((phase * 0.6f + i / 5f) % 1f);
            float rr = max * (0.15f + t * 0.85f) * (0.8f + energy * 0.4f);
            p.setStrokeWidth(dp(2) + energy * dp(8) * (1 - t));
            p.setAlpha((int) (255 * (1 - t)));
            c.drawCircle(cx, cy, Math.min(rr, max), p);
        }
        if (real) phase += 0.02f + energy * 0.05f;
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, max * 0.12f * (1 + energy), p);
    }

    // ---------- psychedelic modes ----------
    float flow, bass, treble;
    final float[] hsv = {0, 0.9f, 1f};
    final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);

    // v6.7: colour schemes besides the rainbow; every mode's hue() maps onto the chosen scheme
    public static final String[] PALETTES = {"Rainbow", "Theme", "Fire", "Ocean", "Neon", "Sunset", "Forest", "Ice", "Mono", "Aurora", "Cosmic", "Lava lamp", "Deep sea", "Lavender", "Acid"};
    public static int palette = 0;
    static final int[][] PAL = {
            null, null,
            {0xFFFF2A00, 0xFFFF7A00, 0xFFFFD000, 0xFFFF4500},
            {0xFF0047FF, 0xFF00B4D8, 0xFF48E5C2, 0xFF023E8A},
            {0xFFFF00E5, 0xFF00F0FF, 0xFF7CFF00, 0xFF8A2BFF},
            {0xFFFF4F6D, 0xFFFFA24C, 0xFFFFD36E, 0xFFB5179E},
            {0xFF0B6E4F, 0xFF38EF7D, 0xFFC5F277, 0xFF11998E},
            {0xFFFFFFFF, 0xFFA8E6FF, 0xFF4FC3F7, 0xFFB3B8FF},
            {0xFFFFFFFF, 0xFF9A9AA8, 0xFFDDDDDD, 0xFF6E6E78},
            {0xFF00F5A0, 0xFF00D9F5, 0xFF7B5CFF, 0xFF2EFFB4},   // v12.3 Aurora
            {0xFF1B0B5A, 0xFF7B2FF7, 0xFFF107A3, 0xFF2A9DF4},   // Cosmic
            {0xFFFF3CAC, 0xFF784BA0, 0xFF2B86C5, 0xFFFF8C42},   // Lava lamp
            {0xFF001F54, 0xFF034078, 0xFF1282A2, 0xFF00F5D4},   // Deep sea
            {0xFFB8A1FF, 0xFFE0C3FC, 0xFF8EC5FC, 0xFFD291FF},   // Lavender
            {0xFFCCFF00, 0xFFFF00A0, 0xFF00FFD1, 0xFFFFE600}};  // Acid

    int hue(float h, float v) {
        h = ((h % 360) + 360) % 360;
        if (palette <= 0 || palette >= PALETTES.length) {
            hsv[0] = h; hsv[1] = 0.85f; hsv[2] = v; return android.graphics.Color.HSVToColor(hsv);
        }
        int[] st = palette == 1 ? new int[]{c1, mix(c1, c2, 0.5f), c2, mix(c2, 0xFFFFFFFF, 0.25f)} : PAL[palette];
        float pos = h / 360f * st.length;
        int i = (int) pos % st.length;
        int a = st[i], b = st[(i + 1) % st.length];
        int col = mix(a, b, pos - (int) pos);
        int r = (int) (((col >> 16) & 0xFF) * v), g = (int) (((col >> 8) & 0xFF) * v), bl = (int) ((col & 0xFF) * v);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | ((int) (ar + (br - ar) * f) << 16) | ((int) (ag + (bg - ag) * f) << 8) | (int) (ab + (bb - ab) * f);
    }

    void tick() {
        float b = 0, t = 0;
        for (int i = 0; i < 8; i++) b += mags[i];
        for (int i = N / 2; i < N; i++) t += mags[i];
        bass = b / 8f; treble = t / (N / 2f);
        flow += 0.008f + energy * 0.045f;
    }

    void drawKaleido(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        q.setShader(null); q.setStyle(Paint.Style.FILL);
        int seg = 12;
        for (int k = 0; k < seg; k++) {
            c.save();
            c.rotate(k * 360f / seg + flow * 20, cx, cy);
            if ((k & 1) == 1) c.scale(1, -1, cx, cy);
            for (int i = 0; i < N; i += 2) {
                float f = i / (float) N;
                float r = max * (0.08f + f * 0.88f);
                float ang = (float) (Math.sin(flow * 1.7 + i * 0.21) * 0.22);
                float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r * 0.55f;
                float sz = dp(2) + mags[i] * dp(13) * (1.2f - f * 0.6f);
                q.setColor(hue(flow * 60 + i * 9 + k * 6, 0.65f + mags[i] * 0.35f));
                q.setAlpha((int) (120 + 135 * mags[i]));
                c.drawCircle(x, y, sz, q);
                if ((i & 3) == 0) {
                    q.setAlpha(70);
                    c.drawCircle(x, y, sz * 2.2f, q);
                }
            }
            c.restore();
        }
        q.setAlpha(255);
        q.setColor(hue(flow * 90, 1f));
        c.drawCircle(cx, cy, max * (0.05f + bass * 0.12f), q);
    }

    void drawFractal(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeCap(Paint.Cap.ROUND);
        float spread = 0.35f + treble * 0.9f + (float) Math.sin(flow) * 0.12f;
        float len = max * (0.26f + bass * 0.12f);
        int arms = 6;
        for (int k = 0; k < arms; k++) {
            double a = k * Math.PI * 2 / arms + flow * 0.3;
            branch(c, cx, cy, a, len, 7, spread);
        }
    }

    void branch(Canvas c, float x, float y, double a, float len, int depth, float spread) {
        float x2 = x + (float) Math.cos(a) * len, y2 = y + (float) Math.sin(a) * len;
        q.setStrokeWidth(Math.max(1f, depth * dp(0.55f)));
        q.setColor(hue(flow * 50 + (7 - depth) * 34, 0.6f + 0.4f * mags[Math.min(N - 1, (7 - depth) * 6)]));
        q.setAlpha(90 + depth * 20);
        c.drawLine(x, y, x2, y2, q);
        if (depth <= 0) { q.setStyle(Paint.Style.FILL); c.drawCircle(x2, y2, dp(1.6f) + treble * dp(3), q); q.setStyle(Paint.Style.STROKE); return; }
        float shrink = 0.68f + energy * 0.06f;
        branch(c, x2, y2, a - spread, len * shrink, depth - 1, spread);
        branch(c, x2, y2, a + spread, len * shrink, depth - 1, spread);
    }

    void drawTunnel(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) * 0.75f;
        q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeJoin(Paint.Join.ROUND);
        int rings = 20, sides = 6;
        float z0 = (flow * 1.5f) % 1f;
        for (int i = rings - 1; i >= 0; i--) {
            float z = (i + 1 - z0) / rings;           // 1 far .. 0 near
            float r = max * (float) Math.pow(1 - z, 2.2) + dp(4);
            float rot = (float) (flow * 0.8 + z * 2.5);
            path.reset();
            for (int s2 = 0; s2 <= sides; s2++) {
                double a = rot + s2 * Math.PI * 2 / sides;
                float m = 1f + mags[(s2 * 7 + i * 3) % N] * 0.35f;
                float px = cx + (float) Math.cos(a) * r * m, py = cy + (float) Math.sin(a) * r * m;
                if (s2 == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            q.setStrokeWidth(dp(1) + (1 - z) * dp(5) * (0.6f + energy));
            q.setColor(hue(flow * 70 + i * 18, 1f));
            q.setAlpha((int) (255 * (1 - z) * (0.5f + 0.5f * energy) + 40));
            c.drawPath(path, q);
        }
    }

    /** Layered rose curves with 8-fold symmetry, each layer tied to a band of the music. */
    void drawMandala(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2 * 0.95f;
        q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeJoin(Paint.Join.ROUND);
        for (int layer = 0; layer < 5; layer++) {
            float band = mags[Math.min(N - 1, layer * 9)];
            int petals = 4 + layer * 2;
            float r0 = max * (0.25f + layer * 0.17f) * (0.85f + band * 0.3f);
            float rot = flow * (layer % 2 == 0 ? 0.6f : -0.45f) + layer;
            path.reset();
            for (int i = 0; i <= 180; i++) {
                double th = i * Math.PI * 2 / 180;
                double r = r0 * (0.55 + 0.45 * Math.abs(Math.cos(petals * th / 2.0)));
                float x = cx + (float) (Math.cos(th + rot) * r), y = cy + (float) (Math.sin(th + rot) * r);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            q.setStrokeWidth(dp(1.2f) + band * dp(4));
            q.setColor(hue(flow * 45 + layer * 55, 0.7f + band * 0.3f));
            q.setAlpha(150 + (int) (105 * band));
            c.drawPath(path, q);
            // dots on petal tips
            q.setStyle(Paint.Style.FILL);
            for (int k = 0; k < petals; k++) {
                double th = k * Math.PI * 2 / petals + rot;
                c.drawCircle(cx + (float) Math.cos(th) * r0, cy + (float) Math.sin(th) * r0, dp(1.5f) + band * dp(4), q);
            }
            q.setStyle(Paint.Style.STROKE);
        }
    }

    /** Glass shards mirrored in 8 wedges, like a real tube kaleidoscope. */
    void drawPrism(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        q.setShader(null); q.setStyle(Paint.Style.FILL);
        int seg = 8;
        for (int k = 0; k < seg; k++) {
            c.save();
            c.rotate(k * 360f / seg, cx, cy);
            if ((k & 1) == 1) c.scale(1, -1, cx, cy);
            for (int i = 0; i < 14; i++) {
                float m = mags[(i * 3) % N];
                double a = flow * (0.4 + i * 0.03) + i * 1.7;
                float r = max * (0.15f + 0.75f * (float) ((Math.sin(a * 0.7 + i) + 1) / 2));
                float ang = (float) (0.35 * Math.sin(a + i));
                float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r * 0.4f;
                float sz = dp(6) + m * dp(22);
                path.reset();
                for (int v = 0; v < 3; v++) {
                    double va = a * 1.3 + v * Math.PI * 2 / 3;
                    float vx = x + (float) Math.cos(va) * sz, vy = y + (float) Math.sin(va) * sz;
                    if (v == 0) path.moveTo(vx, vy); else path.lineTo(vx, vy);
                }
                path.close();
                q.setColor(hue(flow * 50 + i * 26, 0.75f + m * 0.25f));
                q.setAlpha(110 + (int) (120 * m));
                c.drawPath(path, q);
            }
            c.restore();
        }
    }

    /** A flower whose petals open with the bass and shimmer with the highs. */
    void drawBloom(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        q.setShader(null); q.setStyle(Paint.Style.FILL);
        for (int ring = 3; ring >= 0; ring--) {
            int petals = 6 + ring * 3;
            float band = mags[Math.min(N - 1, ring * 10 + 2)];
            float len = max * (0.3f + ring * 0.18f) * (0.75f + band * 0.4f + bass * 0.15f);
            float wid = len * (0.28f - ring * 0.03f);
            float rot = flow * (ring % 2 == 0 ? 0.35f : -0.3f) + ring * 0.4f;
            for (int k = 0; k < petals; k++) {
                c.save();
                c.rotate((float) Math.toDegrees(rot + k * Math.PI * 2 / petals), cx, cy);
                path.reset();
                path.moveTo(cx, cy);
                path.cubicTo(cx + len * 0.3f, cy - wid, cx + len * 0.8f, cy - wid * 0.8f, cx + len, cy);
                path.cubicTo(cx + len * 0.8f, cy + wid * 0.8f, cx + len * 0.3f, cy + wid, cx, cy);
                q.setShader(new android.graphics.LinearGradient(cx, cy, cx + len, cy,
                        hue(flow * 40 + ring * 70, 0.9f), hue(flow * 40 + ring * 70 + 60, 0.6f + treble * 0.4f), Shader.TileMode.CLAMP));
                q.setAlpha(150 + (int) (90 * band));
                c.drawPath(path, q);
                c.restore();
            }
        }
        q.setShader(null);
        q.setColor(hue(flow * 80 + 180, 1f));
        c.drawCircle(cx, cy, max * (0.06f + bass * 0.08f), q);
    }

    /** Spirograph: hypotrochoid trails whose gear ratio drifts with the music. */
    void drawSpiro(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2 * 0.9f;
        q.setShader(null); q.setStyle(Paint.Style.STROKE);
        for (int layer = 0; layer < 3; layer++) {
            double R = 1.0, r = 0.27 + layer * 0.11 + Math.sin(flow * 0.2 + layer) * 0.04, d = 0.35 + energy * 0.5 + layer * 0.1;
            float sc = (float) (max / (R - r + d));
            path.reset();
            int steps = 700;
            for (int i = 0; i <= steps; i++) {
                double t = i * Math.PI * 2 * 7 / steps + flow * (0.3 + layer * 0.1);
                double x = (R - r) * Math.cos(t) + d * Math.cos((R - r) / r * t);
                double y = (R - r) * Math.sin(t) - d * Math.sin((R - r) / r * t);
                float px2 = cx + (float) x * sc, py2 = cy + (float) y * sc;
                if (i == 0) path.moveTo(px2, py2); else path.lineTo(px2, py2);
            }
            q.setStrokeWidth(dp(1) + mags[layer * 12] * dp(2.5f));
            q.setColor(hue(flow * 55 + layer * 120, 0.85f));
            q.setAlpha(170);
            c.drawPath(path, q);
        }
    }

    // ---------- more designs ----------
    final float[][] stars = new float[160][3]; // angle, distance 0..1, speed
    boolean starsInit;

    /** Hyperspace: rainbow streaks rushing out of the centre, faster on loud parts. */
    void drawStars(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = (float) Math.hypot(w, h) / 2;
        if (!starsInit) { for (float[] st : stars) { st[0] = (float) (rnd.nextFloat() * Math.PI * 2); st[1] = rnd.nextFloat(); st[2] = 0.3f + rnd.nextFloat(); } starsInit = true; }
        q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeCap(Paint.Cap.ROUND);
        float speed = 0.004f + energy * 0.03f + bass * 0.02f;
        for (int i = 0; i < stars.length; i++) {
            float[] st = stars[i];
            float d0 = st[1];
            st[1] += speed * st[2] * (0.3f + st[1] * 2.5f);
            if (st[1] > 1.05f) { st[0] = (float) (rnd.nextFloat() * Math.PI * 2); st[1] = 0.02f; st[2] = 0.3f + rnd.nextFloat(); d0 = st[1]; }
            float a = st[0] + flow * 0.15f;
            float r1 = d0 * d0 * max, r2 = st[1] * st[1] * max;
            q.setStrokeWidth(dp(0.8f) + st[1] * dp(3));
            q.setColor(hue(flow * 50 + st[0] * 57, 1f));
            q.setAlpha((int) (Math.min(1f, st[1] * 3) * 230));
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * (r2 + dp(1)), cy + (float) Math.sin(a) * (r2 + dp(1)), q);
        }
    }

    /** A galaxy of dots on spiral arms, swirling with the beat. */
    void drawVortex(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        q.setShader(null); q.setStyle(Paint.Style.FILL);
        int arms = 5, per = 42;
        for (int a = 0; a < arms; a++) {
            for (int i = 0; i < per; i++) {
                float f = i / (float) per;
                float m = mags[(int) (f * (N - 1))];
                double ang = a * Math.PI * 2 / arms + f * 5.5 - flow * 1.2;
                float r = max * f * (0.95f + m * 0.15f);
                float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r;
                q.setColor(hue(flow * 60 + f * 300 + a * 20, 0.7f + m * 0.3f));
                q.setAlpha(140 + (int) (115 * m));
                c.drawCircle(x, y, dp(1.2f) + f * dp(3) + m * dp(6), q);
            }
        }
        q.setColor(hue(flow * 90, 1f)); q.setAlpha(255);
        c.drawCircle(cx, cy, max * (0.04f + bass * 0.08f), q);
    }

    /** Neon rings that ripple with the spectrum. */
    void drawRings(Canvas c, float w, float h) {
        tick();
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2 * 0.95f;
        q.setShader(null); q.setStyle(Paint.Style.STROKE);
        int rings = 9;
        for (int k = 0; k < rings; k++) {
            float base = max * (k + 1) / rings;
            path.reset();
            for (int i = 0; i <= 120; i++) {
                double a = i * Math.PI * 2 / 120;
                float m = mags[(int) (Math.abs(Math.sin(a * 2 + k)) * (N - 1))];
                float rr = base * (0.9f + m * 0.18f * (1 + k * 0.08f)) + (float) Math.sin(a * (3 + k) + flow * 2) * dp(2) * (1 + energy * 3);
                float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            int col = hue(flow * 50 + k * 40, 1f);
            q.setColor(col); q.setAlpha(60);
            q.setStrokeWidth(dp(6));
            c.drawPath(path, q);            // soft neon glow
            q.setAlpha(230);
            q.setStrokeWidth(dp(1.6f));
            c.drawPath(path, q);            // bright core
        }
    }

    /** Silky northern-lights ribbons layered on top of each other. */
    void drawRibbons(Canvas c, float w, float h) {
        tick();
        q.setStyle(Paint.Style.FILL);
        for (int layer = 0; layer < 6; layer++) {
            float mid = h * (0.25f + layer * 0.1f);
            float amp = h * (0.08f + mags[layer * 7] * 0.18f);
            path.reset();
            path.moveTo(0, h);
            for (int i = 0; i <= 60; i++) {
                float x = i * w / 60f;
                double t = i / 60.0 * Math.PI * 2;
                float y = mid + (float) (Math.sin(t * (1.2 + layer * 0.3) + flow * (1 + layer * 0.2)) * amp
                        + Math.sin(t * 3.1 - flow * 1.7 + layer) * amp * 0.35);
                path.lineTo(x, y);
            }
            path.lineTo(w, h);
            path.close();
            int col = hue(flow * 35 + layer * 50, 0.9f);
            q.setShader(new LinearGradient(0, mid - amp, 0, h, (col & 0xFFFFFF) | 0x99000000, col & 0xFFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(path, q);
        }
        q.setShader(null);
    }

    android.graphics.Bitmap plasma;
    int[] px;
    final int[] pal = new int[256];
    final android.graphics.Rect src = new android.graphics.Rect();
    final android.graphics.RectF dst = new android.graphics.RectF();
    final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);

    void drawPlasma(Canvas c, float w, float h) {
        tick();
        final int S = 64;
        if (plasma == null) { plasma = android.graphics.Bitmap.createBitmap(S, S, android.graphics.Bitmap.Config.ARGB_8888); px = new int[S * S]; }
        float t = flow * 2.2f;
        for (int i = 0; i < 256; i++) pal[i] = hue(i * 360f / 256f * 2 + t * 40, 0.55f + 0.45f * (float) Math.sin(i * Math.PI / 128 + t) * 0.5f + 0.25f + energy * 0.3f);
        float zoom = 0.11f + bass * 0.05f;
        for (int y = 0; y < S; y++) {
            float fy = (y - S / 2f) * zoom;
            for (int x = 0; x < S; x++) {
                float fx = (x - S / 2f) * zoom;
                double v = Math.sin(fx + t) + Math.sin(fy * 1.3 - t * 0.7) + Math.sin((fx + fy) * 0.8 + t * 1.3)
                        + Math.sin(Math.sqrt(fx * fx + fy * fy) * (1.6 + treble * 2) - t * 1.8);
                px[y * S + x] = pal[((int) ((v + 4) * 32)) & 255];
            }
        }
        plasma.setPixels(px, 0, S, 0, 0, S, S);
        src.set(0, 0, S, S); dst.set(0, 0, w, h);
        bp.setAlpha(230);
        c.drawBitmap(plasma, src, dst, bp);
    }

    // ---------- v11.0 Breathe: a meditation visualizer ----------
    /** The music's energy as the visualizer last heard it (for the live wallpaper), and when. */
    public static volatile float liveEnergy = 0;
    public static volatile long liveAt = 0;
    static final float INHALE = 4f, EXHALE = 6f;
    final Paint bt = new Paint(Paint.ANTI_ALIAS_FLAG);
    long breathT0 = 0;
    float calmE = 0;

    /** 0..1 breath: up over 4 s (inhale), down over 6 s (exhale), eased. [inhale] tells which half. */
    static float breath(long ms, boolean[] inhale) {
        float cyc = (ms % (long) ((INHALE + EXHALE) * 1000)) / 1000f;
        boolean in = cyc < INHALE;
        if (inhale != null) inhale[0] = in;
        float x = in ? cyc / INHALE : 1f - (cyc - INHALE) / EXHALE;
        return (float) (0.5 - 0.5 * Math.cos(Math.PI * x));
    }

    void drawBreathe(Canvas c, float w, float h) {
        tick();
        if (breathT0 == 0) breathT0 = System.currentTimeMillis();
        calmE += (energy - calmE) * 0.03f;   // react to the music, but slowly
        boolean[] in = new boolean[1];
        float b = breath(System.currentTimeMillis() - breathT0, in);
        drawBreatheScene(c, w, h, b, in[0], calmE, flow, q, bt, this, true);
    }

    /** Shared with the live wallpaper. */
    static void drawBreatheScene(Canvas c, float w, float h, float b, boolean inhale, float e, float flow, Paint q, Paint bt, VisualizerView v, boolean words) {
        float cx = w / 2, cy = h / 2, max = Math.min(w, h) / 2;
        float dens = v.getResources().getDisplayMetrics().density;
        q.setShader(null);
        q.setStyle(Paint.Style.FILL);
        // slow colour waves
        for (int k = 0; k < 4; k++) {
            float ph = flow * 0.25f + k * 1.6f;
            float yy = h * (0.25f + k * 0.17f) + (float) Math.sin(ph) * h * 0.05f;
            Path wp = new Path();
            wp.moveTo(0, h);
            for (int i = 0; i <= 24; i++) {
                float x = w * i / 24f;
                float y = yy + (float) Math.sin(i * 0.45f + ph * 1.3f) * h * (0.03f + e * 0.03f + b * 0.02f);
                wp.lineTo(x, y);
            }
            wp.lineTo(w, h); wp.close();
            q.setColor(v.hue(flow * 12 + k * 70, 0.9f));
            q.setAlpha(26 + k * 6);
            c.drawPath(wp, q);
        }
        // breathing ring
        float r = max * (0.32f + 0.38f * b) * (1f + e * 0.06f);
        int col = v.hue(flow * 18 + b * 60, 1f);
        q.setColor(col);
        q.setAlpha((int) (30 + 40 * b));
        c.drawCircle(cx, cy, r * 1.18f, q);
        q.setAlpha((int) (40 + 50 * b));
        c.drawCircle(cx, cy, r, q);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(dens * (2.5f + 2f * b));
        q.setColor(v.hue(flow * 18 + 120, 1f));
        q.setAlpha(200);
        c.drawCircle(cx, cy, r, q);
        q.setStrokeWidth(dens * 1.2f);
        q.setAlpha(90);
        c.drawCircle(cx, cy, max * 0.70f * (1f + e * 0.04f), q);
        q.setStyle(Paint.Style.FILL);
        q.setAlpha(255);
        if (words) {
            bt.setColor(0xFFFFFFFF);
            bt.setTextAlign(Paint.Align.CENTER);
            bt.setTextSize(dens * 18);
            float fade = (float) Math.min(1, Math.min(b, 1 - b) * 4 + 0.35);
            bt.setAlpha((int) (110 * fade));
            c.drawText(Tr.t(inhale ? "Breathe in" : "Breathe out"), cx, cy + dens * 6, bt);
        }
    }

    float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
