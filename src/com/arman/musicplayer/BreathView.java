package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.View;

/** A circle that grows on the in-breath, holds, and shrinks on the out-breath. */
public class BreathView extends View {
    float[] pattern = {4, 4, 4, 4};          // in, hold, out, hold (seconds)
    int color = 0xFFFF4F6D, txt = 0xFFFFFFFF;
    long start = 0; boolean running = false; int lastPhase = -1; int cycles = 0;
    long endAt = 0;
    Runnable onEnd;
    boolean sound = false;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final String[] NAMES = {"Breathe in", "Hold", "Breathe out", "Hold"};

    public BreathView(Context c) { super(c); tp.setTextAlign(Paint.Align.CENTER); }

    void begin(float[] pat, int minutes) {
        pattern = pat; start = System.currentTimeMillis(); running = true; lastPhase = -1; cycles = 0;
        endAt = minutes > 0 ? start + minutes * 60000L : 0;
        invalidate();
    }
    void end() { running = false; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, maxR = Math.min(w, h) * 0.42f, minR = maxR * 0.38f;
        float total = 0; for (float f : pattern) total += f;
        float frac = 0; int phase = 0; float left = 0;
        long now = System.currentTimeMillis();
        if (running) {
            if (endAt > 0 && now >= endAt) { running = false; if (onEnd != null) post(onEnd); }
            float t = ((now - start) / 1000f) % total;
            cycles = (int) (((now - start) / 1000f) / total);
            float acc = 0;
            for (int i = 0; i < 4; i++) {
                if (t < acc + pattern[i] || i == 3) { phase = i; frac = pattern[i] <= 0 ? 1 : (t - acc) / pattern[i]; left = pattern[i] - (t - acc); break; }
                acc += pattern[i];
            }
            while (pattern[phase] <= 0) phase = (phase + 1) % 4;
            if (phase != lastPhase) { if (lastPhase >= 0) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); if (sound) Chime.play(1, phase == 0 ? 528 : phase == 2 ? 396 : 444, 0.5f); lastPhase = phase; }
        }
        float e = (float) (0.5 - 0.5 * Math.cos(Math.PI * Math.min(1, frac)));
        float k = !running ? 0.5f : phase == 0 ? e : phase == 1 ? 1 : phase == 2 ? 1 - e : 0;
        float r = minR + (maxR - minR) * k;
        p.setStyle(Paint.Style.FILL);
        for (int i = 3; i >= 1; i--) { p.setColor((color & 0x00FFFFFF) | ((18 * i) << 24)); c.drawCircle(cx, cy, r + i * maxR * 0.06f, p); }
        p.setColor((color & 0x00FFFFFF) | 0xCC000000); c.drawCircle(cx, cy, r, p);
        tp.setColor(txt);
        tp.setTextSize(minR * 0.34f);
        c.drawText(running ? NAMES[phase] : "Tap Start", cx, cy, tp);
        if (running) {
            tp.setTextSize(minR * 0.28f);
            c.drawText(String.valueOf((int) Math.ceil(Math.max(0.01f, left))), cx, cy + minR * 0.45f, tp);
            tp.setTextSize(maxR * 0.1f);
            String bot = cycles + (cycles == 1 ? " breath" : " breaths");
            if (endAt > 0) { long s = Math.max(0, (endAt - now) / 1000); bot += String.format(java.util.Locale.US, " • %d:%02d left", s / 60, s % 60); }
            c.drawText(bot, cx, h - maxR * 0.05f, tp);
            postInvalidateOnAnimation();
        }
    }
}
