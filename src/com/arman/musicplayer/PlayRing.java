package com.arman.musicplayer;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;

/**
 * v15.4: a spinning ring around the Now Playing play button. While a song plays a comet arc in the two
 * cover colours (soft glow, bright head) and three small light dots circle the button, about one turn
 * every 3.5 s. On pause it slows down smoothly and fades to a dim still ring; on play it fades back in
 * and speeds up. The button and its icon never rotate. Drawn by the control row (GlassDeck) underneath
 * the button, so it works with the glass panel on or off. It only animates while it is actually being
 * drawn (Now Playing open, app in front) and stays still with battery saver / animations off.
 */
final class PlayRing {
    static boolean enabled(MainActivity a) { return LookPrefs.pref(a, "npSpinRing", true); }

    static final float REV_SEC = 3.5f;         // one turn while playing
    static final float DIM = 0.32f;            // strength of the still ring while paused

    final MainActivity a;
    final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            glow = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF oval = new RectF();
    SweepGradient shader;
    int colA, colB, shaderA, shaderB;
    boolean playing, calm;
    float angle = -90f, dotAngle = 30f;   // degrees
    float speed;                          // turns per second, eased
    float power = DIM;                    // 0..1 overall strength, eased
    float beat;                           // short pulse from the beat detector, decays
    long last;

    PlayRing(MainActivity a) {
        this.a = a;
        for (Paint p : new Paint[]{track, arc, glow}) { p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }
        track.setStrokeWidth(Math.max(1f, a.dp(1.2f)));
        arc.setStrokeWidth(a.dp(2.6f));
        dot.setStyle(Paint.Style.FILL);
        colA = MainActivity.ACCENT; colB = MainActivity.ACCENT2;
        calm = safeCalm();
    }

    boolean safeCalm() {
        try { return LookPrefs.calm(a); } catch (Throwable t) { return false; }
    }

    /** Re-reads battery saver / animations-off; cheap enough to call on state changes, not per frame. */
    void refreshCalm() { calm = safeCalm(); }

    void setColors(int ca, int cb) { colA = ca; colB = cb; }

    void setPlaying(boolean p) {
        if (p != playing) last = 0;   // fresh time base so a long pause doesn't make it jump
        playing = p;
        refreshCalm();
        if (calm) { speed = 0f; power = p ? 1f : DIM; }
    }

    void pulse(float strength) {
        if (calm || !playing) return;
        beat = Math.max(beat, Math.min(1f, 0.35f + 0.4f * strength));
    }

    /** Pixels the ring reaches past the button's edge (the row keeps this much room). */
    int reach() { return a.dp(11); }

