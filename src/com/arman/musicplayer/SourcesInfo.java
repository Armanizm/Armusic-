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

/** Where the music in Online comes from: info card, dialog and link. (Moved from V14 in v17.9, code unchanged.) */
final class SourcesInfo {
    private SourcesInfo() {}

    // ---------------- v14.5: where the music comes from ----------------
    static final String SRC_TEXT = "Everything in Online comes from free and legal sources: Audius, Jamendo, Internet Archive and ccMixter (artists share these songs themselves), public radio stations and podcasts. Deezer gives official 30-second previews. Big-label hits are often missing, so if you can't find a song, use \"Full song in…\" or \"Find on YouTube\" in the song's menu to open it in another app.";
    static void sourcesCard(final MainActivity a, final LinearLayout col) {
        try {
            if (a.prefs.getBoolean("srcSeen", false)) return;
            final LinearLayout c = a.card();
            LinearLayout.LayoutParams cl = a.lp(MP, WC, 0);
            cl.setMargins(a.dp(16), a.dp(8), a.dp(16), a.dp(4));
            c.setLayoutParams(cl);
            c.addView(a.text(Tr.t("Free and legal music"), Ui.TEXT_SUBTITLE, TXT, true));
            TextView s = a.text(Tr.t(SRC_TEXT), Ui.TEXT_SMALL, SUB, false);
            s.setPadding(0, a.dp(4), 0, a.dp(8));
            c.addView(s);
            TextView ok = a.pill(Tr.t("Got it"), true);
            ok.setTextSize(Ui.TEXT_SMALL);
            LinearLayout r = new LinearLayout(a); r.addView(ok); c.addView(r);
            ok.setOnClickListener(x -> { a.prefs.edit().putBoolean("srcSeen", true).apply(); col.removeView(c); });
            col.addView(c);
        } catch (Throwable t) { AppLog.w("sourcesCard", t); }
    }
    static void sourcesInfo(MainActivity a) {
        try { a.new SBuilder(a).setTitle(Tr.t("Free and legal music")).setMessage(Tr.t(SRC_TEXT)).setPositiveButton(Tr.t("Got it"), null).show(); }
        catch (Throwable t) { AppLog.w("sourcesInfo", t); }
    }
    /** a small tappable line, for the bottom of search results and the Online home */
    static TextView sourcesLink(final MainActivity a) {
        TextView t = a.text("ⓘ " + Tr.t("Can't find a song? Where the music comes from"), Ui.TEXT_SMALL, ACCENT, false);
        t.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        t.setOnClickListener(x -> sourcesInfo(a));
        return t;
    }
}
