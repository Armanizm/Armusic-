package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Frolomuse-style waveform seek bar. */
public class WaveSeekBar extends View {
    public interface OnSeek { void seek(float fraction); }

    final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG), off = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    float[] heights = new float[56];
    float progress = 0, dragProgress = -1;
    float abA = -1, abB = -1;
    boolean enabledSeek = true;
    OnSeek listener;

    public WaveSeekBar(Context c) {
        super(c);
        on.setColor(0xFFFF4F6D);
        off.setColor(0x40FFFFFF);   // v20.8: was 0x33
        headPaint.setColor(0xFFFFFFFF);
        mark.setColor(0xFFFFA24C);
        setSeed(1);
    }

    public void setColor(int c) { on.setColor(c); invalidate(); }

    final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float head = 3f * getResources().getDisplayMetrics().density;

    /** Pure: bar i of n counts as played at progress [prog] (0..1). */
    static boolean played(int i, int n, float prog) { return n > 0 && (i + 0.5f) / n <= prog; }

    public void setSeed(long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < heights.length; i++) {
            float env = (float) (0.55 + 0.45 * Math.sin(i * Math.PI / heights.length));
            heights[i] = Math.max(0.15f, env * (0.35f + r.nextFloat() * 0.65f));
        }
        invalidate();
    }

    public void setProgress(float f) { if (dragProgress < 0) { progress = f; invalidate(); } }
    public void setAB(float a, float b) { abA = a; abB = b; invalidate(); }
    public void setSeekEnabled(boolean e) { enabledSeek = e; setAlpha(e ? 1f : 0.4f); }
    public void setOnSeek(OnSeek l) { listener = l; }
    public boolean isDragging() { return dragProgress >= 0; }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int n = heights.length;
        float gap = w / n, bw = gap * 0.55f;
        float prog = dragProgress >= 0 ? dragProgress : progress;
        for (int i = 0; i < n; i++) {
            float bh = heights[i] * h;
            float x = i * gap + (gap - bw) / 2;
            r.set(x, (h - bh) / 2, x + bw, (h + bh) / 2);
            c.drawRoundRect(r, bw / 2, bw / 2, played(i, n, prog) ? on : off);
        }
        // v20.8: a playhead, so where the song is shows even at 0:03 or on art the accent barely stands out from
        if (enabledSeek && w > 0) {
            float x = Math.max(bw, Math.min(w - bw, prog * w));
            c.drawRoundRect(x - head / 2, h * 0.08f, x + head / 2, h * 0.92f, head / 2, head / 2, headPaint);
        }
        if (abA >= 0) c.drawRect(abA * w - 2, 0, abA * w + 2, h, mark);
        if (abB >= 0) c.drawRect(abB * w - 2, 0, abB * w + 2, h, mark);
    }

    @Override public boolean performClick() { return super.performClick(); }

    // v19.0 TalkBack: announce it as a seek bar and let volume-key/scroll actions move 5% at a time
    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        if (getContentDescription() == null) info.setContentDescription(Tr.t("Song position"));
        info.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(
                android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, progress * 100f));
        if (enabledSeek) {
            info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (enabledSeek && (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            progress = A11y.step(progress, action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            invalidate();
            if (listener != null) listener.seek(progress);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!enabledSeek) return false;
        float f = Math.max(0, Math.min(1, e.getX() / getWidth()));
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
            case MotionEvent.ACTION_MOVE:
                dragProgress = f; invalidate(); return true;
            case MotionEvent.ACTION_UP:
                dragProgress = -1; progress = f; invalidate();
                if (listener != null) listener.seek(f);
                performClick();   // v19.0: accessibility click event (no click listener, so no sound or action)
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragProgress = -1; invalidate(); return true;
        }
        return true;
    }
}
