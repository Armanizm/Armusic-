package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.ACCENT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** Ambient EQ presets (Ambient warm, Night soft, Deep drone). (Moved from V14 in v17.9, code unchanged.) */
final class AmbientPresets {
    private AmbientPresets() {}

    // ---------------- 15. ambient EQ presets ----------------
    static final String[] MY_PRESETS = {"Ambient warm", "Night soft", "Deep drone"};
    /** dB by frequency: ≤150 Hz, ≤400 Hz, ≤1.5 kHz, ≤5 kHz, above */
    static final float[][] MY_CURVES = {{3f, 1.5f, 0f, -1f, -2.5f}, {1f, 0f, -1f, -3f, -5f}, {4.5f, 2.5f, -0.5f, -1.5f, -2f}};
    static void addPresets(final MainActivity a, LinearLayout presets, final android.media.audiofx.Equalizer eq, final Runnable refresh) {
        try {
            final int cur = a.getSharedPreferences("fx", Context.MODE_PRIVATE).getInt("myPreset", -1);
            for (int i = 0; i < MY_PRESETS.length; i++) {
                final int idx = i;
                TextView p = a.pill("✦ " + Tr.t(MY_PRESETS[i]), i == cur);
                p.setTextSize(Ui.TEXT_SMALL);
                LinearLayout.LayoutParams pl = a.lp(WC, WC, 0); pl.setMarginEnd(a.dp(8));
                presets.addView(p, pl);
                p.setOnClickListener(x -> {
                    PlayerService s = PlayerService.inst;
                    if (s == null || eq == null) { a.toast("Play something first"); return; }
                    try {
                        short[] range = eq.getBandLevelRange();
                        for (short b = 0; b < eq.getNumberOfBands(); b++) {
                            int hz = eq.getCenterFreq(b) / 1000;
                            int z = hz <= 150 ? 0 : hz <= 400 ? 1 : hz <= 1500 ? 2 : hz <= 5000 ? 3 : 4;
                            int lvl = Math.round(MY_CURVES[idx][z] * 100);   // millibels
                            lvl = Math.max(range[0], Math.min(range[1], lvl));
                            s.saveBand(b, (short) lvl);
                        }
                        s.setEqEnabled(true);
                        a.getSharedPreferences("fx", Context.MODE_PRIVATE).edit().putInt("myPreset", idx).apply();
                        if (refresh != null) refresh.run();
                    } catch (Throwable t) { AppLog.w("myPreset", t); }
                });
            }
        } catch (Throwable t) { AppLog.w("addPresets", t); }
    }
}
