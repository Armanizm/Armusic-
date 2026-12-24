package com.arman.musicplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** Safe mode after crash-looping launches, and the battery-saver check. (Moved from V12 in v17.9, code unchanged.) */
final class SafeMode {
    private SafeMode() {}

    // ---------------- 1. safe mode ----------------
    /** Call early in onCreate. Two launches in a row that died within 8 s turn heavy effects off. */
    @android.annotation.SuppressLint("ApplySharedPref")   // v18.0: commit() on purpose: the flag must be on disk before a crash
    static void bootCheck(final MainActivity a) {
        try {
            SharedPreferences p = a.getSharedPreferences("boot", Context.MODE_PRIVATE);
            int bad = p.getBoolean("booting", false) ? p.getInt("bad", 0) + 1 : 0;
            p.edit().putBoolean("booting", true).putInt("bad", bad).commit();
            a.ui.postDelayed(() -> p.edit().putBoolean("booting", false).putInt("bad", 0).apply(), 8000);
            if (bad >= 2) {
                a.prefs.edit().putBoolean("bgVis", false).putBoolean("visCycle", false).apply();
                a.getSharedPreferences("fx", Context.MODE_PRIVATE).edit().putInt("reverb", 0).apply();
                p.edit().putInt("bad", 0).apply();
                a.ui.postDelayed(() -> {
                    try {
                        String last = a.getSharedPreferences("crash", Context.MODE_PRIVATE).getString("last", "");
                        a.new SBuilder(a).setTitle(Tr.t("Safe mode"))
                                .setMessage(Tr.t("Armusic closed twice while starting, so the visualizer background and reverb are off. You can turn them back on in Settings.")
                                        + (last.isEmpty() ? "" : "\n\n" + last.substring(0, Math.min(600, last.length()))))
                                .setPositiveButton("OK", null).show();
                    } catch (Throwable t) { AppLog.w("safe mode dialog", t); }
                }, 600);
            }
        } catch (Throwable t) { AppLog.w("bootCheck", t); }
    }

    // ---------------- 4. battery saver ----------------
    static boolean powerSave(Context c) {
        try { PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE); return pm != null && pm.isPowerSaveMode(); }
        catch (Throwable t) { return false; }
    }
}
