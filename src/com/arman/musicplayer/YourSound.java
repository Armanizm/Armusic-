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

/** "Your sound" mix follows what he actually plays. (Moved from V14 in v17.9, code unchanged.) */
final class YourSound {
    private YourSound() {}

    // ---------------- 10. "Your sound" follows what he actually plays ----------------
    static String[] yourSoundQueries(MainActivity a, String[] base) {
        LinkedHashSet<String> q = new LinkedHashSet<>();
        try {
            if (a.prefs.getBoolean("soundLearns", true)) {
                List<PlayerService.Track> lib = a.tasteLib();
                Taste.Model m = Taste.build(a, lib, new ArrayList<>(a.lib.favs));
                JSONObject cache = Taste.cache(a);
                List<String> tags = Taste.topTags(Taste.hourProfile(a, cache, lib, Stats.bucket(System.currentTimeMillis())), 2);
                for (String t : Taste.topTags(Taste.profile(cache, m, lib), 4)) if (tags.size() < 4 && !tags.contains(t)) tags.add(t);
                for (String t : tags) if (t != null && t.length() > 2 && !Taste.blockedTags.contains(t)) q.add(t.toLowerCase(java.util.Locale.ROOT));
            }
        } catch (Throwable t) { AppLog.w("yourSoundQueries", t); }
        for (String b : base) { if (q.size() >= 7) break; q.add(b); }
        return q.toArray(new String[0]);
    }
}
