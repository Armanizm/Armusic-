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

/** Glass cards: frosted card drawable, lift shadow, blur behind dialogs. (Moved from V15 in v17.9, code unchanged.) */
final class GlassStyle {
    private GlassStyle() {}

    // =====================================================================
    // 1. Glass cards
    // =====================================================================

    static boolean glassOn(MainActivity a) { return pref(a, "glass", true); }

    /** Frosted card: see-through fill, a thin light edge that fades across the card, a soft sheen on top. */
    static final class Glass extends GradientDrawable {
        final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rf = new RectF();
        final Path path = new Path();
        final float r, sw;
        final boolean light, topOnly;
        float shadowAlpha = 0f;

        Glass(int fill, float rPx, float strokePx, boolean light, boolean topOnly) {
            this.r = rPx; this.sw = strokePx; this.light = light; this.topOnly = topOnly;
            setColor(fill);
            if (topOnly) setCornerRadii(new float[]{rPx, rPx, rPx, rPx, 0, 0, 0, 0});
            else setCornerRadius(rPx);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(strokePx);
        }

        @Override protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            if (b.isEmpty()) return;
            edge.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{light ? 0xCCFFFFFF : 0x66FFFFFF, light ? 0x33FFFFFF : 0x12FFFFFF, light ? 0x66FFFFFF : 0x2EFFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, b.top, 0, b.top + b.height() * 0.55f,
                    light ? 0x40FFFFFF : 0x17FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            rf.set(b);
            rf.inset(sw / 2f, sw / 2f);
            path.reset();
            if (topOnly) path.addRoundRect(rf, new float[]{r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            else path.addRoundRect(rf, r, r, Path.Direction.CW);
        }

        @Override public void draw(Canvas c) {
            super.draw(c);
            if (getBounds().isEmpty()) return;
            c.drawPath(path, sheen);
            c.drawPath(path, edge);
        }

        @Override public void getOutline(Outline o) {
            super.getOutline(o);
            o.setAlpha(shadowAlpha);
        }
    }

    static int glassFill(int color) {
        return (color & 0x00FFFFFF) | (MainActivity.LIGHT ? 0xD2000000 : 0xB4000000);
    }

    /** A glass background when the switch is on, otherwise the app's usual solid rounded card. */
    static GradientDrawable glass(MainActivity a, int color, float radiusDp) {
        if (!glassOn(a)) return a.round(color, radiusDp);
        return new Glass(glassFill(color), a.dp(radiusDp), Math.max(1f, a.dp(1)), MainActivity.LIGHT, false);
    }

    static GradientDrawable glassTop(MainActivity a, int color, float radiusDp) {
        return new Glass(glassFill(color), a.dp(radiusDp), Math.max(1f, a.dp(1)), MainActivity.LIGHT, true);
    }

    /** Raised glass (mini player, nav island): a soft shadow under the see-through card. */
    static void lift(MainActivity a, View v, float elevDp) {
        Drawable d = v.getBackground();
        if (d instanceof Glass) ((Glass) d).shadowAlpha = 0.28f;
        v.setElevation(a.dp(elevDp));
    }

    /** Android 12+: frost everything behind a dialog or sheet window. Older phones keep the plain dim. */
    static void blurBehind(MainActivity a, android.view.Window w) {
        if (w == null || Build.VERSION.SDK_INT < 31 || !glassOn(a) || calm(a)) return;
        try {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(a.dp(22));
            w.setAttributes(lp);
        } catch (Throwable t) { AppLog.w("blurBehind", t); }
    }
}
