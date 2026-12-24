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

/** Karaoke lyrics: word-timed lines lit as they are sung. (Moved from V15 in v17.9, code unchanged.) */
final class KaraokeLyrics {
    private KaraokeLyrics() {}

    // =====================================================================
    // 5. Karaoke lyrics
    // =====================================================================

    static boolean karaokeOn(MainActivity a) { return pref(a, "karaoke", true); }

    static final Pattern WORD_TAG = Pattern.compile("<(\\d+):(\\d+)(?:[.:](\\d+))?>");

    static long tagMs(Matcher m) {
        long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
        if (m.group(3) != null) ms += Long.parseLong((m.group(3) + "00").substring(0, 3));
        return ms;
    }

    /** One synced line, lit up left to right (right to left for Persian) as it is sung. */
    static final class KLine extends TextView {
        long start, end = -1;
        int[] wOff;
        long[] wMs;
        float fill = -1f;
        int cA, cB, glowC, dimC;
        float glowR;
        LinearGradient sh, dimSh;
        int shW = -1;

        KLine(Context c) { super(c); }

        /** Strips enhanced-LRC word tags (<mm:ss.xx>) and remembers where each word starts. */
        void setLine(String raw) {
            Matcher m = WORD_TAG.matcher(raw);
            StringBuilder sb = new StringBuilder();
            List<Integer> offs = new ArrayList<>();
            List<Long> times = new ArrayList<>();
            int last = 0;
            while (m.find()) {
                sb.append(raw, last, m.start());
                offs.add(sb.length());
                try { times.add(tagMs(m)); } catch (Exception e) { offs.remove(offs.size() - 1); }
                last = m.end();
            }
            sb.append(raw.substring(last));
            String s = sb.toString();
            int lead = 0;
            while (lead < s.length() && Character.isWhitespace(s.charAt(lead))) lead++;
            String t = s.trim();
            if (t.isEmpty()) t = "♪";
            if (!times.isEmpty() && !"♪".equals(t)) {
                wOff = new int[offs.size()]; wMs = new long[times.size()];
                for (int i = 0; i < wOff.length; i++) {
                    wOff[i] = Math.max(0, Math.min(t.length(), offs.get(i) - lead));
                    wMs[i] = times.get(i);
                }
            }
            setText(t);
        }

        float offsetAt(long pos) {
            int len = getText().length();
            if (len == 0) return 0;
            if (wMs != null && wMs.length > 0) {
                if (pos < wMs[0]) return wOff[0] > 0 ? wOff[0] * clamp((pos - start) / (float) Math.max(1, wMs[0] - start)) : 0;
                int k = 0;
                while (k + 1 < wMs.length && wMs[k + 1] <= pos) k++;
                long t1 = k + 1 < wMs.length ? wMs[k + 1] : Math.max(wMs[k] + 400, end > 0 ? Math.min(end, wMs[k] + 1500) : wMs[k] + 900);
                int o1 = k + 1 < wOff.length ? wOff[k + 1] : len;
                float f = clamp((pos - wMs[k]) / (float) Math.max(1, t1 - wMs[k]));
                return wOff[k] + (o1 - wOff[k]) * f;
            }
            long d = end > start ? end - start : 4000;
            long est = Math.min(d - 150, Math.max(900, len * 105L + 300));
            if (est < 250) est = Math.max(250, d);
            return len * clamp((pos - start) / (float) est);
        }

        void activate(int a, int b, int txt, float glowPx) {
            cA = a; cB = b; glowR = glowPx;
            glowC = (a & 0x00FFFFFF) | 0x99000000;
            dimC = (txt & 0x00FFFFFF) | 0x80000000;
            shW = -1;
            setFill(0f);
        }

        void setFill(float f) {
            if (f < 0) { if (fill >= 0) { fill = -1f; invalidate(); } return; }
            if (fill >= 0 && Math.abs(f - fill) < 0.12f) return;
            fill = f;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            Layout l = getLayout();
            if (fill < 0 || l == null) { super.onDraw(c); return; }
            TextPaint p = getPaint();
            Shader old = p.getShader();
            int lw = Math.max(1, l.getWidth());
            if (sh == null || shW != lw) {
                sh = new LinearGradient(0, 0, lw, 0, cA, cB, Shader.TileMode.CLAMP);
                dimSh = new LinearGradient(0, 0, lw, 0, dimC, dimC, Shader.TileMode.CLAMP);
                shW = lw;
            }
            p.setShader(dimSh);
            super.onDraw(c);
            int len = getText().length();
            float off = Math.min(fill, len);
            if (off > 0) {
                float dx = getCompoundPaddingLeft() - getScrollX(), dy = getExtendedPaddingTop() - getScrollY();
                p.setShader(sh);
                p.setShadowLayer(glowR, 0, 0, glowC);
                for (int i = 0; i < l.getLineCount(); i++) {
                    int ls = l.getLineStart(i), le = l.getLineEnd(i);
                    if (off <= ls) break;
                    boolean rtl = l.getParagraphDirection(i) == Layout.DIR_RIGHT_TO_LEFT;
                    float x0 = l.getLineLeft(i), x1 = l.getLineRight(i);
                    if (off < le) {
                        int io = (int) off;
                        float frac = off - io;
                        float xa = l.getPrimaryHorizontal(io);
                        float xb = io + 1 < le ? l.getPrimaryHorizontal(io + 1) : (rtl ? x0 : x1);
                        float x = xa + (xb - xa) * frac;
                        if (rtl) x0 = x; else x1 = x;
                    }
                    if (x1 <= x0) continue;
                    c.save();
                    c.clipRect(dx + x0 - (rtl ? 0 : glowR * 2), dy + l.getLineTop(i) - glowR * 2,
                            dx + x1 + (rtl ? glowR * 2 : 0), dy + l.getLineBottom(i) + glowR * 2);
                    super.onDraw(c);
                    c.restore();
                }
                p.clearShadowLayer();
            }
            p.setShader(old);
        }
    }

    static final Object[] BLURS = new Object[5];

    /** Android 12+: lines around the sung one go a little soft; older phones only dim them. */
    static void softenLines(MainActivity a, List<TextView> lines, int idx) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean on = pref(a, "lyrBlur", true) && karaokeOn(a) && !calm(a);
        try {
            for (int i = 0; i < lines.size(); i++) {
                int dist = idx < 0 ? 0 : Math.min(4, Math.abs(i - idx));
                android.graphics.RenderEffect fx = null;
                if (on && dist > 0) {
                    if (BLURS[dist] == null) {
                        float r = a.dp(0.9f * dist);
                        BLURS[dist] = android.graphics.RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL);
                    }
                    fx = (android.graphics.RenderEffect) BLURS[dist];
                }
                lines.get(i).setRenderEffect(fx);
            }
        } catch (Throwable t) { AppLog.w("softenLines", t); }
    }
}
