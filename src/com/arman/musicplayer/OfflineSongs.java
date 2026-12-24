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

/** Offline: online songs whose audio is saved in the app, and the offline card. (Moved from V14 in v17.9, code unchanged.) */
final class OfflineSongs {
    private OfflineSongs() {}

    // ---------------- 3. offline ----------------
    static boolean offline(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            android.net.Network n = cm.getActiveNetwork();
            if (n == null) return true;
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            return nc == null || !nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) { AppLog.w("OfflineSongs.offline", t); return false; }
    }

    /** Remembers a song OnlineCache saved, so it can be listed when there's no internet. */
    static void rememberCached(Context c, PlayerService.Track t) {
        try {
            SharedPreferences p = c.getSharedPreferences("ocmeta", Context.MODE_PRIVATE);
            List<PlayerService.Track> l = PlayerService.tracksFromJson(p.getString("list", "[]"));
            for (int i = l.size() - 1; i >= 0; i--) if (t.uri.equals(l.get(i).uri)) l.remove(i);
            PlayerService.Track k = new PlayerService.Track(t.title, t.subtitle, t.uri, false);
            k.art = t.art; k.artist = t.artist; k.album = t.album; k.source = t.source; k.downloadUrl = t.downloadUrl; k.duration = t.duration;
            l.add(0, k);
            while (l.size() > 400) l.remove(l.size() - 1);
            p.edit().putString("list", PlayerService.tracksToJson(l).toString()).apply();
        } catch (Throwable x) { AppLog.w("rememberCached", x); }
    }

    /** Online songs whose audio is saved in the app right now. */
    static List<PlayerService.Track> cachedSongs(Context c) {
        List<PlayerService.Track> out = new ArrayList<>();
        try {
            for (PlayerService.Track t : PlayerService.tracksFromJson(c.getSharedPreferences("ocmeta", Context.MODE_PRIVATE).getString("list", "[]")))
                if (OnlineCache.cachedQuiet(c, t)) out.add(t);
        } catch (Throwable x) { AppLog.w("cachedSongs", x); }
        return out;
    }


    static void offlineCard(final MainActivity a, LinearLayout col) {
        try {
            if (!offline(a)) return;
            LinearLayout c = a.card();
            LinearLayout.LayoutParams cl = a.lp(MP, WC, 0);
            cl.setMargins(a.dp(16), a.dp(8), a.dp(16), a.dp(4));
            c.setLayoutParams(cl);
            c.addView(a.text(Tr.t("You're offline"), Ui.TEXT_SUBTITLE, TXT, true));
            TextView s = a.text(Tr.t("Online sections will load when the internet is back. These play without it:"), Ui.TEXT_SMALL, SUB, false);
            s.setPadding(0, a.dp(4), 0, a.dp(8));
            c.addView(s);
            LinearLayout row = new LinearLayout(a);
            final List<PlayerService.Track> saved = cachedSongs(a);
            final List<PlayerService.Track> off = new ArrayList<>();
            for (PlayerService.Track t : new ArrayList<>(a.lib.allLocal)) if (t.uri != null && (t.folder != null && t.folder.contains("Armusic"))) off.add(t);
            TextView b1 = a.pill(Tr.t("Saved online songs") + " (" + saved.size() + ")", true);
            TextView b2 = a.pill(Tr.t("Downloaded") + " (" + off.size() + ")", false);
            TextView b3 = a.pill(Tr.t("Retry"), false);
            for (TextView b : new TextView[]{b1, b2, b3}) { b.setTextSize(Ui.TEXT_SMALL); LinearLayout.LayoutParams l = a.lp(WC, WC, 0);
                    l.setMarginEnd(a.dp(8)); row.addView(b, l); }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(row);
            c.addView(hs);
            b1.setOnClickListener(x -> { if (saved.isEmpty()) a.toast("Songs you finish online are saved here automatically");
                    else a.openTrackList(Tr.t("Saved online songs"), saved); });
            b2.setOnClickListener(x -> { if (off.isEmpty()) a.toast("Nothing downloaded yet"); else a.openTrackList(Tr.t("Downloaded"), off); });
            b3.setOnClickListener(x -> a.loadBrowse());
            col.addView(c);
        } catch (Throwable t) { AppLog.w("offlineCard", t); }
    }
}
