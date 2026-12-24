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

/** Phone test checklist and the shareable report. (Moved from V14 in v17.9, code unchanged.) */
final class TestChecklist {
    private TestChecklist() {}

    // ---------------- 5. phone test checklist ----------------
    static final String[] TESTS = {
            "Play a song from the library, pause, next, previous",
            "Lock the screen: music keeps playing for 10 minutes",
            "Notification and lock screen buttons work",
            "Bluetooth or headphones: unplug pauses, buttons work",
            "Online: Your sound and Deep listening load and play",
            "Radio: a station plays and its song titles show",
            "Visualizer and background visualizer move with the music",
            "Song recognition finds a song playing nearby",
            "Download a song and find it in the library",
            "Turn the internet off: the offline card shows and saved songs play"};

    static void openChecklist(final MainActivity a) {
        try {
            LinearLayout col = MoreUi.overlayPage(a, Tr.t("Phone test"));
            final SharedPreferences p = a.getSharedPreferences("testlist", Context.MODE_PRIVATE);
            ScrollView sv = new ScrollView(a);
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            sv.addView(body);
            col.addView(sv, a.lp(MP, 0, 1));
            TextView intro = a.text(Tr.t("Try each one. Tick what works, untick what doesn't, then share the result."), Ui.TEXT_SMALL, SUB, false);
            intro.setPadding(0, 0, 0, a.dp(10));
            body.addView(intro);
            for (int i = 0; i < TESTS.length; i++) {
                final String k = "t" + i;
                LinearLayout r = new LinearLayout(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, a.dp(6), 0, a.dp(6));
                final TextView st = a.text(mark(p.getInt(k, 0)), Ui.TEXT_SUBTITLE, TXT, true);
                st.setGravity(Gravity.CENTER);
                r.addView(st, a.lp(a.dp(36), WC, 0));
                TextView tx = a.text((i + 1) + ". " + Tr.t(TESTS[i]), Ui.TEXT_BODY, TXT, false);
                r.addView(tx, a.lp(0, WC, 1));
                r.setOnClickListener(x -> {   // tap: untested → works → broken → untested
                    int v = (p.getInt(k, 0) + 1) % 3;
                    p.edit().putInt(k, v).apply();
                    st.setText(mark(v));
                });
                body.addView(r);
            }
            LinearLayout btns = new LinearLayout(a);
            btns.setPadding(0, a.dp(12), 0, 0);
            TextView sh = a.pill(Tr.t("Share result"), true), rs = a.pill(Tr.t("Reset"), false);
            for (TextView b : new TextView[]{sh, rs}) { LinearLayout.LayoutParams l = a.lp(WC, WC, 0); l.setMarginEnd(a.dp(8)); btns.addView(b, l); }
            body.addView(btns);
            sh.setOnClickListener(x -> {
                try {
                    android.content.Intent in = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, report(a));
                    a.startActivity(android.content.Intent.createChooser(in, Tr.t("Share result")));
                } catch (Throwable t) { a.toast("No app can share this"); }
            });
            rs.setOnClickListener(x -> { p.edit().clear().apply(); openChecklist(a); });
        } catch (Throwable t) { AppLog.w("openChecklist", t); }
    }
    static String mark(int v) { return v == 1 ? "✅" : v == 2 ? "❌" : "◻️"; }

    /** Checklist results plus the error log, in one text he can send. */
    static String report(MainActivity a) {
        StringBuilder b = new StringBuilder();
        b.append("Armusic ").append(a.appVersion()).append(" • Android ").append(android.os.Build.VERSION.RELEASE)
                .append(" • ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append("\n\n");
        SharedPreferences p = a.getSharedPreferences("testlist", Context.MODE_PRIVATE);
        for (int i = 0; i < TESTS.length; i++) b.append(mark(p.getInt("t" + i, 0))).append(" ").append(i + 1).append(". ").append(TESTS[i]).append("\n");
        String log = "";
        try { log = AppLog.text(a); } catch (Throwable ignored) { L.d("TestChecklist/report", ignored); }
        b.append("\n--- log ---\n").append(log.isEmpty() ? "(empty)" : log);
        return b.toString();
    }
}
