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
import android.widget.CheckBox;
import java.util.LinkedHashSet;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;
import static com.arman.musicplayer.MainActivity.ACCENT;

/** Settings rows and Library tiles for the extra features (mood journey, week recap, nightstand, phone check, ...). (Moved from V12 and V14 in v17.9, code unchanged.) */
final class ExtraFeatures {
    private ExtraFeatures() {}

    // ---------------- settings ----------------
    static void settings(final MainActivity a, final SetUi S) {   // v15.1: rows go to their category pages
        try {
            final SharedPreferences prefs = a.prefs;
            S.put("eqPerOutput", a.switchRow("EQ for each output", "Headphones, Bluetooth and the speaker each keep their own equalizer",
                    prefs.getBoolean("eqPerOutput", true), on -> prefs.edit().putBoolean("eqPerOutput", on).apply()));
            S.put("resumeLong", a.switchRow("Resume long tracks", "Songs over 20 minutes continue where you left them",
                    prefs.getBoolean("resumeLong", true), on -> prefs.edit().putBoolean("resumeLong", on).apply()));
            S.put("radioFull", a.switchRow("Radio songs: find the full version",
                    "A song you save from the radio is looked up on Audius and Jamendo and added to “From radio”",
                    prefs.getBoolean("radioFull", true), on -> prefs.edit().putBoolean("radioFull", on).apply()));
            final TextView chk = a.pill(Tr.t("Phone check"), false);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(WC, WC); cl.setMargins(0, a.dp(10), a.dp(8), a.dp(4));
            final LinearLayout diagRow = new LinearLayout(a);
            android.widget.HorizontalScrollView dhs = new android.widget.HorizontalScrollView(a);
            dhs.setHorizontalScrollBarEnabled(false);
            dhs.addView(diagRow);
            diagRow.addView(chk, cl);
            S.put("phoneTools", dhs);
            chk.setOnClickListener(x -> PhoneCheck.phoneCheck(a));
            ExtraFeatures.settings(a, S, diagRow);   // v14
        } catch (Throwable t) { AppLog.w("ExtraFeatures.settings", t); }
    }

    /** Library tiles added in v12. */
    static final String[] TILES = {"Mood journey", "Your week", "Nightstand", "Phone check"};
    static void tile(MainActivity a, int i) {
        if (i == 0) MoodJourney.moodJourney(a); else if (i == 1) WeekRecap.weekRecap(a); else if (i == 2) Nightstand.nightstand(a);
                else PhoneCheck.phoneCheck(a);
    }

    // ---------------- settings ----------------
    static void settings(final MainActivity a, final SetUi S, final LinearLayout diagRow) {   // v15.1: rows go to their category pages
        try {
            final SharedPreferences prefs = a.prefs;
            S.put("soundLearns", a.switchRow("“Your sound” learns", "Searches follow the styles you actually play, not a fixed list",
                    prefs.getBoolean("soundLearns", true), on -> prefs.edit().putBoolean("soundLearns", on).apply()));
            S.put("sleepNudge", a.switchRow("Late-night fade suggestion",
                    "After 11 pm, long calm pieces offer a 30 minute fade out, once a night",
                    prefs.getBoolean("sleepNudge", true), on -> prefs.edit().putBoolean("sleepNudge", on).apply()));
            S.put("dlWifi", a.switchRow("Downloads wait for Wi‑Fi", "On mobile data, downloads queue up and start on Wi‑Fi",
                    prefs.getBoolean("dlWifi", false), on -> prefs.edit().putBoolean("dlWifi", on).apply()));
            TextView t1 = a.pill(Tr.t("Phone test"), false), t3 = a.pill(Tr.t("Your name"), false);
            t3.setOnClickListener(x -> {   // v14.1: each person sets their own name for the greeting
                final SharedPreferences ui = a.getSharedPreferences("ui", Context.MODE_PRIVATE);
                final android.widget.EditText et = new android.widget.EditText(a);
                et.setSingleLine(true);
                et.setText(ui.getString("userName", ""));
                et.setHint(Tr.t("Leave empty for no name"));
                a.new SBuilder(a).setTitle(Tr.t("Name in the greeting")).setView(et)
                        .setPositiveButton(Tr.t("Save"), (d, w) -> {
                            String n = et.getText().toString().trim();
                            if (n.length() > 24) n = n.substring(0, 24);
                            ui.edit().putString("userName", n).apply();
                            a.toast("Saved");
                        })
                        .setNegativeButton(Tr.t("Cancel"), null).show();
            });
            // v15.1: "Report a problem" dropped here; the same error report opens from Diagnostics
            LinearLayout.LayoutParams l3 = a.lp(WC, WC, 0); l3.setMargins(0, a.dp(10), 0, a.dp(4));
            LinearLayout ng = S.group("userName");   // v20.3: under Show / hide sections
            ng.addView(a.text(Tr.t("Name in the greeting"), Ui.TEXT_LEAD, TXT, false));
            ng.addView(t3, l3);
            LinearLayout.LayoutParams l1 = a.lp(WC, WC, 0); l1.setMargins(0, a.dp(10), a.dp(8), a.dp(4));
            diagRow.addView(t1, l1);
            t1.setOnClickListener(x -> TestChecklist.openChecklist(a));
        } catch (Throwable t) { AppLog.w("ExtraFeatures.settings", t); }
    }
}
