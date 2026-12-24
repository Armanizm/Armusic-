package com.arman.musicplayer;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Artist and album pages for online entities.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class ArtistPages {
    final MainActivity ma; final UiKit kit;

    ArtistPages(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    View artistRow(MainActivity.Ent e) {
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(kit.dp(16), kit.dp(Ui.ROW_PAD_V), kit.dp(16), kit.dp(Ui.ROW_PAD_V));
        ImageView a = kit.art(e.kind == 0 ? Ui.circle(Ui.ROW_ART) : Ui.MEDIUM);
        ImageLoader.load(ma, e.art, a, R.drawable.art_placeholder, 200);
        row.addView(a, kit.lp(kit.dp(Ui.ROW_ART), kit.dp(Ui.ROW_ART), 0));
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(kit.dp(14), 0, 0, 0);
        TextView t1 = Tr.raw(kit.text(e.name, Ui.TEXT_LEAD, MainActivity.TXT, true));
        t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t1);
        LinearLayout l2 = new LinearLayout(ma);
        l2.setGravity(Gravity.CENTER_VERTICAL);
        l2.setPadding(0, kit.dp(3), 0, 0);
        l2.addView(ma.pageKit.badge(e.src));
        TextView t2 = kit.text((e.kind == 0 ? "Artist" : "Podcast".equals(e.src) ? "Podcast" : "Audiobook".equals(e.src) ? "Audiobook" : e.id != null && e.id.startsWith("pl") && "Deezer".equals(e.src) ? "Playlist" : "Album") + (TextUtils.isEmpty(e.sub) ? "" : " • " + e.sub), Ui.TEXT_SMALL, MainActivity.SUB, false);
        t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
        t2.setPadding(kit.dp(6), 0, 0, 0);
        l2.addView(t2);
        tx.addView(l2);
        row.addView(tx, kit.lp(0, MainActivity.WC, 1));
        row.setOnClickListener(x -> { if (e.kind == 0) openArtist(e); else openEntAlbum(e); });
        return row;
    }

    // ---- artist page ----
    // v14.4: from any song to the artist's own page (top 10, albums, fans also like), like Spotify.
    // Audius songs look the artist up on Audius first, everything else on Deezer, then the other one.
    void openArtistByName(String artist, String source) {
        final String name = artist == null ? "" : artist.split(" feat\\.| ft\\.| & |, ")[0].trim();
        if (name.isEmpty()) return;
        final boolean audiusFirst = "Audius".equals(source);
        final int nav0 = ma.navTok;
        ma.toast(Tr.t("Opening") + " " + name + "…");
        ma.net.execute(() -> {
            MainActivity.Ent hit = null;
            try {
                for (int pass = 0; pass < 2 && hit == null; pass++) {
                    boolean au = (pass == 0) == audiusFirst;
                    List<MainActivity.Ent> l = au ? ma.onlineSources.audiusUsers("https://api.audius.co/v1/users/search?query=" + MainActivity.enc(name) + "&limit=10&app_name=Armusic")
                            : ma.onlineSources.deezerArtists(MainActivity.DZ + "search/artist?q=" + MainActivity.enc(name) + "&limit=10");
                    for (MainActivity.Ent e : l) if (e.name != null && e.name.trim().equalsIgnoreCase(name)) { hit = e; break; }
                    if (hit == null && !au && !l.isEmpty() && l.get(0).name != null
                            && Taste.key(l.get(0).name).equals(Taste.key(name))) hit = l.get(0);
                }
            } catch (Throwable t) { AppLog.w("openArtistByName", t); }
            final MainActivity.Ent fh = hit;
            kit.ui.post(() -> {
                try {
                    if (fh == null) { ma.toast(Tr.t("Couldn't find an artist page for") + " " + name); return; }
                    if (ma.navTok != nav0) return;   // he moved on
                    if (ma.currentTab != 1) { ma.showTab(1); ma.onlineScreen.setOnlineMode(false); }
                    openArtist(fh);
                } catch (Throwable t) { AppLog.w("openArtistByName ui", t); }
            });
        });
    }

    void openArtist(MainActivity.Ent e) {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("", null));
        LinearLayout hero = new LinearLayout(ma);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(4));
        ImageView a = kit.art(80);
        ImageLoader.load(ma, e.art, a, R.drawable.art_placeholder, 600);
        hero.addView(a, kit.lp(kit.dp(160), kit.dp(160), 0));
        TextView n = Tr.raw(kit.text(e.name, Ui.TEXT_DISPLAY, MainActivity.TXT, true));
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, kit.dp(12), 0, kit.dp(4));
        hero.addView(n);
        LinearLayout meta = new LinearLayout(ma);
        meta.setGravity(Gravity.CENTER);
        meta.addView(ma.pageKit.badge(e.src));
        if (!TextUtils.isEmpty(e.sub)) { TextView s = kit.text(e.sub, Ui.TEXT_SMALL, MainActivity.SUB, false); s.setPadding(kit.dp(6), 0, 0, 0); meta.addView(s); }
        hero.addView(meta);
        col.addView(hero);
        final List<PlayerService.Track> tracks = new ArrayList<>();
        ma.pageKit.actionRow(col, tracks, !"Audius".equals(e.src) && !"Deezer".equals(e.src));
        if ("Deezer".equals(e.src)) col.addView(ma.pageKit.previewNote());
        ma.pageKit.sectionTitle(col, "Popular");
        LinearLayout pop = new LinearLayout(ma);
        pop.setOrientation(LinearLayout.VERTICAL);
        col.addView(pop);
        ma.pageKit.loadingLine(pop);
        TextView albT = ma.pageKit.sectionTitle(col, "Albums & playlists");
        LinearLayout albs = ma.pageKit.carousel(col);
        if ("Deezer".equals(e.src)) {
            TextView radT = ma.pageKit.sectionTitle(col, "Live radio • full songs");
            LinearLayout rad = new LinearLayout(ma);
            rad.setOrientation(LinearLayout.VERTICAL);
            col.addView(rad);
            TextView relT = ma.pageKit.sectionTitle(col, "Fans also like");
            LinearLayout rel = ma.pageKit.carousel(col);
            ma.net.execute(() -> {
                List<MainActivity.Ent> related = ma.onlineSources.deezerArtists(MainActivity.DZ + "artist/" + e.id + "/related?limit=15");
                String genre = null;
                try {
                    JSONArray top = new JSONObject(MainActivity.get(MainActivity.DZ + "artist/" + e.id + "/top?limit=1")).getJSONArray("data");
                    long albumId = top.getJSONObject(0).getJSONObject("album").getLong("id");
                    JSONArray g = new JSONObject(MainActivity.get(MainActivity.DZ + "album/" + albumId)).getJSONObject("genres").getJSONArray("data");
                    if (g.length() > 0) genre = g.getJSONObject(0).optString("name");
                } catch (Exception ignored) { AppLog.w("ArtistPages/openArtist", ignored); }
                String tag = OnlineSources.radioTag(genre);
                List<PlayerService.Track> st = ma.onlineSources.radioStations("https://de1.api.radio-browser.info/json/stations/search?tag=" + MainActivity.enc(tag)
                        + "&limit=8&hidebroken=true&order=clickcount&reverse=true");
                final String fg = genre == null ? "Pop" : genre;
                kit.ui.post(() -> {
                    for (MainActivity.Ent x : related) rel.addView(ma.pageKit.entCard(x));
                    if (related.isEmpty()) { relT.setVisibility(View.GONE); ((View) rel.getParent()).setVisibility(View.GONE); }
                    Tr.text(radT, "Live " + fg + " radio • full songs");
                    if (st.isEmpty()) radT.setVisibility(View.GONE);
                    for (int i = 0; i < st.size(); i++) rad.addView(ma.pageKit.trackRow(st, i, true, false));
                });
            });
        }
        ma.net.execute(() -> {
            List<PlayerService.Track> tr = new ArrayList<>();
            List<MainActivity.Ent> al = new ArrayList<>();
            switch (e.src) {
                case "Audius":
                    tr = ma.onlineSources.audiusTracks("https://api.audius.co/v1/users/" + e.id + "/tracks?limit=50&sort_method=plays&app_name=Armusic");
                    al.addAll(ma.onlineSources.audiusPlaylists("https://api.audius.co/v1/users/" + e.id + "/albums?limit=20&app_name=Armusic"));
                    al.addAll(ma.onlineSources.audiusPlaylists("https://api.audius.co/v1/users/" + e.id + "/playlists?limit=20&app_name=Armusic"));
                    break;
                case "Jamendo":
                    tr = ma.onlineSources.jamendoTracks("creator=" + MainActivity.enc(e.name));
                    Map<String, MainActivity.Ent> sets = new LinkedHashMap<>();
                    for (PlayerService.Track t : tr) {
                        if (TextUtils.isEmpty(t.album)) continue;
                        MainActivity.Ent s = sets.get(t.album);
                        if (s == null) { s = new MainActivity.Ent(); s.kind = 1; s.src = "Jamendo"; s.name = t.album; s.sub = e.name; s.art = t.art; s.tracks = new ArrayList<>(); sets.put(t.album, s); }
                        s.tracks.add(t);
                    }
                    al.addAll(sets.values());
                    break;
                case "ccMixter":
                    tr = ma.onlineSources.ccmixterTracks("user=" + MainActivity.enc(e.id));
                    break;
                case "Deezer":
                    tr = ma.onlineSources.deezerTracks(MainActivity.DZ + "artist/" + e.id + "/top?limit=50", null);
                    al.addAll(ma.onlineSources.deezerAlbums(MainActivity.DZ + "artist/" + e.id + "/albums?limit=60"));
                    break;
                case "Archive":
                    al.addAll(ma.onlineSources.archiveAlbums("creator:(\"" + e.name.replace("\"", "") + "\") AND mediatype:(audio)", 30));
                    if (!al.isEmpty()) tr = ma.onlineSources.archiveTracks(al.get(0));
                    break;
            }
            final List<PlayerService.Track> ftr = tr;
            kit.ui.post(() -> {
                tracks.clear(); tracks.addAll(ftr);
                pop.removeAllViews();
                if (ftr.isEmpty()) pop.addView(ma.pageKit.emptyLine("No songs found"));
                ma.pageKit.addTracks(pop, ftr, 10, true);
                if (ftr.size() > 10) pop.addView(ma.pageKit.moreLink("See all " + ftr.size() + " songs", () -> ma.pageKit.openTrackList(e.name, ftr)));
                if (al.isEmpty()) { albT.setVisibility(View.GONE); ((View) albs.getParent()).setVisibility(View.GONE); }
                for (MainActivity.Ent x : al) albs.addView(ma.pageKit.entCard(x));
            });
        });
    }

    // ---- album page ----
    void openEntAlbum(MainActivity.Ent e) {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("", null));
        LinearLayout hero = new LinearLayout(ma);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        ImageView a = kit.art(Ui.LARGE);
        ImageLoader.load(ma, e.art, a, R.drawable.art_placeholder, 700);
        hero.addView(a, kit.lp(kit.dp(200), kit.dp(200), 0));
        TextView n = Tr.raw(kit.text(e.name, Ui.TEXT_TITLE, MainActivity.TXT, true));
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, kit.dp(12), 0, kit.dp(4));
        hero.addView(n);
        LinearLayout meta = new LinearLayout(ma);
        meta.setGravity(Gravity.CENTER);
        meta.addView(ma.pageKit.badge(e.src));
        TextView by = kit.text(TextUtils.isEmpty(e.sub) ? "" : e.sub, Ui.TEXT_SMALL, MainActivity.ACCENT, true);
        by.setPadding(kit.dp(6), 0, 0, 0);
        meta.addView(by);
        hero.addView(meta);
        col.addView(hero);
        final List<PlayerService.Track> tracks = new ArrayList<>();
        if ("Podcast".equals(e.src)) ma.spokenScreen.podcastActions(col, e, tracks);
        else if ("Audiobook".equals(e.src)) ma.spokenScreen.bookActions(col, e, tracks);
        else ma.pageKit.actionRow(col, tracks, !"Deezer".equals(e.src));
        if ("Deezer".equals(e.src)) col.addView(ma.pageKit.previewNote());
        LinearLayout list = new LinearLayout(ma);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        ma.pageKit.loadingLine(list);
        ma.net.execute(() -> {
            List<PlayerService.Track> tr;
            if (e.tracks != null) tr = new ArrayList<>(e.tracks);
            else if ("Audius".equals(e.src)) tr = ma.onlineSources.audiusTracks("https://api.audius.co/v1/playlists/" + e.id + "/tracks?app_name=Armusic");
            else if ("Deezer".equals(e.src) && e.id.startsWith("pl")) tr = ma.onlineSources.deezerTracks(MainActivity.DZ + "playlist/" + e.id.substring(2) + "/tracks?limit=100", null);
            else if ("Deezer".equals(e.src)) tr = ma.onlineSources.deezerTracks(MainActivity.DZ + "album/" + e.id + "/tracks?limit=100", e);
            else if ("Podcast".equals(e.src)) tr = ma.podcastEpisodes(e);
            else if ("Audiobook".equals(e.src)) { tr = ma.onlineSources.archiveTracks(e); for (PlayerService.Track x : tr) x.source = "Audiobook"; }
            else tr = ma.onlineSources.archiveTracks(e);
            final List<PlayerService.Track> ftr = tr;
            kit.ui.post(() -> {
                tracks.clear(); tracks.addAll(ftr);
                list.removeAllViews();
                if (ftr.isEmpty()) list.addView(ma.pageKit.emptyLine("No playable tracks here"));
                boolean spokenPage = "Podcast".equals(e.src) || "Audiobook".equals(e.src);
                if (spokenPage && ftr.size() > 6) ma.spokenScreen.episodeTools(list, ftr, "Podcast".equals(e.src));
                else ma.pageKit.addTracks(list, ftr, ftr.size(), true);
            });
        });
    }
}
