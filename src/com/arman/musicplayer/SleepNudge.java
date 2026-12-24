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

/** Late-night sleep timer nudge. (Moved from V14 in v17.9, code unchanged.) */
final class SleepNudge {
    private SleepNudge() {}

    // ---------------- 14. sleep nudge ----------------
    static void sleepNudge(final MainActivity a, PlayerService.Track t, boolean playing) {
        try {
            if (!playing || t == null || t.live || PlayerSettings.sleepAt > 0 || PlayerSettings.sleepEndOfSong) return;
            if (!a.prefs.getBoolean("sleepNudge", true) || a.isFinishing()) return;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            int h = cal.get(java.util.Calendar.HOUR_OF_DAY);
            if (h < 23 && h >= 4) return;
            boolean calm = t.duration >= 20 * 60000L || (t.desc != null && t.desc.toLowerCase(java.util.Locale.ROOT).matches(".*(sleep|ambient|drone|meditat).*"));
            if (!calm) return;
            cal.add(java.util.Calendar.HOUR_OF_DAY, -6);   // one nudge per night, the night counted from 6 pm
            String night = cal.get(java.util.Calendar.YEAR) + "-" + cal.get(java.util.Calendar.DAY_OF_YEAR);
            if (night.equals(a.prefs.getString("sleepNudgeDay", ""))) return;
            a.prefs.edit().putString("sleepNudgeDay", night).apply();
            a.new SBuilder(a).setTitle(Tr.t("It's late"))
                    .setMessage(Tr.t("Let the music fade out by itself in 30 minutes?"))
                    .setPositiveButton(Tr.t("Fade in 30 min"), (d, w) -> {
                        PlayerSettings.sleepAt = System.currentTimeMillis() + 30 * 60000L;
                        a.updateSleepLabel();
                        a.toast("Music fades out in 30 min");
                    })
                    .setNegativeButton(Tr.t("Not tonight"), null).show();
        } catch (Throwable x) { AppLog.w("sleepNudge", x); }
    }
}
