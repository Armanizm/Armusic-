package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.text.Layout;
import android.widget.FrameLayout;
import android.widget.TextView;

/** v21.4: soft fade on both sides of a scrolling (marquee) title, drawn by the parent so it works on every ROM. */
final class FadeEdges extends FrameLayout {
    private final TextView text;
    private final int len;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    FadeEdges(Context c, TextView text, int len) {
        super(c);
        this.text = text; this.len = len;
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setWillNotDraw(false);
    }

    /** True when the title is wider than the space it has, i.e. it scrolls. */
    static boolean overflows(float textW, int viewW) { return viewW > 0 && textW > viewW + 0.5f; }

    @Override protected void dispatchDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        Layout l = text.getLayout();
        float tw = l == null ? 0 : l.getLineWidth(0);
        if (!overflows(tw, w - text.getTotalPaddingLeft() - text.getTotalPaddingRight()) || len <= 0) { super.dispatchDraw(c); return; }
        int sc = c.saveLayer(0, 0, w, h, null);
        super.dispatchDraw(c);
        p.setShader(new LinearGradient(0, 0, len, 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, len, h, p);
        p.setShader(new LinearGradient(w - len, 0, w, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
        c.drawRect(w - len, 0, w, h, p);
        c.restoreToCount(sc);
    }
}
