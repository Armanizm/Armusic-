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

/** Mood journey: a queue that moves from one mood to another (phone songs, topped up from Audius). (Moved from V12 in v17.9, code unchanged.) */
final class MoodJourney {
    private MoodJourney() {}

    // ---------------- 7. mood journey ----------------
    static void moodJourney(final MainActivity a) {
        try {
            final int[] pick = {0, 1};
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(a.dp(20), a.dp(8), a.dp(20), 0);
            for (int side = 0; side < 2; side++) {
                final int sd = side;
                col.addView(a.text(Tr.t(side == 0 ? "Start with" : "End with"), Ui.TEXT_BODY, SUB, true));
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
                hs.setHorizontalScrollBarEnabled(false);
                LinearLayout row = new LinearLayout(a);
                row.setPadding(0, a.dp(6), 0, a.dp(12));
                hs.addView(row);
                final List<TextView> ps = new ArrayList<>();
                for (int m = 0; m < Taste.MOOD_NAMES.length; m++) {
                    final int mm = m;
                    TextView p = a.pill(Taste.MOOD_NAMES[m].replace(" mix", ""), m == pick[side]);
                    ps.add(p);
                    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(WC, WC); l.setMarginEnd(a.dp(6));
                    row.addView(p, l);
                    p.setOnClickListener(v -> { pick[sd] = mm; for (int j = 0; j < ps.size(); j++) a.setPill(ps.get(j), j == mm); });
                }
                col.addView(hs);
            }
            a.new SBuilder(a).setTitle(Tr.t("Mood journey")).setView(col)
                    .setPositiveButton(Tr.t("Make it"), (dd, w) -> buildJourney(a, pick[0], pick[1]))
                    .setNegativeButton(Tr.t("Cancel"), null).show();
        } catch (Throwable t) { AppLog.w("moodJourney", t); }
    }

    // v14.3: the journey used only songs on the phone, so with a small library it found nothing and
    // seemed to do nothing. Now it fills each half from Audius when the phone has too few, and says so.
    static void buildJourney(final MainActivity a, final int from, final int to) {
        final List<PlayerService.Track> lib = a.tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(a.lib.favs);
        final int nav0 = a.navTok;
        a.toast("Building your journey…");
        AppExecutors.bg().execute(() -> {
            final List<PlayerService.Track> out = new ArrayList<>();
            boolean online = false;
            try {
                Taste.Model m = Taste.build(a, lib, fv);
                long seed = System.currentTimeMillis() / 3600000L;
                List<PlayerService.Track> s = new ArrayList<>(Taste.moodMix(a, m, lib, from, seed)), e = new ArrayList<>(Taste.moodMix(a,
                        m, lib, to, seed + 1));
                java.util.Random r = new java.util.Random();
                if (s.size() < 10) { s.addAll(journeyOnline(a, from, r)); online = true; }
                if (e.size() < 10) { e.addAll(journeyOnline(a, to, r)); online = true; }
                Set<String> seen = new HashSet<>();
                int half = 12;
                for (int i = 0; i < s.size() && out.size() < half; i++) if (seen.add(s.get(i).uri)) out.add(s.get(i));
                // a few bridge songs that fit both moods sit in the middle
                Set<String> inEnd = new HashSet<>(); for (PlayerService.Track t : e) inEnd.add(t.uri);
                for (PlayerService.Track t : s) if (inEnd.contains(t.uri) && seen.add(t.uri) && out.size() < half + 3) out.add(t);
                int n = 0;
                for (int i = 0; i < e.size() && n < half; i++) if (seen.add(e.get(i).uri)) { out.add(e.get(i)); n++; }
            } catch (Throwable t) { AppLog.w("buildJourney", t); }
            final boolean onl = online;
            a.ui.post(() -> {
                try {
                    if (out.isEmpty()) { a.toast("Couldn't find songs for this journey. Check the internet and try again"); return; }
                    if (a.navTok != nav0) { a.toast("Your journey is ready. Tap Mood journey again"); return; }
                    String name = Taste.MOOD_NAMES[from].replace(" mix", "") + " → " + Taste.MOOD_NAMES[to].replace(" mix", "") + " • " + out.size();
                    if (onl) {
                        // online songs live on the Online tab's pages, like Release radar
                        a.showTab(1); a.setOnlineMode(false);
                        a.openTrackList(name, out);
                    } else {
                        MainActivity.Album al = new MainActivity.Album();
                        al.name = name;
                        al.key = "smart:journey";
                        al.tracks.addAll(out);
                        a.openDetail(al);
                    }
                } catch (Throwable t) { AppLog.w("journey open", t); }
            });
        });
    }

    /** Full-length Audius songs for one mood, using its first two tags. */
    static List<PlayerService.Track> journeyOnline(MainActivity a, int mood, java.util.Random r) {
        List<PlayerService.Track> got = new ArrayList<>();
        try {
            JSONObject skips = Stats.obj(a, "skips");
            String[] tags = Taste.MOOD_TAGS[mood];
            for (int i = 0; i < Math.min(2, tags.length); i++) {
                List<PlayerService.Track> f = a.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(tags[i]) + "&limit=25&app_name=Armusic");
                java.util.Collections.shuffle(f, r);
                for (PlayerService.Track t : f) {
                    if (got.size() >= 14) break;
                    if (t.duration < 120000 || Taste.junkTrack(t) || skips.optInt(t.uri) >= 3) continue;
                    t.desc = "Journey • " + tags[i];
                    got.add(t);
                }
            }
            got = Taste.allowed(a, got);
        } catch (Throwable t) { AppLog.w("journeyOnline", t); }
        return got;
    }
}
