package com.arman.musicplayer;

import android.graphics.Color;

/**
 * Live colours taken from the cover art (aurora, nav pill, title shimmer).
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class ArtTint {
    final MainActivity ma;

    ArtTint(MainActivity ma) { this.ma = ma; }

    /** Picks two lively colours from the cover and glides the app's glow, sparks, nav pill and progress to them. */
    void coverColors(String art) {
        if (!ma.prefs.getBoolean("coverTint", true)) return;
        if (ma.liveA == 0) { ma.liveA = MainActivity.ACCENT; ma.liveB = MainActivity.ACCENT2; }
        if (art == null) { glideColors(MainActivity.ACCENT, MainActivity.ACCENT2); return; }
        final String want = art;
        ImageLoader.get(ma, art, 96, bmp -> {
            if (!want.equals(ma.lastArt)) return;
            int[] c = bmp == null ? null : pickColors(bmp, MainActivity.LIGHT);
            if (c == null) glideColors(MainActivity.ACCENT, MainActivity.ACCENT2); else glideColors(c[0], c[1]);
        });
    }

    static int[] pickColors(android.graphics.Bitmap src, boolean light) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createScaledBitmap(src, 32, 32, true);
        float[] w = new float[12], hs = new float[3];
        float[][] acc = new float[12][3];
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
            int px = b.getPixel(x, y);
            Color.colorToHSV(px, hs);
            if (hs[1] < 0.25f || hs[2] < 0.25f) continue;
            int bin = (int) (hs[0] / 30f) % 12;
            float sc = hs[1] * hs[2];
            w[bin] += sc;
            acc[bin][0] += Color.red(px) * sc; acc[bin][1] += Color.green(px) * sc; acc[bin][2] += Color.blue(px) * sc;
        }
        int best = -1;
        for (int i = 0; i < 12; i++) if (w[i] > 0 && (best < 0 || w[i] > w[best])) best = i;
        if (best < 0 || w[best] < 8f) return null;
        int second = -1;
        for (int i = 0; i < 12; i++) {
            int d = Math.abs(i - best); d = Math.min(d, 12 - d);
            if (d >= 2 && w[i] > w[best] * 0.15f && (second < 0 || w[i] > w[second])) second = i;
        }
        int a = tune(binColor(acc[best], w[best]), light, 0);
        int c2 = second >= 0 ? tune(binColor(acc[second], w[second]), light, 0) : tune(a, light, 35);
        return new int[]{a, c2};
    }

    static int binColor(float[] acc, float w) {
        return Color.rgb((int) (acc[0] / w), (int) (acc[1] / w), (int) (acc[2] / w));
    }

    static int tune(int c, boolean light, float hueShift) {
        float[] h = new float[3];
        Color.colorToHSV(c, h);
        h[0] = (h[0] + hueShift + 360) % 360;
        h[1] = Math.max(0.55f, Math.min(0.95f, h[1]));
        h[2] = light ? Math.max(0.55f, Math.min(0.8f, h[2])) : Math.max(0.8f, h[2]);
        return Color.HSVToColor(h);
    }

    void glideColors(int a0, int b0) {
        final int a = a0, b = b0;
        if (ma.colorAnim != null) ma.colorAnim.cancel();
        final int fa = ma.liveA, fb = ma.liveB;
        final android.animation.ArgbEvaluator ev = new android.animation.ArgbEvaluator();
        ma.colorAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        ma.colorAnim.setDuration(1400);
        ma.colorAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        ma.colorAnim.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            ma.liveA = (int) ev.evaluate(f, fa, a); ma.liveB = (int) ev.evaluate(f, fb, b);
            if (ma.aurora != null) ma.aurora.setColors(ma.liveA, ma.liveB);
            if (ma.npBurst != null) { ma.npBurst.c1 = ma.liveA; ma.npBurst.c2 = ma.liveB; }
            if (ma.npVis != null) ma.npVis.setColors(ma.liveA, ma.liveB);
            if (ma.bgVis != null) ma.bgVis.setColors(ma.liveA, ma.liveB);
            if (ma.navPillBg != null) ma.navPillBg.setColors(new int[]{(ma.liveA & 0x00FFFFFF) | 0x40000000, (ma.liveB & 0x00FFFFFF) | 0x40000000});
            if (ma.miniProgressBg != null) ma.miniProgressBg.setColors(new int[]{ma.liveA, ma.liveB});
            if (ma.npDeck != null) ma.npDeck.setColors(ma.liveA, ma.liveB);   // v15.2
        });
        ma.colorAnim.start();
    }

    /** Title text painted with a slowly sweeping accent gradient. */
    void shimmerTitle() {
        ma.shimmer = android.animation.ValueAnimator.ofFloat(0f, 1f);
        ma.shimmer.setDuration(4200);
        ma.shimmer.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        ma.shimmer.setInterpolator(new android.view.animation.LinearInterpolator());
        final android.graphics.Matrix m = new android.graphics.Matrix();
        ma.shimmer.addUpdateListener(a -> {
            float w = ma.headerTitle.getWidth();
            if (w == 0) return;
            android.graphics.Shader sh = ma.headerTitle.getPaint().getShader();
            if (!(sh instanceof android.graphics.LinearGradient)) {
                sh = new android.graphics.LinearGradient(0, 0, w * 1.5f, 0,
                        new int[]{MainActivity.TXT, MainActivity.TXT, MainActivity.ACCENT, MainActivity.ACCENT2, MainActivity.TXT, MainActivity.TXT},
                        new float[]{0f, 0.3f, 0.45f, 0.55f, 0.7f, 1f}, android.graphics.Shader.TileMode.MIRROR);
                ma.headerTitle.getPaint().setShader(sh);
            }
            m.setTranslate(w * 3f * (float) a.getAnimatedValue() - w * 1.5f, 0);
            sh.setLocalMatrix(m);
            ma.headerTitle.invalidate();
        });
        ma.shimmer.start();
    }
}
