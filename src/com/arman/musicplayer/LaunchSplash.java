package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.arman.musicplayer.LookPrefs.MP;
import static com.arman.musicplayer.LookPrefs.WC;
import static com.arman.musicplayer.LookPrefs.calm;
import static com.arman.musicplayer.LookPrefs.pref;
import static com.arman.musicplayer.LookPrefs.clamp;

/** Particle launch animation. (Moved from V15 in v17.9, code unchanged.) */
final class LaunchSplash {
    private LaunchSplash() {}

    // =====================================================================
    // 4. Particle launch animation
    // =====================================================================

    static boolean splashOn(MainActivity a) { return pref(a, "splash", true) && !calm(a); }

    static void splash(MainActivity a, FrameLayout root) {
        try {
            if (!splashOn(a)) return;
            Splash s = new Splash(a);
            root.addView(s, new FrameLayout.LayoutParams(MP, MP));
        } catch (Throwable t) { AppLog.w("splash", t); }
    }

    static final class Splash extends View {
        static final long CONVERGE = 720, REVEAL_END = 950, END = 1180;
        final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG),
                img = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        final int bg;
        float[] tx, ty, ang, rad, delay;
        int[] col;
        int n;
        Bitmap icon;
        float iconSize, cell;
        long t0 = -1;
        boolean done;
        final RectF dst = new RectF(); // v18.0: reused, not allocated per frame

        Splash(MainActivity a) {
            super(a);
            bg = MainActivity.BG;
            setClickable(true);
            setOnClickListener(v -> finish(140));
            setElevation(a.dp(30));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w == 0 || h == 0 || n > 0) return;
            try { build(w, h); } catch (Throwable t) { AppLog.w("splash build", t); finish(0); }
        }

        void build(int w, int h) {
            iconSize = Math.min(w, h) * 0.34f;
            Drawable d = getContext().getPackageManager().getApplicationIcon(getContext().getApplicationInfo());
            int is = Math.max(64, (int) iconSize);
            icon = Bitmap.createBitmap(is, is, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(icon);
            d.setBounds(0, 0, is, is);
            d.draw(c);
            int step = Math.max(2, is / 34);
            cell = step;
            List<float[]> pts = new ArrayList<>();
            for (int y = step / 2; y < is; y += step)
                for (int x = step / 2; x < is; x += step) {
                    int px = icon.getPixel(x, y);
                    if (Color.alpha(px) > 110) pts.add(new float[]{x, y, px});
                }
            Random r = new Random(7);
            while (pts.size() > 900) pts.remove(r.nextInt(pts.size()));
            n = pts.size();
            tx = new float[n]; ty = new float[n]; ang = new float[n]; rad = new float[n]; delay = new float[n]; col = new int[n];
            float cx = w / 2f, cy = h * 0.45f, ox = cx - is / 2f, oy = cy - is / 2f;
            float far = (float) Math.hypot(w, h) * 0.55f;
            for (int i = 0; i < n; i++) {
                float[] p = pts.get(i);
                tx[i] = ox + p[0]; ty[i] = oy + p[1];
                col[i] = ((int) p[2]) | 0xFF000000;
                ang[i] = (float) (r.nextFloat() * Math.PI * 2);
                rad[i] = far * (0.45f + 0.55f * r.nextFloat());
                delay[i] = r.nextFloat() * 220f;
            }
            glow.setShader(new RadialGradient(cx, cy, iconSize * 1.1f,
                    new int[]{(MainActivity.ACCENT & 0x00FFFFFF) | 0x99000000, (MainActivity.ACCENT2 & 0x00FFFFFF) | 0x33000000, 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        static float easeOut(float q) { q = clamp(q); float k = 1f - q; return 1f - k * k * k; }

        @Override protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            if (t0 < 0) t0 = now;
            long t = now - t0;
            c.drawColor(bg);
            if (n == 0) { if (t > 300) finish(0); else postInvalidateOnAnimation(); return; }
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * 0.45f;
            // glow builds up as the particles arrive, then softens
            float ga = t < 380 ? 0 : t < 820 ? (t - 380) / 440f : Math.max(0.55f, 1f - (t - 820) / 700f);
            glow.setAlpha((int) (255 * clamp(ga)));
            c.drawCircle(cx, cy, iconSize * 1.1f, glow);
            float partA = t < 700 ? 1f : 1f - clamp((t - 700) / 220f);
            if (partA > 0) {
                for (int i = 0; i < n; i++) {
                    float q = easeOut((t - delay[i]) / (CONVERGE - 220f));
                    float swirl = (1f - q) * 1.3f;
                    float a0 = ang[i] + swirl;
                    float sx = cx + (float) Math.cos(a0) * rad[i], sy = cy + (float) Math.sin(a0) * rad[i];
                    float x = sx + (tx[i] - sx) * q, y = sy + (ty[i] - sy) * q;
                    dot.setColor(col[i]);
                    dot.setAlpha((int) (255 * partA * (0.35f + 0.65f * q)));
                    c.drawCircle(x, y, cell * (0.38f + 0.3f * q), dot);
                }
            }
            if (t > 640 && icon != null) {
                float ia = clamp((t - 640) / 260f);
                float sc = 0.96f + 0.04f * ia + (t > REVEAL_END ? 0.08f * clamp((t - REVEAL_END) / (float) (END - REVEAL_END)) : 0f);
                float s = iconSize * sc;
                img.setAlpha((int) (255 * ia));
                dst.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
                c.drawBitmap(icon, null, dst, img);
            }
            if (t > REVEAL_END && !done) setAlpha(1f - clamp((t - REVEAL_END) / (float) (END - REVEAL_END)));
            if (t >= END) { finish(0); return; }
            if (!done) postInvalidateOnAnimation();
        }

        void finish(long fade) {
            if (done) return;
            done = true;
            setClickable(false);
            animate().alpha(0f).setDuration(fade).withEndAction(() -> {
                ViewGroup p = (ViewGroup) getParent();
                if (p != null) p.removeView(this);
                if (icon != null) { icon.recycle(); icon = null; }
            }).start();
        }
    }
}
