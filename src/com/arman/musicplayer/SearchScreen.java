package com.arman.musicplayer;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * Online search: recent searches, search page, scoring and result rendering.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class SearchScreen {
    final MainActivity ma; final UiKit kit;

    SearchScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    List<String> recentSearches() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(ma.prefs.getString("recentQ", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { AppLog.w("SearchScreen/recentSearches", ignored); }
        return out;
    }

    void addRecent(String q) {
        List<String> r = recentSearches();
        for (int i = r.size() - 1; i >= 0; i--) if (r.get(i).equalsIgnoreCase(q)) r.remove(i);
        r.add(0, q);
        while (r.size() > 10) r.remove(r.size() - 1);
        ma.prefs.edit().putString("recentQ", new JSONArray(r).toString()).apply();
        renderRecent();
    }

    void renderRecent() {
        if (ma.recentHost == null) return;
        ma.recentHost.removeAllViews();
        List<String> r = recentSearches();
        if (r.isEmpty()) return;
        LinearLayout head = new LinearLayout(ma);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(8));
        head.addView(kit.text("Recent searches", Ui.TEXT_TITLE, MainActivity.TXT, true), kit.lp(0, MainActivity.WC, 1));
        TextView clr = kit.text("Clear", Ui.TEXT_BODY, MainActivity.ACCENT, true);
        clr.setPadding(kit.dp(8), kit.dp(4), 0, kit.dp(4));
        clr.setOnClickListener(x -> { ma.prefs.edit().remove("recentQ").apply(); renderRecent(); });
        head.addView(clr);
        ma.recentHost.addView(head);
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ma);
        row.setPadding(kit.dp(16), 0, kit.dp(8), 0);
        hs.addView(row);
        for (String q : r) {
            TextView c = kit.pill(q, false);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0);
            l.setMargins(0, 0, kit.dp(8), 0);
            c.setOnClickListener(x -> { ma.musicInput.setText(q); openSearch(q); });
            row.addView(c, l);
        }
        ma.recentHost.addView(hs);
    }

    void openSearch(String q) {
        if (q.startsWith("http://") || q.startsWith("https://")) {
            MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = q.trim(); e.name = "Podcast"; e.sub = "From your link";
            ma.artistPages.openEntAlbum(e);
            return;
        }
        if (ma.spokenScreen.inSpoken()) { ma.spokenScreen.openSpokenSearch(q); return; }
        if (ma.searchFilter > 3) ma.searchFilter = 0;
        addRecent(q);
        ma.lastQuery = q;
        while (ma.pages.size() > 1) ma.pageKit.popPage();
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("“" + q + "”", "Deezer previews + full songs from Audius, Jamendo, ccMixter, Archive"));
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(ma);
        chips.setPadding(kit.dp(16), kit.dp(10), kit.dp(16), kit.dp(2));
        String[] fl = {"All", "Songs", "Artists", "Albums & playlists"};
        TextView[] cp = new TextView[fl.length];
        hs.addView(chips);
        col.addView(hs);
        LinearLayout body = new LinearLayout(ma);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);
        ma.pageKit.loadingLine(body);

        final List<MainActivity.Ent> artists = new ArrayList<>(), albums = new ArrayList<>(), pods = new ArrayList<>(), books = new ArrayList<>();
        final List<PlayerService.Track> songs = new ArrayList<>();
        final int[] done = {0};
        final int total = 9;   // v22.9: Deezer and Audius songs split from their artist lookups
        Runnable render = () -> { ma.searchBooks = books; renderSearch(body, q, artists, albums, songs, pods, done[0] >= total); };
        for (int i = 0; i < fl.length; i++) {
            cp[i] = kit.pill(fl[i], i == ma.searchFilter);
            cp[i].setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            chips.addView(cp[i], l);
            final int idx = i;
            cp[i].setOnClickListener(x -> { ma.searchFilter = idx; for (int k = 0; k < cp.length; k++) kit.setPill(cp[k], k == idx); render.run(); });
        }
        try {   // v14: song length filter
            View sep = new View(ma); sep.setBackgroundColor((MainActivity.SUB & 0x00FFFFFF) | 0x40000000);
            LinearLayout.LayoutParams sl = kit.lp(kit.dp(1), kit.dp(22), 0); sl.setMarginEnd(kit.dp(8)); sl.gravity = Gravity.CENTER_VERTICAL;
            chips.addView(sep, sl);
            String[] ln = {"Any length", "Full songs", "10+ min", "30+ min"};
            final TextView[] lc = new TextView[ln.length];
            for (int i = 0; i < ln.length; i++) {
                lc[i] = kit.pill(ln[i], i == ma.searchLen);
                lc[i].setTextSize(Ui.TEXT_SMALL);
                LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
                chips.addView(lc[i], l);
                final int idx = i;
                lc[i].setOnClickListener(x -> { ma.searchLen = idx; for (int k = 0; k < lc.length; k++) kit.setPill(lc[k], k == idx); render.run(); });
            }
        } catch (Throwable t) { AppLog.w("len chips", t); }
        int tok = ma.pageToken;
        String eq = MainActivity.enc(q);
        Runnable fin = () -> { done[0]++; if (tok == ma.pageToken) render.run(); };
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> a = ma.onlineSources.audiusUsers("https://api.audius.co/v1/users/search?query=" + eq + "&limit=10&app_name=Armusic");
            kit.ui.post(() -> { artists.addAll(0, a); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<PlayerService.Track> t = ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + eq + "&limit=30&app_name=Armusic");
            kit.ui.post(() -> { songs.addAll(t); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> a = ma.onlineSources.deezerArtists(MainActivity.DZ + "search/artist?q=" + eq + "&limit=8");
            List<MainActivity.Ent> al = ma.onlineSources.deezerAlbums(MainActivity.DZ + "search/album?q=" + eq + "&limit=15");
            kit.ui.post(() -> { artists.addAll(0, a); albums.addAll(0, al); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<PlayerService.Track> t = ma.onlineSources.deezerTracks(MainActivity.DZ + "search?q=" + eq + "&limit=40", null);
            kit.ui.post(() -> { songs.addAll(0, t); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> p = ma.onlineSources.deezerPlaylists(MainActivity.DZ + "search/playlist?q=" + eq + "&limit=10");
            kit.ui.post(() -> { albums.addAll(p); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> p = ma.onlineSources.audiusPlaylists("https://api.audius.co/v1/playlists/search?query=" + eq + "&limit=12&app_name=Armusic");
            kit.ui.post(() -> { albums.addAll(0, p); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<PlayerService.Track> t = ma.onlineSources.jamendoTracks("q=" + eq);
            List<MainActivity.Ent> ja = new ArrayList<>(), js = new ArrayList<>();
            java.util.Set<String> seenA = new java.util.HashSet<>();
            for (PlayerService.Track x : t) {
                if (!TextUtils.isEmpty(x.artist) && seenA.add(x.artist.toLowerCase(java.util.Locale.ROOT)) && matches(x.artist, q)) {
                    MainActivity.Ent e = new MainActivity.Ent(); e.kind = 0; e.src = "Jamendo"; e.id = x.artist; e.name = x.artist; e.art = x.art; ja.add(e);
                }
            }
            kit.ui.post(() -> { artists.addAll(ja); songs.addAll(t); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<PlayerService.Track> t = ma.onlineSources.ccmixterTracks("search=" + eq + "&search_type=any");
            kit.ui.post(() -> { songs.addAll(t); fin.run(); });
        }));
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> a = ma.onlineSources.archiveAlbums("(" + q + ") AND mediatype:(audio) AND -collection:(librivoxaudio) AND -collection:(oldtimeradio) AND -collection:(podcasts)", 20);
            List<MainActivity.Ent> creators = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (MainActivity.Ent e : a) if (!TextUtils.isEmpty(e.sub) && matches(e.sub, q) && seen.add(e.sub.toLowerCase(java.util.Locale.ROOT))) {
                MainActivity.Ent c = new MainActivity.Ent(); c.kind = 0; c.src = "Archive"; c.id = e.sub; c.name = e.sub; c.art = e.art; creators.add(c);
            }
            kit.ui.post(() -> { albums.addAll(a); artists.addAll(creators); fin.run(); });
        }));
        // v22.9: whatever has arrived after 10 s is the answer; late sources still add their rows when they come
        kit.ui.postDelayed(() -> { if (tok == ma.pageToken && done[0] < total) { done[0] = total; render.run(); } }, 10000);
    }

    static boolean matches(String s, String q) {
        String a = s.toLowerCase(java.util.Locale.ROOT), b = q.toLowerCase(java.util.Locale.ROOT);
        return a.contains(b) || b.contains(a);
    }

    static int artScore(MainActivity.Ent e, String q) {
        int s = e.name.equalsIgnoreCase(q) ? 20 : matches(e.name, q) ? 10 : 0;
        if ("Deezer".equals(e.src)) s += 5;
        else if ("Audius".equals(e.src)) s += 2;
        return s;
    }

    int score(PlayerService.Track t, String q) {
        String ql = q.toLowerCase(java.util.Locale.ROOT);
        String ti = t.title.toLowerCase(java.util.Locale.ROOT), ar = t.artist == null ? "" : t.artist.toLowerCase(java.util.Locale.ROOT);
        int s = 0;
        if (ti.equals(ql)) s += 100;
        if (ti.contains(ql)) s += 40;
        if (ar.equals(ql)) s += 60;
        if (ar.contains(ql)) s += 30;
        for (String w : ql.split("\\s+")) if (w.length() > 1 && (ti.contains(w) || ar.contains(w))) s += 5;
        return s;
    }

    List<MainActivity.Ent> audiobooks(String q, int rows) {
        List<MainActivity.Ent> a = ma.onlineSources.archiveAlbums(q, rows);
        for (MainActivity.Ent e : a) e.src = "Audiobook";
        return a;
    }

    void renderSearch(LinearLayout body, String q, List<MainActivity.Ent> artists, List<MainActivity.Ent> albums, List<PlayerService.Track> songs, List<MainActivity.Ent> pods, boolean finished) {
        body.removeAllViews();
        List<PlayerService.Track> sorted = new ArrayList<>(songs);
        if (ma.searchLen > 0) {
            long minMs = ma.searchLen == 2 ? 600000L : ma.searchLen == 3 ? 1800000L : 0;
            for (int i = sorted.size() - 1; i >= 0; i--) {
                PlayerService.Track t = sorted.get(i);
                if ("Deezer".equals(t.source) || t.live || (minMs > 0 && t.duration < minMs)) sorted.remove(i);
            }
        }
        java.util.Collections.sort(sorted, (a, b) -> Integer.compare(score(b, q), score(a, q)));
        List<MainActivity.Ent> arts = new ArrayList<>(artists);
        java.util.Collections.sort(arts, (a, b) -> Integer.compare(artScore(b, q), artScore(a, q)));
        List<MainActivity.Ent> albs = new ArrayList<>(albums);
        java.util.Collections.sort(albs, (a, b) -> Integer.compare("Deezer".equals(b.src) ? 1 : 0, "Deezer".equals(a.src) ? 1 : 0));
        int f = ma.searchFilter;
        boolean any = false;
        if ((f == 0 || f == 2) && !arts.isEmpty()) {
            any = true;
            ma.pageKit.sectionTitle(body, "Artists");
            if (f == 2) {
                for (MainActivity.Ent e : arts) body.addView(ma.artistPages.artistRow(e));
            } else {
                LinearLayout row = ma.pageKit.carousel(body);
                for (int i = 0; i < Math.min(12, arts.size()); i++) row.addView(ma.pageKit.entCard(arts.get(i)));
            }
        }
        if ((f == 0 || f == 1) && !sorted.isEmpty()) {
            any = true;
            ma.pageKit.sectionTitle(body, "Songs");
            int max = f == 1 ? sorted.size() : 6;
            ma.pageKit.addTracks(body, sorted, max, false);
            if (f == 0 && sorted.size() > 6) body.addView(ma.pageKit.moreLink("See all " + sorted.size() + " songs", () -> ma.pageKit.openTrackList("Songs: " + q, sorted)));
        }
        if ((f == 0 || f == 3) && !albs.isEmpty()) {
            any = true;
            ma.pageKit.sectionTitle(body, "Albums & playlists");
            if (f == 3) {
                for (MainActivity.Ent e : albs) body.addView(ma.artistPages.artistRow(e));
            } else {
                LinearLayout row = ma.pageKit.carousel(body);
                for (int i = 0; i < Math.min(15, albs.size()); i++) row.addView(ma.pageKit.entCard(albs.get(i)));
            }
        }
        if ((f == 0 || f == 4) && !pods.isEmpty()) {
            any = true;
            ma.pageKit.sectionTitle(body, "Podcasts • full episodes");
            if (f == 4) {
                for (MainActivity.Ent e : pods) body.addView(ma.artistPages.artistRow(e));
            } else {
                LinearLayout row = ma.pageKit.carousel(body);
                for (int i = 0; i < Math.min(12, pods.size()); i++) row.addView(ma.pageKit.entCard(pods.get(i)));
            }
        }
        List<MainActivity.Ent> bks = ma.searchBooks == null ? new ArrayList<>() : ma.searchBooks;
        if ((f == 0 || f == 5) && !bks.isEmpty()) {
            any = true;
            ma.pageKit.sectionTitle(body, "Audiobooks • free");
            if (f == 5) {
                for (MainActivity.Ent e : bks) body.addView(ma.artistPages.artistRow(e));
            } else {
                LinearLayout row = ma.pageKit.carousel(body);
                for (int i = 0; i < Math.min(12, bks.size()); i++) row.addView(ma.pageKit.entCard(bks.get(i)));
            }
        }
        if (!finished) ma.pageKit.skeleton(body, any ? EmptyKit.ROWS_MIN : EmptyKit.ROWS_DEFAULT);   // v17.1
        else if (!any) body.addView(ma.pageKit.emptyState(R.drawable.ic_search, "No results. Try a different spelling", null, null));
        if (finished) body.addView(SourcesInfo.sourcesLink(ma));   // v14.5
    }
}
