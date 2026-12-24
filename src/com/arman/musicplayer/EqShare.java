package com.arman.musicplayer;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.media.audiofx.Equalizer;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

import static com.arman.musicplayer.MainActivity.WC;

/**
 * v25.7: Equalizer › Share. Your bands as a short code ("ARMEQ1:+3,+1,0,-1,+2;b200") that a friend pastes into
 * their Armusic, plus the genre switch (GenreEq).
 */
final class EqShare {
    private EqShare() {}

    static final String PREFIX = "ARMEQ1:";

    /** Bands in dB (one decimal) and bass boost (0–1000) → code. Pure. */
    static String encode(float[] db, int bass) {
        StringBuilder b = new StringBuilder(PREFIX);
        for (int i = 0; i < db.length; i++) {
            if (i > 0) b.append(',');
            float v = Math.round(db[i] * 10f) / 10f;
            String s = v == Math.round(v) ? String.valueOf(Math.round(v)) : String.format(Locale.US, "%.1f", v);
            if (v > 0) b.append('+');
            b.append(s);
        }
        if (bass > 0) b.append(";b").append(bass);
        return b.toString();
    }

    /** Code → {bands dB…} and bass (or -1), or null when it isn't a code. Pure. */
    static float[] decodeBands(String code) {
        String c = body(code);
        if (c == null) return null;
        String part = c.split(";")[0];
        String[] p = part.split(",");
        if (p.length < 3 || p.length > 31) return null;
        float[] out = new float[p.length];
        try {
            for (int i = 0; i < p.length; i++) {
                out[i] = Float.parseFloat(p[i].trim().replace("+", ""));
                if (Float.isNaN(out[i]) || Math.abs(out[i]) > 24) return null;
            }
        } catch (NumberFormatException e) { return null; }
        return out;
    }

    static int decodeBass(String code) {
        String c = body(code);
        if (c == null) return -1;
        for (String s : c.split(";")) if (s.startsWith("b")) {
            try { int v = Integer.parseInt(s.substring(1).trim()); return v >= 0 && v <= 1000 ? v : -1; } catch (NumberFormatException e) { return -1; }
        }
        return 0;
    }

    static String body(String code) {
        if (code == null) return null;
        int i = code.indexOf(PREFIX);
        if (i < 0) return null;
        String s = code.substring(i + PREFIX.length()).trim();
        int sp = s.indexOf(' ');
        if (sp > 0) s = s.substring(0, sp);
        int nl = s.indexOf('\n');
        if (nl > 0) s = s.substring(0, nl);
        return s;
    }

    /** [src] bands spread onto [n] bands by position. Pure. */
    static float[] resample(float[] src, int n) {
        float[] out = new float[n];
        if (n == src.length) { System.arraycopy(src, 0, out, 0, n); return out; }
        for (int i = 0; i < n; i++) {
            double x = n == 1 ? 0 : (double) i * (src.length - 1) / (n - 1);
            int a = (int) Math.floor(x), b = Math.min(src.length - 1, a + 1);
            out[i] = (float) (src[a] + (src[b] - src[a]) * (x - a));
        }
        return out;
    }

    static void fill(final MainActivity a, final PlayerService s, final Runnable refresh, final LinearLayout c) {
        LinearLayout gr = new LinearLayout(a);
        gr.setGravity(Gravity.CENTER_VERTICAL);
        gr.addView(a.text("Match the genre", Ui.TEXT_LEAD, MainActivity.TXT, true), a.lp(0, WC, 1));
        Switch sw = new Switch(a);
        sw.setChecked(a.getSharedPreferences("fx", Context.MODE_PRIVATE).getBoolean("genreEq", false));
        a.settingsScreen.tintSwitch(sw);
        sw.setOnCheckedChangeListener((b, on) -> {
            a.getSharedPreferences("fx", Context.MODE_PRIVATE).edit().putBoolean("genreEq", on).apply();
            s.applyGenreEq(PlayerService.current());
            refresh.run();
        });
        gr.addView(sw);
        c.addView(gr);
        c.addView(a.text("A light curve on top of yours, picked from the song's genre tag.", Ui.TEXT_SMALL, MainActivity.SUB, false));

        LinearLayout pills = new LinearLayout(a);
        pills.setPadding(0, a.dp(12), 0, 0);
        TextView share = a.pill("Share EQ code", false); share.setTextSize(Ui.TEXT_SMALL);
        TextView paste = a.pill("Paste EQ code", false); paste.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams pl = a.lp(WC, WC, 0); pl.setMarginEnd(a.dp(8));
        pills.addView(share, pl); pills.addView(paste, a.lp(WC, WC, 0));
        c.addView(pills);
        share.setOnClickListener(x -> share(a, s));
        paste.setOnClickListener(x -> paste(a, s, refresh));
    }

    static void share(MainActivity a, PlayerService s) {
        try {
            Equalizer eq = s.fx.eq;
            if (eq == null) return;
            android.content.SharedPreferences p = a.getSharedPreferences("fx", Context.MODE_PRIVATE);
            short n = eq.getNumberOfBands();
            float[] db = new float[n];
            for (short b = 0; b < n; b++) db[b] = p.getInt("band" + b, eq.getBandLevel(b)) / 100f;
            String code = encode(db, s.getBassPref());
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Armusic EQ", code));
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, Tr.t("My Armusic equalizer:") + " " + code);
            a.startActivity(Intent.createChooser(i, Tr.t("Share EQ code")));
        } catch (Throwable t) { AppLog.w("EqShare/share", t); a.toast(Tr.t("Couldn't share the code")); }
    }

    static void paste(final MainActivity a, final PlayerService s, final Runnable refresh) {
        final EditText in = new EditText(a);
        in.setSingleLine(false);
        in.setHint("ARMEQ1:…");
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm == null ? null : cm.getPrimaryClip();
            CharSequence t = cd != null && cd.getItemCount() > 0 ? cd.getItemAt(0).getText() : null;
            if (t != null && t.toString().contains(PREFIX)) in.setText(t);
        } catch (Throwable ignored) { /* clipboard may be blocked in the background */ }
        LinearLayout box = new LinearLayout(a);
        box.setPadding(a.dp(20), a.dp(8), a.dp(20), 0);
        box.addView(in, a.lp(MainActivity.MP, WC, 1));
        a.new SBuilder(a).setTitle(Tr.t("Paste EQ code")).setView(box)
                .setPositiveButton(Tr.t("Use it"), (d, w) -> {
                    String code = in.getText().toString();
                    float[] db = decodeBands(code);
                    if (db == null || s.fx.eq == null) { a.toast(Tr.t("That isn't an Armusic EQ code")); return; }
                    try {
                        Equalizer eq = s.fx.eq;
                        short[] r = eq.getBandLevelRange();
                        float[] fit = resample(db, eq.getNumberOfBands());
                        for (short b = 0; b < fit.length; b++)
                            s.saveBand(b, (short) Math.max(r[0], Math.min(r[1], Math.round(fit[b] * 100))));
                        int bass = decodeBass(code);
                        if (bass >= 0 && s.fx.bass != null) s.setBass(bass);
                        a.toast(Tr.t("Equalizer updated"));
                        refresh.run();
                    } catch (Throwable t) { AppLog.w("EqShare/paste", t); }
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }
}
