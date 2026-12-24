package com.arman.musicplayer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v20.2 "Structure": the small view kit (dp, pills, icons, text, rounded backgrounds) and the screen's main-thread
 * handler, moved out of MainActivity. Screen helpers hold their own {@code kit} reference instead of reaching
 * through {@code ma.} for every view they build. Behaviour is the same code as before, moved: colours still come
 * from the current theme statics in MainActivity, and {@link #ui} is the very Handler MainActivity.ui points at,
 * so removeCallbacks / removeCallbacksAndMessages keep their old meaning.
 */
final class UiKit {
    final Context ctx;
    /** The screen's main-thread handler (MainActivity.ui is this same object). */
    final Handler ui = new Handler(Looper.getMainLooper());

    UiKit(Context ctx) { this.ctx = ctx; }

    int dp(float v) { return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        return g;
    }

    GradientDrawable gradient(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.BL_TR,
                new int[]{MainActivity.ACCENT, MainActivity.ACCENT2});
        g.setCornerRadius(dp(radius));
        return g;
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(Tr.t(s)); t.setTextSize(sp); t.setTextColor(color);
        Fonts.weight(t, bold ? Ui.W_BOLD : Ui.W_REGULAR);   // v17.3: Vazirmatn (or the phone's sans-serif)
        return t;
    }

    TextView pill(String s, boolean active) {
        TextView t = text(s, Ui.TEXT_BODY, active ? MainActivity.ON_ACC : MainActivity.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setBackground(active ? gradient(Ui.PILL) : round(MainActivity.CARD, Ui.PILL));
        return t;
    }

    /** v20.7: pills and other fixed-height controls follow the phone's font size only up to {@code max}
     *  (1.15 = Samsung's first step above default), so a large system font can't crowd a control row. */
    void capFontScale(TextView t, float max) {
        if (t == null) return;
        android.content.res.Resources r = ctx.getResources();
        float fs = r.getConfiguration().fontScale;
        if (fs <= max) return;
        float sp = t.getTextSize() / (r.getDisplayMetrics().density * fs);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sp * max);
    }

    void setPill(TextView t, boolean active) {
        t.setTextColor(active ? MainActivity.ON_ACC : MainActivity.SUB);
        if (!active && GlassDeck.inGlass(t)) {   // v15.3: on the glass panel the idle pills are clear too
            GradientDrawable g = round((MainActivity.CARD & 0x00FFFFFF) | (MainActivity.LIGHT ? 0x8C000000 : 0x73000000), Ui.PILL);
            g.setStroke(Math.max(1, dp(0.75f)), MainActivity.LIGHT ? 0x1F000000 : 0x24FFFFFF);
            t.setBackground(g);
        } else t.setBackground(active ? gradient(Ui.PILL) : round(MainActivity.CARD, Ui.PILL));
    }

    ImageView icon(int res, int sizeDp, int tint) {
        ImageView i = new ImageView(ctx);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(tint));
        i.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        String cd = MoreUi.desc(res);   // v11.0 accessibility: icon-only buttons get a spoken name
        if (cd != null) i.setContentDescription(Tr.t(cd));
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return i;
    }

    ImageView art(float radius) {
        ImageView i = new ArtView(ctx);   // v22.3: a cover change no longer re-lays out the list
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setBackground(round(MainActivity.CARD2, radius));
        i.setClipToOutline(true);
        i.setImageResource(R.drawable.art_placeholder);
        return i;
    }

    EditText input(String hint) {
        EditText e = new EditText(ctx);
        e.setHint(Tr.t(hint)); e.setHintTextColor(MainActivity.SUB); e.setTextColor(MainActivity.TXT); e.setTextSize(Ui.TEXT_LEAD);
        e.setSingleLine(true);
        e.setBackground(round(MainActivity.CARD, Ui.MEDIUM));
        e.setPadding(dp(20), dp(12), dp(20), dp(12));
        return e;
    }

    LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
}
