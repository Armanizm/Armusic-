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

/** Settings › System › Phone check: a list of what may stop music on this phone, with fixes. (Moved from V12 in v17.9, code unchanged.) */
final class PhoneCheck {
    private PhoneCheck() {}

    // ---------------- 2. phone check ----------------
    static void phoneCheck(final MainActivity a) {
        try {
            final LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(8));
            ScrollView sv = new ScrollView(a);
            sv.addView(col);
            final android.app.AlertDialog d = a.new SBuilder(a).setTitle(Tr.t("Phone check")).setView(sv).setPositiveButton(Tr.t("Done"), null).create();

            boolean mic = a.has(Manifest.permission.RECORD_AUDIO);
            row(a, col, mic, "Microphone", mic ? "The visualizer follows the real music" : "Needed for a visualizer that follows the music and for Identify",
                    () -> a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 77));
            if (Build.VERSION.SDK_INT >= 33) {
                boolean n = a.has(Manifest.permission.POST_NOTIFICATIONS);
                row(a, col, n, "Notifications", n ? "Player controls show in the notification" : "Without it, Android may stop music in the background",
                        () -> a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 78));
                boolean au = a.has(Manifest.permission.READ_MEDIA_AUDIO);
                row(a, col, au, "Music on your phone", au ? "Armusic can see your songs" : "Needed to show the songs on your phone",
                        () -> a.requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO}, 79));
            }
            PowerManager pm = (PowerManager) a.getSystemService(Context.POWER_SERVICE);
            boolean bat = pm != null && pm.isIgnoringBatteryOptimizations(a.getPackageName());
            row(a, col, bat, "Battery optimisation", bat ? "Android won't stop playback to save battery" :
                    "The most common reason music stops with the screen off",
                    // v23.5: the direct "allow" dialog needs a permission Armusic doesn't (and for Play shouldn't) hold, so on
                    // most phones the tap did nothing. Open Android's battery list instead; app info if that screen is missing.
                    () -> { try { a.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                                a.toast("Find Armusic and choose Don't optimise"); }
                            catch (Throwable t) { try { a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + a.getPackageName()))); } catch (Throwable t2) { AppLog.w("battery settings", t2); } } });
            String man = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
            if (man.contains("xiaomi") || man.contains("redmi") || man.contains("poco")) {
                row(a, col, null, "Xiaomi autostart", "On HyperOS, turn on Autostart for Armusic and set Battery saver to No restrictions",
                        () -> {
                            try {
                                Intent i = new Intent();
                                i.setComponent(new android.content.ComponentName("com.miui.securitycenter",
                                        "com.miui.permcenter.autostart.AutoStartManagementActivity"));
                                a.startActivity(i);
                            } catch (Throwable t) {
                                a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + a.getPackageName())));
                            }
                        });
            }
            final TextView net = a.text(Tr.t("Online sources: checking..."), Ui.TEXT_BODY, SUB, false);
            net.setPadding(0, a.dp(12), 0, a.dp(4));
            col.addView(net);
            AppExecutors.bg().execute(() -> {
                String[][] hosts = {{"Audius", "https://api.audius.co"}, {"Jamendo", "https://api.openverse.org/v1/"}, {"SomaFM",
                        "https://somafm.com/channels.json"}, {"Radio Browser", "https://de1.api.radio-browser.info/json/stats"}};
                final StringBuilder sb = new StringBuilder();
                for (String[] h : hosts) {
                    boolean ok = false;
                    try {
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(h[1]).openConnection();
                        c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setRequestProperty("User-Agent", "Armusic");
                        ok = c.getResponseCode() < 500; c.disconnect();
                    } catch (Throwable t) { AppLog.w("phoneCheck " + h[0], t); }
                    sb.append(ok ? "✓ " : "✗ ").append(h[0]).append("\n");
                }
                a.ui.post(() -> net.setText(sb.toString().trim()));
            });
            d.show();
        } catch (Throwable t) { AppLog.w("phoneCheck", t); a.toast("Couldn't open the phone check"); }
    }

    static void row(final MainActivity a, LinearLayout col, Boolean ok, String title, String sub, final Runnable fix) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, a.dp(8), 0, a.dp(8));
        TextView mark = a.text(ok == null ? "•" : ok ? "✓" : "!", Ui.TEXT_SUBTITLE, ok == null ? SUB : ok ? 0xFF4CD964 : 0xFFFF9F0A, true);
        mark.setPadding(0, 0, a.dp(12), 0);
        r.addView(mark);
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(a.text(title, Ui.TEXT_LEAD, TXT, true));
        tx.addView(a.text(sub, Ui.TEXT_SMALL, SUB, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, WC, 1));
        if (ok == null || !ok) {
            TextView b = a.pill(Tr.t("Fix"), true);
            b.setOnClickListener(v -> { try { fix.run(); } catch (Throwable t) { AppLog.w("phoneCheck fix", t);
                    a.toast("Open Android settings for Armusic"); } });
            r.addView(b);
        }
        col.addView(r);
    }
}
