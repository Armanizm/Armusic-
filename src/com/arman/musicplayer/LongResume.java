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

/** Resume long tracks (over 20 minutes) and the list of half-finished long pieces. (Moved from V12 in v17.9, code unchanged.) */
final class LongResume {
    private LongResume() {}

    // ---------------- 12. resume long tracks ----------------
    static final long LONG_MS = 20 * 60000L;
    static void saveLongPos(Context c, PlayerService.Track t, int pos, int dur) {
        try {
            if (t == null || t.live || t.uri == null || dur < LONG_MS) return;
            SharedPreferences p = c.getSharedPreferences("longpos", Context.MODE_PRIVATE);
            if (pos < 30000 || pos > dur - 60000) {
                // v23.4: only touch the files when there is something to remove (this ran every 5 s for the first 30 s)
                if (p.contains(t.uri)) { p.edit().remove(t.uri).apply(); forgetLong(c, t.uri); }
                return;
            }
            boolean isNew = !p.contains(t.uri);
            SharedPreferences.Editor e = p.edit().putInt(t.uri, pos);
            if (isNew && p.getAll().size() >= 200) e.clear().putInt(t.uri, pos);   // v23.4: size check only for a new piece
            e.apply();
            if (!t.uri.equals(topUri)) rememberLong(c, t, dur);   // v23.4: skip the list read while it's already on top
        } catch (Throwable x) { AppLog.w("saveLongPos", x); }
    }
    // v13.3: the long pieces he left half way, newest first, for "Continue listening"
    /** v23.4: the piece known to be first in "Continue listening", so the 5-second save skips reading the list. */
    static volatile String topUri;

    static void rememberLong(Context c, PlayerService.Track t, int dur) {
        try {
            SharedPreferences p = c.getSharedPreferences("longpos", Context.MODE_PRIVATE);
            SharedPreferences m = c.getSharedPreferences("longmeta", Context.MODE_PRIVATE);
            List<PlayerService.Track> l = PlayerService.tracksFromJson(m.getString("list", "[]"));
            if (!l.isEmpty() && t.uri.equals(l.get(0).uri)) { topUri = t.uri; return; }   // already on top: no rewrite every save
            for (int i = l.size() - 1; i >= 0; i--) if (t.uri.equals(l.get(i).uri) || !p.contains(l.get(i).uri)) l.remove(i);
            PlayerService.Track k = new PlayerService.Track(t.title, t.subtitle, t.uri, false);
            k.art = t.art; k.artist = t.artist; k.album = t.album; k.source = t.source; k.downloadUrl = t.downloadUrl;
            k.duration = t.duration > 0 ? t.duration : dur;
            l.add(0, k);
            while (l.size() > 10) l.remove(l.size() - 1);
            m.edit().putString("list", PlayerService.tracksToJson(l).toString()).apply();
            topUri = t.uri;
        } catch (Throwable x) { AppLog.w("rememberLong", x); }
    }
    static void forgetLong(Context c, String uri) {
        try {
            SharedPreferences m = c.getSharedPreferences("longmeta", Context.MODE_PRIVATE);
            List<PlayerService.Track> l = PlayerService.tracksFromJson(m.getString("list", "[]"));
            boolean ch = false;
            for (int i = l.size() - 1; i >= 0; i--) if (uri.equals(l.get(i).uri)) { l.remove(i); ch = true; }
            if (ch) m.edit().putString("list", PlayerService.tracksToJson(l).toString()).apply();
            if (uri.equals(topUri)) topUri = null;
        } catch (Throwable x) { AppLog.w("forgetLong", x); }
    }
    /** Long pieces left half way, with "▶ 12:30 left of 45 min" lines. */
    static List<PlayerService.Track> unfinished(Context c) {
        List<PlayerService.Track> out = new ArrayList<>();
        try {
            if (!c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("resumeLong", true)) return out;
            SharedPreferences p = c.getSharedPreferences("longpos", Context.MODE_PRIVATE);
            for (PlayerService.Track t : PlayerService.tracksFromJson(c.getSharedPreferences("longmeta", Context.MODE_PRIVATE).getString("list", "[]"))) {
                int pos = p.getInt(t.uri, 0);
                if (pos <= 0) continue;
                t.subtitle = "▶ " + MainActivity.mmss(pos) + " • " + t.subtitle;   // the row adds the full length
                out.add(t);
            }
        } catch (Throwable x) { AppLog.w("unfinished", x); }
        return out;
    }

    static int longPos(Context c, PlayerService.Track t, int dur) {
        try {
            if (t == null || t.live || t.uri == null || dur < LONG_MS) return 0;
            if (!c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("resumeLong", true)) return 0;
            return c.getSharedPreferences("longpos", Context.MODE_PRIVATE).getInt(t.uri, 0);
        } catch (Throwable x) { return 0; }
    }
}
