package com.arman.musicplayer;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Equalizer / effects overlay.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class EqScreen {
    final MainActivity ma; final UiKit kit;

    EqScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // ---------- equalizer ----------
    View buildEq() {
        ScrollView sv = new ScrollView(ma);
        sv.setVerticalScrollBarEnabled(false);
        ma.eqBody = new LinearLayout(ma);
        ma.eqBody.setOrientation(LinearLayout.VERTICAL);
        ma.eqBody.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(16));
        sv.addView(ma.eqBody);
        return sv;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cb = GlassStyle.glass(ma, MainActivity.CARD, 24);   // v15.0 frosted glass when on
        if (MainActivity.EMBER && !(cb instanceof GlassStyle.Glass)) cb.setStroke(kit.dp(1), 0x38FFFFFF);
        c.setBackground(cb);
        c.setPadding(kit.dp(20), kit.dp(16), kit.dp(20), kit.dp(16));
        LinearLayout.LayoutParams p = kit.lp(MainActivity.MP, MainActivity.WC, 0); p.bottomMargin = kit.dp(12);
        c.setLayoutParams(p);
        return c;
    }

    SeekBar slider(int max, int value) {
        SeekBar s = new SeekBar(ma);
        s.setMax(max); s.setProgress(value);
        s.setProgressTintList(ColorStateList.valueOf(MainActivity.ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(MainActivity.ACCENT2));
        s.setProgressBackgroundTintList(ColorStateList.valueOf((MainActivity.TXT & 0x00FFFFFF) | 0x44000000));
        return s;
    }

    void refreshEq() {
        ma.eqBody.removeAllViews();
        PlayerService s = PlayerService.inst;
        if (s == null || s.fx.eq == null) {
            TextView t = kit.text(s == null ? "Start playing a song to use the equalizer." : "Equalizer isn't supported on this device.", Ui.TEXT_LEAD, MainActivity.SUB, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(kit.dp(10), kit.dp(60), kit.dp(10), kit.dp(10));
            ma.eqBody.addView(t);
            return;
        }
        Equalizer eq = s.fx.eq;

        LinearLayout top = card();
        LinearLayout tr = new LinearLayout(ma);
        tr.setGravity(Gravity.CENTER_VERTICAL);
        tr.addView(kit.text("Equalizer", Ui.TEXT_SUBTITLE, MainActivity.TXT, true), kit.lp(0, MainActivity.WC, 1));
        Switch sw = new Switch(ma);
        sw.setChecked(s.getEqOn());
        ma.settingsScreen.tintSwitch(sw);
        sw.setOnCheckedChangeListener((b, on) -> s.setEqEnabled(on));
        tr.addView(sw);
        top.addView(tr);

        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout presets = new LinearLayout(ma);
        presets.setPadding(0, kit.dp(12), 0, 0);
        final android.content.SharedPreferences fxp = ma.getSharedPreferences("fx", MainActivity.MODE_PRIVATE);
        int cur = fxp.getInt("preset", -1);
        try {
            for (short i = 0; i < eq.getNumberOfPresets(); i++) {
                TextView p = kit.pill(eq.getPresetName(i), i == cur);
                p.setTextSize(Ui.TEXT_SMALL);
                p.setBackground(i == cur ? kit.gradient(Ui.PILL) : kit.round(MainActivity.CARD2, Ui.PILL));
                p.setTextColor(i == cur ? MainActivity.ON_ACC : MainActivity.SUB);
                LinearLayout.LayoutParams pl = kit.lp(MainActivity.WC, MainActivity.WC, 0); pl.setMarginEnd(kit.dp(8));
                presets.addView(p, pl);
                final short idx = i;
                p.setOnClickListener(x -> { s.usePreset(idx); fxp.edit().remove("myPreset").apply(); refreshEq(); });
            }
        } catch (Throwable ignored) { AppLog.w("EqScreen/refreshEq", ignored); }
        AmbientPresets.addPresets(ma, presets, eq, ma.eqScreen::refreshEq);   // v14 ambient presets
        hs.addView(presets);
        top.addView(hs);
        ma.eqBody.addView(top);

        LinearLayout bands = card();
        bands.addView(kit.text("Bands", Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        try {
            short[] range = eq.getBandLevelRange();
            int min = range[0], max = range[1];
            for (short b = 0; b < eq.getNumberOfBands(); b++) {
                int hz = eq.getCenterFreq(b) / 1000;
                String label = hz >= 1000 ? (hz / 1000) + " kHz" : hz + " Hz";
                LinearLayout row = new LinearLayout(ma);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, kit.dp(10), 0, 0);
                TextView l = kit.text(label, Ui.TEXT_SMALL, MainActivity.SUB, false);
                row.addView(l, kit.lp(kit.dp(64), MainActivity.WC, 0));
                TextView val = kit.text("", Ui.TEXT_SMALL, MainActivity.TXT, false);
                SeekBar sb = slider(max - min, eq.getBandLevel(b) - min);
                val.setText(String.format(java.util.Locale.US, "%+.1f dB", eq.getBandLevel(b) / 100f));
                final short band = b;
                sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar x, int p, boolean u) {
                        if (!u) return;
                        short lvl = (short) (p + min);
                        s.saveBand(band, lvl);
                        val.setText(String.format(java.util.Locale.US, "%+.1f dB", lvl / 100f));
                    }
                    public void onStartTrackingTouch(SeekBar x) {}
                    public void onStopTrackingTouch(SeekBar x) {}
                });
                row.addView(sb, kit.lp(0, MainActivity.WC, 1));
                val.setGravity(Gravity.END);
                row.addView(val, kit.lp(kit.dp(70), MainActivity.WC, 0));
                bands.addView(row);
            }
        } catch (Throwable ignored) { AppLog.w("EqScreen/refreshEq#2", ignored); }
        ma.eqBody.addView(bands);
        LinearLayout shareCard = card();   // v25.7 genre EQ + share code
        EqShare.fill(ma, s, this::refreshEq, shareCard);
        ma.eqBody.addView(shareCard);

        LinearLayout fx = card();
        fx.addView(kit.text("Effects", Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        fx.addView(effectRow("Bass boost", s.getBassPref(), s::setBass, s.fx.bass != null));
        fx.addView(effectRow("3D surround", s.getVirtPref(), s::setVirt, s.fx.virt != null));
        fx.addView(effectRow("Volume boost", s.getBoostPref(), s::setBoost, s.boost != null));
        fx.addView(effectRow("Balance  L • R", Math.round((PlayerSettings.balance + 1f) * 500), v -> {
            float b = (v - 500) / 500f;
            if (Math.abs(b) < 0.04f) b = 0f;
            PlayerSettings.balance = b;
            fxp.edit().putFloat("balance", b).apply();
            if (PlayerService.inst != null) PlayerService.inst.applyBalance();
        }, true));
        TextView bw = kit.text("Volume boost can distort on loud songs. Keep it low with headphones.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        bw.setPadding(0, kit.dp(6), 0, 0);
        fx.addView(bw);
        ma.eqBody.addView(fx);
        ma.eqBody.addView(MoreUi.reverbRow(ma, s));   // v11.0
    }

    View effectRow(String name, int value, MainActivity.IntSetter setter, boolean supported) {
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, kit.dp(10), 0, 0);
        row.addView(kit.text(name, Ui.TEXT_SMALL, MainActivity.SUB, false), kit.lp(kit.dp(96), MainActivity.WC, 0));
        SeekBar sb = slider(1000, value);
        sb.setEnabled(supported);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int p, boolean u) { if (u) setter.set(p); }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) {}
        });
        row.addView(sb, kit.lp(0, MainActivity.WC, 1));
        return row;
    }
}
