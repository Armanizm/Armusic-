package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * v17.3: app typeface. Vazirmatn UI (OFL 1.1, Saber Rastikerdar; licence in assets/fonts/Vazirmatn-OFL.txt),
 * subset to Latin + Persian/Arabic, Regular / Medium / Bold. Settings › Interface › Font: Vazirmatn (default) or the
 * phone's font (pref {@link #PREF}, applied on recreate). Glyphs the subset lacks (emoji, ✕, ♪, other scripts)
 * fall back to the system fonts as usual.
 */
final class Fonts {
    private Fonts() { }

    static final String PREF = "fontChoice";
    static final String VAZIR = "vazir";
    static final String SYSTEM = "system";

    private static Typeface regular, medium, bold;
    private static Boolean on;
    /** Every typeface this class handed out (plus italic variants), so a view is never adopted twice. */
    private static final Map<Typeface, Boolean> OURS = Collections.synchronizedMap(new WeakHashMap<>());

    /** True when Vazirmatn is chosen (default) and loaded. Cached until {@link #reset}. */
    static boolean on(Context c) {
        if (on == null) {
            boolean want = true;
            try { want = !SYSTEM.equals(c.getSharedPreferences("ui", Context.MODE_PRIVATE).getString(PREF, VAZIR)); }
            catch (Throwable ignored) { L.d("Fonts/on", ignored); }
            if (want) {
                try {
                    android.content.res.AssetManager am = c.getApplicationContext().getAssets();
                    regular = Typeface.createFromAsset(am, "fonts/Vazirmatn-Regular.ttf");
                    medium = Typeface.createFromAsset(am, "fonts/Vazirmatn-Medium.ttf");
                    bold = Typeface.createFromAsset(am, "fonts/Vazirmatn-Bold.ttf");
                    OURS.put(regular, true); OURS.put(medium, true); OURS.put(bold, true);
                } catch (Throwable t) { AppLog.w("fonts", t); want = false; }
            }
            on = want;
        }
        return on;
    }

    /** Called when the setting changes; the activity is recreated right after. */
    static void reset() { on = null; }

    /** Typeface for a weight from {@link Ui} (W_REGULAR / W_MEDIUM / W_BOLD); null means "use the system font". */
    static Typeface get(Context c, int weight) {
        if (!on(c)) return null;
        return weight >= Ui.W_BOLD ? bold : weight >= Ui.W_MEDIUM ? medium : regular;
    }

    /**
     * Give one TextView the app font at the weight it already asks for (bold / medium / regular, italic kept).
     * Monospace (logs) and views already adopted are left alone. Vazirmatn's own line metrics are used
     * (includeFontPadding off), so rows don't grow by the extra glyph-box padding.
     */
    static void adopt(TextView t) {
        if (t == null) return;
        Typeface cur = t.getTypeface();
        if (cur != null && OURS.containsKey(cur)) return;
        if (!on(t.getContext())) return;
        if (cur != null && (cur.equals(Typeface.MONOSPACE) || cur.equals(Typeface.create("monospace", Typeface.NORMAL)))) return;
        int w = Ui.W_REGULAR;
        boolean italic = false;
        if (cur != null) {
            italic = cur.isItalic();
            if (cur.isBold()) w = Ui.W_BOLD;
            else if (android.os.Build.VERSION.SDK_INT >= 28 && cur.getWeight() >= 600) w = Ui.W_BOLD;
            else if (android.os.Build.VERSION.SDK_INT >= 28 && cur.getWeight() >= 500) w = Ui.W_MEDIUM;
            else if (cur.equals(Typeface.create("sans-serif-medium", Typeface.NORMAL))) w = Ui.W_MEDIUM;
        }
        Typeface tf = get(t.getContext(), w);
        if (tf == null) return;
        if (italic) { tf = Typeface.create(tf, Typeface.ITALIC); OURS.put(tf, true); }
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
    }

    /** Set a weight on a TextView: Vazirmatn when on, otherwise the system sans-serif the app always used. */
    static void weight(TextView t, int weight) {
        Typeface tf = get(t.getContext(), weight);
        if (tf != null) { t.setTypeface(tf); t.setIncludeFontPadding(false); return; }
        if (weight >= Ui.W_BOLD) t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        else if (weight >= Ui.W_MEDIUM) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        else t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }
}