    /** Draws the ring around {@code b} in the host's coordinates; returns true while it still moves. */
    boolean draw(Canvas c, View b) {
        if (b == null || b.getVisibility() != View.VISIBLE || b.getWidth() <= 0) return false;
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0f : Math.min(0.05f, (now - last) / 1000f);
        last = now;

        float targetSpeed = playing && !calm ? 1f / REV_SEC : 0f;
        float targetPower = playing ? 1f : DIM;
        if (calm) { speed = 0f; power = targetPower; beat = 0f; }
        else {
            // speeds up over ~0.6 s, winds down over ~1 s; fades a little quicker than it slows
            float k = targetSpeed > speed ? 3.2f : 2.2f;
            speed += (targetSpeed - speed) * Math.min(1f, dt * k);
            if (Math.abs(targetSpeed - speed) < 0.002f) speed = targetSpeed;
            power += (targetPower - power) * Math.min(1f, dt * 3f);
            if (Math.abs(targetPower - power) < 0.004f) power = targetPower;
            beat *= (float) Math.exp(-dt * 4.5f);
            if (beat < 0.01f) beat = 0f;
            angle = (angle + speed * 360f * dt) % 360f;
            dotAngle = (dotAngle - speed * 0.62f * 360f * dt) % 360f;   // the dots drift the other way, slower
        }

        float sc = calm ? 1f : Math.max(0.5f, Math.min(1.3f, b.getScaleX()));   // follows the play/pause bounce
        float cx = b.getLeft() + b.getTranslationX() + b.getWidth() / 2f;
        float cy = b.getTop() + b.getTranslationY() + b.getHeight() / 2f;
        float r = (b.getWidth() / 2f + a.dp(4.5f)) * sc * (1f + 0.025f * beat);
        float pw = Math.max(0f, Math.min(1f, power));
        float alpha = b.getAlpha();

        if (shader == null || shaderA != colA || shaderB != colB) {
            shaderA = colA; shaderB = colB;
            // tail (transparent) -> first cover colour -> second cover colour at the head
            shader = new SweepGradient(0f, 0f,
                    new int[]{0x00FFFFFF & colA, GlassDeck.alpha(colA, 0x55), GlassDeck.alpha(colA, 0xCC),
                            GlassDeck.alpha(MainActivity.blend(colB, 0xFFFFFFFF, 0.15f), 0xFF), GlassDeck.alpha(colB, 0xFF)},
                    new float[]{0f, 0.35f, 0.7f, 0.97f, 1f});
            arc.setShader(shader);
            glow.setShader(shader);
        }

        int save = c.save();
        c.translate(cx, cy);
        oval.set(-r, -r, r, r);
        // faint full track so the ring reads as a ring even where the comet tail fades out
        int mid = MainActivity.blend(colA, colB, 0.5f);
        track.setColor(GlassDeck.alpha(mid, (int) ((0x26 + 0x1A * pw) * alpha)));
        c.drawOval(oval, track);

        c.rotate(angle);
        // soft glow: the same comet drawn wider and fainter (no blur filters, so it stays on the GPU)
        float g = 0.55f + 0.45f * beat;
        glow.setStrokeWidth(a.dp(9f));
        glow.setAlpha((int) (255 * 0.10f * pw * g * alpha));
        c.drawArc(oval, 0f, 359f, false, glow);
        glow.setStrokeWidth(a.dp(5f));
        glow.setAlpha((int) (255 * 0.22f * pw * g * alpha));
        c.drawArc(oval, 0f, 359f, false, glow);
        arc.setAlpha((int) (255 * (0.35f + 0.65f * pw) * alpha));
        c.drawArc(oval, 0f, 359f, false, arc);
        // the comet's bright head
        float hx = (float) Math.cos(Math.toRadians(359)) * r, hy = (float) Math.sin(Math.toRadians(359)) * r;
        dot.setColor(GlassDeck.alpha(colB, (int) (0x40 * pw * alpha)));
        c.drawCircle(hx, hy, a.dp(4.2f) * (1f + 0.3f * beat), dot);
        dot.setColor(GlassDeck.alpha(MainActivity.blend(colB, 0xFFFFFFFF, 0.55f), (int) (0xF0 * pw * alpha)));
        c.drawCircle(hx, hy, a.dp(1.9f), dot);
        c.rotate(-angle);

        // three small orbiting lights just outside the ring
        float dr = r + a.dp(4.5f);
        for (int i = 0; i < 3; i++) {
            double t = Math.toRadians(dotAngle + i * 120f);
            float x = (float) Math.cos(t) * dr, y = (float) Math.sin(t) * dr;
            int col = i == 1 ? colB : colA;
            dot.setColor(GlassDeck.alpha(col, (int) ((0x30 + 0x30 * beat) * pw * alpha)));
            c.drawCircle(x, y, a.dp(3f), dot);
            dot.setColor(GlassDeck.alpha(MainActivity.blend(col, 0xFFFFFFFF, 0.5f), (int) (0xC8 * pw * alpha)));
            c.drawCircle(x, y, a.dp(1.3f), dot);
        }
        c.restoreToCount(save);

        if (calm) return false;
        return speed != targetSpeed || power != targetPower || speed > 0f || beat > 0f;
    }
}
