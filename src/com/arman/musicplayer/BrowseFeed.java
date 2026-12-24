package com.arman.musicplayer;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Online home feed (loadBrowse), all-genres page and genre pages.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class BrowseFeed {
    final MainActivity ma; final UiKit kit;

    BrowseFeed(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // ---- browse ----
    void loadBrowse() {
        // v13: the Online home follows his taste (ambient, drone, meditation, psychedelic, space).
        // Pop charts and Persian sections sit in folds that load only when he opens them.
        LinearLayout col = (LinearLayout) ((ScrollView) ma.pages.get(0)).getChildAt(0);
        col.removeAllViews();
        ma.pageKit.shelfRetry = this::loadBrowse;   // v21.6: "tap to retry" on a shelf that failed
        ma.pageKit.greeting(col);
        OfflineSongs.offlineCard(ma, col);
        SourcesInfo.sourcesCard(ma, col);   // v14.5
        // "For you": one row of compact cards instead of five tall tiles
        HorizontalScrollView fyHs = new HorizontalScrollView(ma);
        fyHs.setHorizontalScrollBarEnabled(false);
        LinearLayout fy = new LinearLayout(ma);
        fy.setPadding(kit.dp(16), kit.dp(10), kit.dp(8), kit.dp(4));
        fyHs.addView(fy);
        Depth.coverFlow(fyHs, fy);   // v24.7
        // v14.1: Identify first; cards no longer align by text baseline, so they all line up at the same height
        fy.setBaselineAligned(false);
        String[][] fyT = {{"🎙", "Identify a song", "Find its name"}, {"✨", "Discover Weekly", "New for your taste"}, {"🕰", "Right now", "For this time of day"},
                {"🌗", "Mood journey", "From one mood to another"}, {"📡", "Ambient radio", "Drone, space and chill"},
                {"🆕", "Release Radar", "New from your artists"}, {"🧬", "Your taste", "Learned from you"}};
        int[][] fyC = {{0xFF0F4C81, 0xFF1FA2FF}, {0xFF5B2A86, 0xFFE0566B}, {0xFF4A1942, 0xFFE8A87C}, {0xFF0F2027, 0xFF2C5364}, {0xFF2B1055, 0xFF7597DE},
                {0xFF1F6F8B, 0xFF3BB7A0}, {0xFF7A2E8E, 0xFFE0566B}};
        final int[] fyAct = {6, 0, 1, 2, 3, 4, 5};
        for (int q = 0; q < fyT.length; q++) {
            String t1 = Tr.t(fyT[q][1]), t2 = Tr.t(fyT[q][2]);
            android.text.SpannableString sp = new android.text.SpannableString(fyT[q][0] + "\n" + t1 + "\n" + t2);
            int s1 = fyT[q][0].length() + 1;
            sp.setSpan(new android.text.style.RelativeSizeSpan(1.3f), 0, fyT[q][0].length(), 0);
            sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), s1, s1 + t1.length(), 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(0.78f), s1 + t1.length() + 1, sp.length(), 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xDDFFFFFF), s1 + t1.length() + 1, sp.length(), 0);
            TextView tv = kit.text("", Ui.TEXT_BODY, Color.WHITE, false);
            tv.setText(sp);
            tv.setMaxLines(4);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.START | Gravity.BOTTOM);
            tv.setPadding(kit.dp(12), kit.dp(10), kit.dp(10), kit.dp(10));
            GradientDrawable g2 = new GradientDrawable(GradientDrawable.Orientation.TL_BR, fyC[q]);
            g2.setCornerRadius(kit.dp(Ui.MEDIUM));
            tv.setBackground(g2);
            LinearLayout.LayoutParams ql = kit.lp(kit.dp(136), kit.dp(116), 0);
            ql.setMarginEnd(kit.dp(8));
            ql.gravity = Gravity.TOP;
            fy.addView(tv, ql);
            Depth.card(tv);   // v24.5
            final int qq = fyAct[q];
            Sections.tag(tv, Sections.forFeedCard(qq));   // v16.7
            tv.setOnClickListener(x -> {
                if (qq == 0) ma.discoverScreen.openDiscover(false); else if (qq == 1) MoreUi.openRightNow(ma, true); else if (qq == 2) MoodJourney.moodJourney(ma);
                else if (qq == 3) ma.discoverScreen.openSoma(); else if (qq == 4) ma.discoverScreen.openReleaseRadar(); else if (qq == 5) ma.tasteProfileScreen.openTasteProfile(); else ma.identifyScreen.openIdentify();
            });
        }
        col.addView(fyHs);
        try {   // v13.3 Continue listening: long pieces left half way
            final List<PlayerService.Track> unf = LongResume.unfinished(ma);
            if (!unf.isEmpty()) {
                ma.pageKit.sectionTitle(col, "Continue listening");
                LinearLayout cl = new LinearLayout(ma);
                cl.setOrientation(LinearLayout.VERTICAL);
                col.addView(cl);
                for (int i = 0; i < Math.min(3, unf.size()); i++) cl.addView(ma.pageKit.trackRow(unf, i, true, false));
            }
        } catch (Throwable t) { AppLog.w("continue row", t); }
        ma.recentHost = new LinearLayout(ma);
        ma.recentHost.setOrientation(LinearLayout.VERTICAL);
        col.addView(ma.recentHost);
        ma.searchScreen.renderRecent();

        // Your sound: full songs on Audius in the styles he plays, a new order every day
        ma.pageKit.sectionTitle(col, "Your sound • full songs");
        LinearLayout yours = new LinearLayout(ma);
        yours.setOrientation(LinearLayout.VERTICAL);
        col.addView(yours);
        ma.pageKit.loadingLine(yours);
        ma.net.execute(() -> {
            String[] qs = YourSound.yourSoundQueries(ma, new String[]{"ambient", "drone", "meditation", "psychedelic", "space ambient", "binaural"});
            List<List<PlayerService.Track>> lists = new ArrayList<>();
            for (String q : qs) {
                try { lists.add(ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(q) + "&limit=15&app_name=Armusic")); }
                catch (Throwable t) { AppLog.w("yourSound " + q, t); }
            }
            List<PlayerService.Track> out = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < 15; i++) for (List<PlayerService.Track> l : lists) if (i < l.size() && seen.add(l.get(i).uri)) out.add(l.get(i));
            List<PlayerService.Track> ok;
            try { ok = Taste.allowed(ma, out); } catch (Throwable t) { ok = out; }
            java.util.Collections.shuffle(ok, new java.util.Random(Long.parseLong(Stats.day(System.currentTimeMillis()))));
            // v13.2: no short clips, and songs he hasn't heard come first
            List<PlayerService.Track> fresh = new ArrayList<>(), heard = new ArrayList<>();
            try {
                org.json.JSONObject counts = Stats.obj(ma, "counts");
                for (PlayerService.Track t : ok) {
                    if (t.duration > 0 && t.duration < 120000) continue;
                    (counts.optInt(t.uri) > 0 ? heard : fresh).add(t);
                }
                fresh.addAll(heard);
            } catch (Throwable t) { AppLog.w("yourSound order", t); fresh = ok; }
            final List<PlayerService.Track> fin = fresh;
            kit.ui.post(() -> {
                yours.removeAllViews();
                if (fin.isEmpty()) { yours.addView(ma.pageKit.emptyLine("Couldn't load. Pull up the Online tab again later.")); return; }
                ma.pageKit.addTracks(yours, fin, 8, true);
                if (fin.size() > 8) yours.addView(ma.pageKit.moreLink("See all", () -> ma.pageKit.openTrackList(Tr.t("Your sound"), fin)));
            });
        });

        // v13.2 Deep listening: long pieces (20 min and more) for focus, meditation and sleep
        ma.pageKit.sectionTitle(col, "Deep listening • 20+ min");
        LinearLayout deep = new LinearLayout(ma);
        deep.setOrientation(LinearLayout.VERTICAL);
        col.addView(deep);
        ma.pageKit.loadingLine(deep);
        ma.net.execute(() -> {
            String[] qs = {"ambient mix", "drone", "deep meditation", "sleep ambient", "binaural", "space music", "dark ambient"};
            List<PlayerService.Track> out = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String q : qs) {
                try {
                    for (PlayerService.Track t : ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(q) + "&limit=25&app_name=Armusic"))
                        if (t.duration >= 20 * 60000L && seen.add(t.uri)) out.add(t);
                } catch (Throwable t) { AppLog.w("deep " + q, t); }
            }
            List<PlayerService.Track> ok;
            try { ok = Taste.allowed(ma, out); } catch (Throwable t) { ok = out; }
            java.util.Collections.shuffle(ok, new java.util.Random(Long.parseLong(Stats.day(System.currentTimeMillis())) + 7));
            final List<PlayerService.Track> fin = ok;
            kit.ui.post(() -> {
                deep.removeAllViews();
                if (fin.isEmpty()) { deep.addView(ma.pageKit.emptyLine("Nothing long found right now")); return; }
                ma.pageKit.addTracks(deep, fin, 5, false);
                if (fin.size() > 5) deep.addView(ma.pageKit.moreLink("See all", () -> ma.pageKit.openTrackList(Tr.t("Deep listening"), fin)));
            });
        });

        ma.pageKit.sectionTitle(col, "Your genres");
        LinearLayout grid = new LinearLayout(ma);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        LinearLayout r = null;
        for (int i = 0; i < MainActivity.MY_GENRES.length; i++) {
            if (i % 2 == 0) { r = new LinearLayout(ma); grid.addView(r); }
            String[] g = MainActivity.MY_GENRES[i];
            int[] cc = MainActivity.MY_TILE[i % MainActivity.MY_TILE.length];
            TextView tile = kit.text(g[0], Ui.TEXT_SUBTITLE, Color.WHITE, true);
            tile.setGravity(Gravity.START | Gravity.BOTTOM);
            tile.setPadding(kit.dp(14), kit.dp(12), kit.dp(12), kit.dp(12));
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cc);
            gd.setCornerRadius(kit.dp(Ui.MEDIUM));
            tile.setBackground(gd);
            LinearLayout.LayoutParams tl = kit.lp(0, MainActivity.WC, 1); tile.setMinHeight(kit.dp(70));   // v17.3: grows instead of clipping a 2-line name
            tl.setMargins(i % 2 == 0 ? 0 : kit.dp(4), 0, i % 2 == 0 ? kit.dp(4) : 0, kit.dp(10));
            r.addView(tile, tl);
            tile.setOnClickListener(x -> openGenre(g[0], g[1]));
        }
        col.addView(grid);
        col.addView(ma.pageKit.moreLink("All genres", ma.browseFeed::openAllGenres));

        TextView trT = ma.pageKit.sectionTitle(col, "Trending on Audius • full songs");
        LinearLayout trending = new LinearLayout(ma);
        trending.setOrientation(LinearLayout.VERTICAL);
        col.addView(trending);
        ma.pageKit.loadingLine(trending);
        ma.pageKit.sectionTitle(col, "Hot playlists");
        LinearLayout pls = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Ambient & experimental albums • free");
        LinearLayout albumsRow = ma.pageKit.carousel(col);
        // v14.8: Free Floating Music shelf (ambient/drone netlabel on archive.org, free and legal)
        ma.pageKit.sectionTitle(col, "Free Floating Music • ambient label");
        LinearLayout ffmRow = ma.pageKit.carousel(col);
        ma.net.execute(() -> {
            try {
                List<MainActivity.Ent> f = ma.onlineSources.archiveAlbums("collection:(free-floating) AND mediatype:(audio)", 40);
                final List<MainActivity.Ent> ff = f;
                kit.ui.post(() -> { try { ma.pageKit.fillShelf(ffmRow, "browse.ffmRow", ff); } catch (Exception x) { AppLog.w("ffmShelf", x); } });
            } catch (Exception x) { AppLog.w("ffmShelf", x); }
        });
        ma.net.execute(() -> {
            List<PlayerService.Track> tr = ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/trending?limit=20&app_name=Armusic");
            kit.ui.post(() -> {
                trending.removeAllViews();
                if (tr.isEmpty()) { TextView e = kit.text("Couldn't load. Pull up the Online tab again later.", Ui.TEXT_SMALL, MainActivity.SUB, false); e.setPadding(kit.dp(16), 0, kit.dp(16), 0); trending.addView(e); }
                ma.pageKit.addTracks(trending, tr, 8, true);
                if (tr.size() > 8) trending.addView(ma.pageKit.moreLink("See all trending", () -> ma.pageKit.openTrackList("Trending now", tr)));
            });
        });
        ma.net.execute(() -> {
            List<MainActivity.Ent> p = ma.onlineSources.audiusPlaylists("https://api.audius.co/v1/playlists/trending?limit=15&app_name=Armusic");
            kit.ui.post(() -> { ma.pageKit.fillShelf(pls, "browse.pls", p); });
        });
        ma.net.execute(() -> {
            List<MainActivity.Ent> a = ma.onlineSources.archiveAlbums("collection:(netlabels) AND mediatype:(audio) AND subject:(ambient OR drone OR experimental OR psychedelic OR meditation)", 20);
            if (a.isEmpty()) a = ma.onlineSources.archiveAlbums("collection:(netlabels) AND mediatype:(audio)", 15);
            final List<MainActivity.Ent> fa = a;
            kit.ui.post(() -> { ma.pageKit.fillShelf(albumsRow, "browse.albumsRow", fa); });
        });

        ma.pageKit.fold(col, "Global charts", "Top 50, top artists and playlists • previews", fc -> {
            ma.pageKit.sectionTitle(fc, "Global Top 50 • previews");
            LinearLayout chart = new LinearLayout(ma);
            chart.setOrientation(LinearLayout.VERTICAL);
            fc.addView(chart);
            ma.pageKit.loadingLine(chart);
            ma.pageKit.sectionTitle(fc, "Top artists");
            LinearLayout topArt = ma.pageKit.carousel(fc);
            ma.net.execute(() -> {
                List<PlayerService.Track> tr = ma.onlineSources.deezerTracks(MainActivity.DZ + "chart/0/tracks?limit=50", null);
                List<MainActivity.Ent> ar = ma.onlineSources.deezerArtists(MainActivity.DZ + "chart/0/artists?limit=20");
                kit.ui.post(() -> {
                    chart.removeAllViews();
                    if (tr.isEmpty()) chart.addView(ma.pageKit.emptyLine("Couldn't load the charts"));
                    ma.pageKit.addTracks(chart, tr, 5, true);
                    if (tr.size() > 5) chart.addView(ma.pageKit.moreLink("See all 50", () -> ma.pageKit.openTrackList("Global Top 50", tr)));
                    ma.pageKit.fillShelf(topArt, "browse.topArt", ar);
                });
            });

            ma.pageKit.sectionTitle(fc, "Deezer playlists • previews");
            LinearLayout dzPl = ma.pageKit.carousel(fc);
            ma.net.execute(() -> {
                List<MainActivity.Ent> d = ma.onlineSources.deezerPlaylists(MainActivity.DZ + "chart/0/playlists?limit=15");
                kit.ui.post(() -> { ma.pageKit.fillShelf(dzPl, "browse.dzPl", d); });
            });
        });
        ma.pageKit.fold(col, "Persian", "Radio, artists, playlists and classics", fc -> {
            // v7.4 Persian: live radio (full songs), Deezer artists and playlists, Archive classics, Audius
            ma.pageKit.sectionTitle(fc, "Persian radio • live, full songs");
            LinearLayout faRadio = new LinearLayout(ma);
            faRadio.setOrientation(LinearLayout.VERTICAL);
            fc.addView(faRadio);
            ma.pageKit.loadingLine(faRadio);
            ma.net.execute(() -> {
                List<PlayerService.Track> st = ma.onlineSources.radioStations("https://de1.api.radio-browser.info/json/stations/search?language=persian&limit=60&hidebroken=true&order=votes&reverse=true", true);
                List<PlayerService.Track> ir = ma.onlineSources.radioStations("https://de1.api.radio-browser.info/json/stations/bycountrycodeexact/IR?limit=60&hidebroken=true&order=votes&reverse=true", true);
                java.util.Set<String> su = new java.util.HashSet<>();
                for (PlayerService.Track t : st) su.add(t.uri);
                for (PlayerService.Track t : ir) if (su.add(t.uri)) st.add(t);
                kit.ui.post(() -> {
                    faRadio.removeAllViews();
                    if (st.isEmpty()) faRadio.addView(ma.pageKit.emptyLine("Couldn't load stations"));
                    ma.pageKit.addTracks(faRadio, st, 6, false);
                    if (st.size() > 6) faRadio.addView(ma.pageKit.moreLink("All Persian stations", () -> ma.pageKit.openTrackList("Persian radio", st)));
                });
            });
            ma.pageKit.sectionTitle(fc, "Persian artists");
            LinearLayout faArt = ma.pageKit.carousel(fc);
            ma.net.execute(() -> {
                String[] names = {"Mohammad Reza Shajarian", "Googoosh", "Kayhan Kalhor", "Hossein Alizadeh", "Homayoun Shajarian", "Ebi",
                        "Dariush", "Mohsen Namjoo", "Hayedeh", "Sirvan Khosravi", "Mohsen Chavoshi", "Shahram Nazeri", "Kamkars", "Hamed Nikpay",
                        "Shadmehr Aghili", "Siavash Ghomayshi", "Farhad", "Reza Yazdani", "Mohsen Yeganeh", "Hossein Zamani"};
                List<MainActivity.Ent> found = java.util.Collections.synchronizedList(new ArrayList<>());
                MainActivity.Ent[] slot = new MainActivity.Ent[names.length];
                java.util.concurrent.CountDownLatch cd = new java.util.concurrent.CountDownLatch(names.length);
                for (int i = 0; i < names.length; i++) {
                    final int k = i;
                    AppExecutors.bg().execute(() -> {
                        try {
                            for (MainActivity.Ent e : ma.onlineSources.deezerArtists(MainActivity.DZ + "search/artist?limit=3&q=" + MainActivity.enc(names[k])))
                                if (Taste.close(e.name, names[k])) { slot[k] = e; break; }
                        } catch (Exception ignored) { AppLog.w("BrowseFeed/loadBrowse", ignored); }
                        cd.countDown();
                    });
                }
                try { cd.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception ignored) { AppLog.w("BrowseFeed/loadBrowse#2", ignored); }
                for (MainActivity.Ent e : slot) if (e != null) found.add(e);
                kit.ui.post(() -> { ma.pageKit.fillShelf(faArt, "browse.faArt", found); });
            });
            ma.pageKit.sectionTitle(fc, "Persian playlists • previews");
            LinearLayout faPl = ma.pageKit.carousel(fc);
            ma.net.execute(() -> {
                List<MainActivity.Ent> d = ma.onlineSources.deezerPlaylists(MainActivity.DZ + "search/playlist?limit=15&q=" + MainActivity.enc("persian"));
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (MainActivity.Ent e : d) ids.add(e.id);
                for (MainActivity.Ent e : ma.onlineSources.deezerPlaylists(MainActivity.DZ + "search/playlist?limit=15&q=" + MainActivity.enc("iranian"))) if (ids.add(e.id)) d.add(e);
                kit.ui.post(() -> { ma.pageKit.fillShelf(faPl, "browse.faPl", d); });
            });
            ma.pageKit.sectionTitle(fc, "Persian classics • full albums");
            LinearLayout faArch = ma.pageKit.carousel(fc);
            ma.net.execute(() -> {
                List<MainActivity.Ent> a = ma.onlineSources.archiveAlbums("(subject:\"persian music\" OR subject:\"iranian music\" OR subject:\"persian classical music\" OR subject:\"musique persane\") AND mediatype:(audio)", 20);
                kit.ui.post(() -> { ma.pageKit.fillShelf(faArch, "browse.faArch", a); });
            });
            ma.pageKit.sectionTitle(fc, "Persian on Audius • full songs");
            LinearLayout persian = new LinearLayout(ma);
            persian.setOrientation(LinearLayout.VERTICAL);
            fc.addView(persian);
            ma.pageKit.loadingLine(persian);
            ma.net.execute(() -> {
                List<PlayerService.Track> tr = ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=persian&limit=30&app_name=Armusic");
                kit.ui.post(() -> {
                    persian.removeAllViews();
                    ma.pageKit.addTracks(persian, tr, 6, false);
                    if (tr.size() > 6) persian.addView(ma.pageKit.moreLink("More Persian music", () -> openGenre("Persian", "persian")));
                });
            });
        });
    }

    void openAllGenres() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader(Tr.t("All genres"), null));
        LinearLayout grid = new LinearLayout(ma);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), 0);
        LinearLayout r = null;
        for (int i = 0; i < MainActivity.BROWSE.length; i++) {
            if (i % 2 == 0) { r = new LinearLayout(ma); grid.addView(r); }
            String[] g = MainActivity.BROWSE[i];
            TextView tile = kit.text(g[0], Ui.TEXT_SUBTITLE, Color.WHITE, true);
            tile.setGravity(Gravity.START | Gravity.BOTTOM);
            tile.setPadding(kit.dp(14), kit.dp(12), kit.dp(12), kit.dp(12));
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, MainActivity.TILE[i % MainActivity.TILE.length]);
            gd.setCornerRadius(kit.dp(Ui.MEDIUM));
            tile.setBackground(gd);
            LinearLayout.LayoutParams tl = kit.lp(0, MainActivity.WC, 1); tile.setMinHeight(kit.dp(70));   // v17.3: grows instead of clipping a 2-line name
            tl.setMargins(i % 2 == 0 ? 0 : kit.dp(4), 0, i % 2 == 0 ? kit.dp(4) : 0, kit.dp(10));
            r.addView(tile, tl);
            tile.setOnClickListener(x -> openGenre(g[0], g[1]));
        }
        col.addView(grid);
    }

    void openGenre(String name, String q) {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader(name, "Free and legal music"));
        String ag = OnlineSources.audiusGenre(q);
        ma.pageKit.sectionTitle(col, "Popular");
        LinearLayout pop = new LinearLayout(ma);
        pop.setOrientation(LinearLayout.VERTICAL);
        col.addView(pop);
        ma.pageKit.loadingLine(pop);
        ma.pageKit.sectionTitle(col, "Playlists");
        LinearLayout pls = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Albums");
        LinearLayout albs = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Creative Commons");
        LinearLayout cc = new LinearLayout(ma);
        cc.setOrientation(LinearLayout.VERTICAL);
        col.addView(cc);
        ma.pageKit.loadingLine(cc);
        int tok = ma.pageToken;
        ma.net.execute(() -> {
            List<PlayerService.Track> tr = ma.onlineSources.audiusTracks(ag != null
                    ? "https://api.audius.co/v1/tracks/trending?genre=" + MainActivity.enc(ag) + "&limit=30&app_name=Armusic"
                    : "https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(q) + "&limit=30&app_name=Armusic");
            kit.ui.post(() -> {
                pop.removeAllViews();
                if (tr.isEmpty()) pop.addView(ma.pageKit.emptyLine("Nothing here right now"));
                ma.pageKit.addTracks(pop, tr, 10, true);
                if (tr.size() > 10) pop.addView(ma.pageKit.moreLink("See all", () -> ma.pageKit.openTrackList(name, tr)));
            });
        });
        ma.net.execute(() -> {
            List<MainActivity.Ent> p = ma.onlineSources.audiusPlaylists("https://api.audius.co/v1/playlists/search?query=" + MainActivity.enc(q) + "&limit=15&app_name=Armusic");
            kit.ui.post(() -> { if (p.isEmpty()) pls.addView(ma.pageKit.emptyLine("No playlists")); for (MainActivity.Ent e : p) pls.addView(ma.pageKit.entCard(e)); });
        });
        ma.net.execute(() -> {
            List<MainActivity.Ent> a = ma.onlineSources.archiveAlbums("subject:(" + q + ") AND mediatype:(audio) AND -collection:(librivoxaudio) AND -collection:(oldtimeradio) AND -collection:(podcasts)", 15);
            kit.ui.post(() -> { if (a.isEmpty()) albs.addView(ma.pageKit.emptyLine("No albums")); for (MainActivity.Ent e : a) albs.addView(ma.pageKit.entCard(e)); });
        });
        ma.net.execute(() -> {
            List<PlayerService.Track> tr = ma.onlineSources.jamendoTracks("q=" + MainActivity.enc(q));
            tr.addAll(ma.onlineSources.ccmixterTracks("tags=" + MainActivity.enc(q.replace(" ", "_"))));
            kit.ui.post(() -> {
                cc.removeAllViews();
                if (tr.isEmpty()) cc.addView(ma.pageKit.emptyLine("Nothing here right now"));
                ma.pageKit.addTracks(cc, tr, 10, false);
                if (tr.size() > 10) cc.addView(ma.pageKit.moreLink("See all", () -> ma.pageKit.openTrackList(name + " • CC", tr)));
            });
        });
    }
}
