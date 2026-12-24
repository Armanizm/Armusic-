package com.arman.musicplayer;

import android.os.Environment;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Podcasts & audiobooks: spoken stack, episode lists/tools, subscriptions, iTunes podcast lookups.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class SpokenScreen {
    final MainActivity ma; final UiKit kit;

    SpokenScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    void useStack(boolean spoken) { useStack(spoken ? 2 : 0); }

    void useStack(int m) {
        if (ma.musicPages == null) { ma.musicPages = ma.pages; ma.musicHost = ma.pageHost; }
        ma.pages = m == 2 ? ma.spokenPages : m == 3 ? ma.focusPages : ma.musicPages;
        ma.pageHost = m == 2 ? ma.spokenHost : m == 3 ? ma.focusHost : ma.musicHost;
    }

    boolean inSpoken() { return ma.pages == ma.spokenPages; }

    View buildSpoken() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);
        LinearLayout sr = new LinearLayout(ma);
        sr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        LinearLayout box = new LinearLayout(ma);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(kit.round(MainActivity.CARD, Ui.MEDIUM));
        box.setPadding(kit.dp(14), 0, kit.dp(4), 0);
        box.addView(kit.icon(R.drawable.ic_search, Ui.ICON_M, MainActivity.SUB));
        ma.spokenInput = kit.input("Podcasts, audiobooks or an RSS link");
        ma.spokenInput.setBackground(null);
        ma.spokenInput.setPadding(kit.dp(10), kit.dp(12), kit.dp(10), kit.dp(12));
        ma.spokenInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(ma.spokenInput, kit.lp(0, MainActivity.WC, 1));
        ImageView clear = kit.icon(R.drawable.ic_close, 36, MainActivity.SUB);
        clear.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        clear.setOnClickListener(x -> { ma.spokenInput.setText(""); ma.hideKeyboard(ma.spokenInput); while (ma.pages.size() > 1) ma.pageKit.popPage(); });
        box.addView(clear);
        sr.addView(box, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        v.addView(sr);
        useStack(false);
        ma.spokenHost = new FrameLayout(ma);
        v.addView(ma.spokenHost, kit.lp(MainActivity.MP, 0, 1));
        useStack(true);
        ma.pageKit.newPage();
        useStack(false);
        ma.spokenInput.setOnEditorActionListener((tv, a, e) -> {
            String q = ma.spokenInput.getText().toString().trim();
            if (!q.isEmpty()) { ma.hideKeyboard(ma.spokenInput); ma.searchScreen.openSearch(q); }
            return true;
        });
        return v;
    }

    void loadSpoken() {
        LinearLayout col = (LinearLayout) ((ScrollView) ma.spokenPages.get(0)).getChildAt(0);
        col.removeAllViews();
        ma.pageKit.shelfRetry = this::loadSpoken;   // v21.6: "tap to retry" on a shelf that failed
        LinearLayout tools = new LinearLayout(ma);
        tools.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(4));
        TextView bm = kit.pill("Bookmarks", false);
        bm.setTextSize(Ui.TEXT_SMALL);
        TextView link = kit.pill("+ Add by RSS link", false);
        link.setTextSize(Ui.TEXT_SMALL);
        TextView dls = kit.pill("⬇ Downloaded", false);
        dls.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams tl = kit.lp(MainActivity.WC, MainActivity.WC, 0); tl.setMarginEnd(kit.dp(8));
        TextView opml = kit.pill("Import / export (OPML)", false);   // v22.8
        opml.setTextSize(Ui.TEXT_SMALL);
        tools.addView(dls, tl); tools.addView(bm, tl); tools.addView(link, tl); tools.addView(opml);
        opml.setOnClickListener(v -> opmlMenu());
        HorizontalScrollView ths = new HorizontalScrollView(ma);
        ths.setHorizontalScrollBarEnabled(false);
        ths.addView(tools);
        col.addView(ths);
        dls.setOnClickListener(v -> openDownloadedEpisodes());
        bm.setOnClickListener(v -> ma.nowPlayingUi.showBookmarks());
        link.setOnClickListener(v -> { Tr.text(ma.spokenInput, "https://"); ma.spokenInput.setSelection(8); ma.spokenInput.requestFocus(); ma.showKeyboard(ma.spokenInput); });
        ma.contHost = new LinearLayout(ma);
        ma.contHost.setOrientation(LinearLayout.VERTICAL);
        col.addView(ma.contHost);
        renderContinue();
        ma.pageKit.sectionTitle(col, "Browse");
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(ma);
        chips.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(4));
        String[][] cats = {{"روانشناسی", "روانشناسی"}, {"تاریخ", "تاریخ"}, {"داستان", "داستان"}, {"کسب و کار", "کسب و کار"},
                {"فلسفه", "فلسفه"}, {"سلامت", "سلامت"}, {"Tech", "technology"}, {"History", "history"}, {"Science", "science"}, {"Comedy", "comedy"}, {"True crime", "true crime"}};
        for (String[] c : cats) {
            TextView ch = kit.pill(c[0], false);
            ch.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            chips.addView(ch, l);
            ch.setOnClickListener(x -> { ma.spokenInput.setText(c[1]); ma.searchScreen.openSearch(c[1]); });
        }
        hs.addView(chips);
        col.addView(hs);
        List<MainActivity.Ent> mine = followedPodcasts();
        if (!mine.isEmpty()) {
            ma.pageKit.sectionTitle(col, "Your podcasts");
            LinearLayout myPods = ma.pageKit.carousel(col);
            for (MainActivity.Ent e : mine) myPods.addView(ma.pageKit.entCard(e));
            ma.pageKit.sectionTitle(col, "New episodes");
            LinearLayout fresh = new LinearLayout(ma);
            fresh.setOrientation(LinearLayout.VERTICAL);
            col.addView(fresh);
            ma.pageKit.loadingLine(fresh);
            ma.net.execute(() -> {
                List<PlayerService.Track> all = new ArrayList<>();
                for (MainActivity.Ent e : mine) all.addAll(MainActivity.podcastEpisodes(e, 3));
                java.util.Collections.sort(all, (a, b) -> Long.compare(b.dateAdded, a.dateAdded));
                kit.ui.post(() -> {
                    fresh.removeAllViews();
                    if (all.isEmpty()) { fresh.addView(ma.pageKit.emptyLine("Couldn't load new episodes")); return; }
                    ma.pageKit.addTracks(fresh, all, 8, false);
                    if (all.size() > 8) fresh.addView(ma.pageKit.moreLink("See all", () -> ma.pageKit.openTrackList("New episodes", all)));
                });
            });
        }
        // v21.6: well-known Persian shows, found by name and kept for a week
        ma.pageKit.sectionTitle(col, "Popular Persian podcasts");
        LinearLayout popFa = ma.pageKit.carousel(col);
        ma.net.execute(() -> {
            List<MainActivity.Ent> l = PersianPods.curated(ma);
            kit.ui.post(() -> { ma.pageKit.fillShelf(popFa, "spoken.popFa", l); });
        });
        ma.pageKit.sectionTitle(col, "Persian podcasts • full episodes");
        LinearLayout faPods = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Top podcasts");
        LinearLayout topPods = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Persian audiobooks • free");
        LinearLayout faBooks = ma.pageKit.carousel(col);
        ma.pageKit.sectionTitle(col, "Classic audiobooks • LibriVox");
        LinearLayout lvBooks = ma.pageKit.carousel(col);
        ma.net.execute(() -> {
            List<MainActivity.Ent> fa = PersianPods.merge(PersianPods.merge(itunesPodcasts("https://itunes.apple.com/search?media=podcast&limit=20&term=" + MainActivity.enc("پادکست فارسی")),
                    PersianPods.gpodder("پادکست")),   // v21.6: + gpodder.net directory
                    PodDirs.fyydHot("fa"));   // v22.8: + what's popular in Persian on fyyd
            List<MainActivity.Ent> tp = topPodcasts("us");
            kit.ui.post(() -> {
                ma.pageKit.fillShelf(faPods, "spoken.faPods", fa);
                ma.pageKit.fillShelf(topPods, "spoken.topPods", tp);
            });
        });
        ma.net.execute(() -> {
            List<MainActivity.Ent> fb = ma.searchScreen.audiobooks("(\"کتاب صوتی\") AND mediatype:(audio)", 20);
            List<MainActivity.Ent> lb = ma.searchScreen.audiobooks("collection:(librivoxaudio) AND language:(english)", 20);
            kit.ui.post(() -> {
                ma.pageKit.fillShelf(faBooks, "spoken.faBooks", fb);
                ma.pageKit.fillShelf(lvBooks, "spoken.lvBooks", lb);
            });
        });
    }

    void openDownloadedEpisodes() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Downloaded", "Saved in Podcasts/Armusic • plays offline"));
        List<PlayerService.Track> list = new ArrayList<>();
        try {
            java.io.File root = new java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PODCASTS), "Armusic");
            java.io.File[] shows = root.listFiles();
            if (shows != null) for (java.io.File d : shows) {
                java.io.File[] fs = d.listFiles();
                if (fs == null) continue;
                for (java.io.File f : fs) {
                    if (!f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".mp3") || f.length() < 10000) continue;
                    String title = f.getName().substring(0, f.getName().length() - 4);
                    PlayerService.Track t = new PlayerService.Track(title, d.getName(), Uri.fromFile(f).toString(), false);
                    t.album = d.getName(); t.artist = d.getName(); t.source = "Podcast"; t.dateAdded = f.lastModified();
                    list.add(t);
                }
            }
        } catch (Exception ignored) { AppLog.w("SpokenScreen/openDownloadedEpisodes", ignored); }
        java.util.Collections.sort(list, (a, b) -> Long.compare(b.dateAdded, a.dateAdded));
        if (list.isEmpty()) {
            col.addView(ma.pageKit.emptyLine(Build.VERSION.SDK_INT >= 33 && !ma.libraryLoader.has("android.permission.READ_MEDIA_AUDIO")
                    ? "Allow music access to see downloads" : "Nothing downloaded yet. Tap ⬇ on an episode or chapter."));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            View row = ma.pageKit.trackRow(list, i, false, false);
            row.setOnLongClickListener(x -> {
                PlayerService.Track t = list.get(idx);
                ma.new SBuilder(ma).setTitle("Delete download?").setMessage(t.title)
                        .setPositiveButton("Delete", (d, w) -> {
                            try { new java.io.File(Uri.parse(t.uri).getPath()).delete(); } catch (Exception ignored) { AppLog.w("SpokenScreen/openDownloadedEpisodes#2", ignored); }
                            ma.pageKit.popPage(); openDownloadedEpisodes();
                        }).setNegativeButton("Cancel", null).show();
                return true;
            });
            col.addView(row);
        }
        TextView hint = kit.text("Long-press an episode to delete it.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        hint.setPadding(kit.dp(16), kit.dp(10), kit.dp(16), 0);
        col.addView(hint);
    }

    void episodeInfo(PlayerService.Track t) {
        String d = t.desc == null ? "" : t.desc;
        CharSequence body = d.isEmpty() ? "No show notes for this episode." :
                android.text.Html.fromHtml(d, android.text.Html.FROM_HTML_MODE_COMPACT);
        TextView tv = kit.text("", Ui.TEXT_BODY, MainActivity.TXT, false);
        tv.setText(body);
        tv.setPadding(kit.dp(24), kit.dp(10), kit.dp(24), kit.dp(10));
        tv.setTextIsSelectable(true);
        tv.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        ScrollView sv = new ScrollView(ma);
        sv.addView(tv);
        ma.new SBuilder(ma).setTitle(t.title).setView(sv).setPositiveButton("Close", null).show();
    }

    void renderContinue() {
        if (ma.contHost == null) return;
        ma.contHost.removeAllViews();
        List<PlayerService.Track> cont = new ArrayList<>();
        android.content.SharedPreferences ppos = ma.getSharedPreferences("podpos", MainActivity.MODE_PRIVATE);
        for (PlayerService.Track t : PlayerService.tracksFromJson(ma.prefs.getString("recentSpoken", "[]")))
            if (ppos.getInt(t.uri, 0) > 0 && cont.size() < 5) cont.add(t);
        if (cont.isEmpty()) return;
        ma.pageKit.sectionTitle(ma.contHost, "Continue listening");
        for (PlayerService.Track t : cont) {
            List<PlayerService.Track> one = new ArrayList<>(); one.add(t);
            ma.contHost.addView(ma.pageKit.trackRow(one, 0, true, false));
        }
    }

    void openSpokenSearch(String q) {
        ma.searchScreen.addRecent(q);
        while (ma.pages.size() > 1) ma.pageKit.popPage();
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("“" + q + "”", "Podcasts from Apple Podcasts, gpodder and fyyd • free audiobooks from Archive.org"));
        LinearLayout body = new LinearLayout(ma);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);
        ma.pageKit.loadingLine(body);
        int tok = ma.pageToken;
        // v22.9: the three directories and Archive.org are asked side by side; each answer shows as it arrives,
        // so one slow source no longer holds the page on the loading rows
        final List<MainActivity.Ent> p = new ArrayList<>(), b = new ArrayList<>();
        final int[] done = {0};
        final int total = 4;
        Runnable render = () -> {
            if (tok != ma.pageToken) return;
            if (p.isEmpty() && b.isEmpty() && done[0] < total) return;   // keep the loading rows until something comes
            body.removeAllViews();
            if (p.isEmpty() && b.isEmpty()) { body.addView(ma.pageKit.emptyState(R.drawable.ic_search, "Nothing found. Try other words.", null, null)); return; }
            if (!p.isEmpty()) {
                ma.pageKit.sectionTitle(body, "Podcasts");
                for (MainActivity.Ent e : p) body.addView(ma.artistPages.artistRow(e));
            }
            if (!b.isEmpty()) {
                ma.pageKit.sectionTitle(body, "Audiobooks • free");
                for (MainActivity.Ent e : b) body.addView(ma.artistPages.artistRow(e));
            }
        };
        java.util.function.Consumer<List<MainActivity.Ent>> addPods = l -> kit.ui.post(() -> {
            List<MainActivity.Ent> m = PersianPods.merge(p, l);   // first answer keeps its order, later ones add only new shows
            p.clear(); p.addAll(m); done[0]++; render.run();
        });
        ma.net.execute(Net.fast(() -> addPods.accept(itunesPodcasts("https://itunes.apple.com/search?media=podcast&limit=30&term=" + MainActivity.enc(q)))));
        ma.net.execute(Net.fast(() -> addPods.accept(PersianPods.gpodder(q))));
        ma.net.execute(Net.fast(() -> addPods.accept(PodDirs.fyydSearch(q))));
        ma.net.execute(Net.fast(() -> {
            List<MainActivity.Ent> l = ma.searchScreen.audiobooks("(" + q + ") AND mediatype:(audio) AND (collection:(librivoxaudio) OR subject:(audiobook) OR subject:(\"کتاب صوتی\") OR title:(\"کتاب صوتی\"))", 25);
            kit.ui.post(() -> { b.addAll(l); done[0]++; render.run(); });
        }));
        kit.ui.postDelayed(() -> { if (done[0] < total) { done[0] = total; render.run(); } }, 10000);
    }

    // ---------- podcasts (Apple Podcasts directory + the show's own RSS feed) ----------
    List<MainActivity.Ent> itunesPodcasts(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("results");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String feed = o.optString("feedUrl", "");
                if (feed.isEmpty()) continue;
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = feed;
                e.name = o.optString("collectionName"); e.sub = o.optString("artistName");
                e.art = o.optString("artworkUrl600", o.optString("artworkUrl100", null));
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("SpokenScreen/itunesPodcasts", ignored); }
        return out;
    }

    List<MainActivity.Ent> topPodcasts(String country) {
        try {
            JSONArray en = new JSONObject(MainActivity.get("https://itunes.apple.com/" + country + "/rss/toppodcasts/limit=20/json")).getJSONObject("feed").getJSONArray("entry");
            StringBuilder ids = new StringBuilder();
            for (int i = 0; i < en.length(); i++) {
                String id = en.getJSONObject(i).getJSONObject("id").getJSONObject("attributes").optString("im:id");
                if (!id.isEmpty()) { if (ids.length() > 0) ids.append(','); ids.append(id); }
            }
            return itunesPodcasts("https://itunes.apple.com/lookup?id=" + ids);
        } catch (Exception e) { return new ArrayList<>(); }
    }

    static long parseDur(String d) {
        if (d == null) return 0;
        d = d.trim();
        try {
            if (d.contains(":")) {
                long t = 0;
                for (String p : d.split(":")) t = t * 60 + Long.parseLong(p.trim().split("\\.")[0]);
                return t * 1000;
            }
            return (long) (Double.parseDouble(d) * 1000);
        } catch (Exception e) { return 0; }
    }

    static java.io.InputStream openFollow(String u) throws Exception {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "Armusic/3.4 (Android)");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                u = new URL(new URL(u), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            return c.getInputStream();
        }
        throw new Exception("too many redirects");
    }

    void episodeTools(LinearLayout host, List<PlayerService.Track> all, boolean podcast) {
        LinearLayout bar = new LinearLayout(ma);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(6));
        EditText q = new EditText(ma);
        q.setHint(podcast ? "Search episodes" : "Search chapters");
        q.setSingleLine(true);
        q.setTextSize(Ui.TEXT_BODY);
        q.setTextColor(MainActivity.TXT); q.setHintTextColor(MainActivity.SUB);
        q.setBackground(kit.round(MainActivity.CARD, Ui.MEDIUM));
        q.setPadding(kit.dp(14), kit.dp(8), kit.dp(14), kit.dp(8));
        bar.addView(q, kit.lp(0, MainActivity.WC, 1));
        host.addView(bar);
        LinearLayout opts = new LinearLayout(ma);
        opts.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
        final boolean[] rev = {false}, hide = {false};
        TextView order = kit.pill(podcast ? "Newest first" : "In order", false);
        order.setTextSize(Ui.TEXT_SMALL);
        TextView hp = kit.pill("Hide played", false);
        hp.setTextSize(Ui.TEXT_SMALL);
        TextView dlAll = kit.pill("⬇ Download unplayed", false);
        dlAll.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams ol = kit.lp(MainActivity.WC, MainActivity.WC, 0); ol.setMarginEnd(kit.dp(8));
        opts.addView(order, ol); opts.addView(hp, ol); opts.addView(dlAll);
        HorizontalScrollView os = new HorizontalScrollView(ma);
        os.setHorizontalScrollBarEnabled(false);
        os.addView(opts);
        host.addView(os);
        LinearLayout rows = new LinearLayout(ma);
        rows.setOrientation(LinearLayout.VERTICAL);
        host.addView(rows);
        final List<PlayerService.Track> shown = new ArrayList<>();
        android.content.SharedPreferences played = ma.getSharedPreferences("played", MainActivity.MODE_PRIVATE);
        Runnable render = () -> {
            String f = q.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            shown.clear();
            for (PlayerService.Track t : all) {
                if (!f.isEmpty() && !t.title.toLowerCase(java.util.Locale.ROOT).contains(f)) continue;
                if (hide[0] && played.getBoolean(t.uri, false)) continue;
                shown.add(t);
            }
            if (rev[0]) java.util.Collections.reverse(shown);
            rows.removeAllViews();
            if (shown.isEmpty()) rows.addView(ma.pageKit.emptyLine("Nothing matches"));
            List<PlayerService.Track> snap = new ArrayList<>(shown);
            ma.pageKit.addTracks(rows, snap, Math.min(snap.size(), 150), true);
        };
        ma.lastEpRender = render;
        order.setOnClickListener(v -> {
            rev[0] = !rev[0];
            order.setText(podcast ? (rev[0] ? "Oldest first" : "Newest first") : (rev[0] ? "Reversed" : "In order"));
            kit.setPill(order, rev[0]);
            render.run();
        });
        hp.setOnClickListener(v -> { hide[0] = !hide[0]; kit.setPill(hp, hide[0]); render.run(); });
        dlAll.setOnClickListener(v -> {
            int n = 0;
            for (PlayerService.Track t : shown) {
                java.io.File ef = PlayerService.epFile(t);
                if (played.getBoolean(t.uri, false) || (ef != null && ef.exists()) || !ma.trackMenu.canDownload(t)) continue;
                if (n >= 20) break;
                ma.trackMenu.download(t, false); n++;
            }
            ma.toast(n == 0 ? "Nothing new to download" : "Downloading " + n + (n == 20 ? " (first 20)" : "") + " to Podcasts/Armusic");
        });
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
            public void onTextChanged(CharSequence a, int b, int c, int d) {}
            public void afterTextChanged(android.text.Editable a) { render.run(); }
        });
        render.run();
    }

    void bookActions(LinearLayout col, MainActivity.Ent e, List<PlayerService.Track> tracks) {
        LinearLayout r = new LinearLayout(ma);
        r.setGravity(Gravity.CENTER);
        r.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(6));
        TextView cont = kit.pill("▶ Continue", true);
        TextView start = kit.pill("From the start", false);
        LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
        r.addView(cont, l); r.addView(start);
        col.addView(r);
        cont.setOnClickListener(x -> {
            if (tracks.isEmpty()) return;
            String last = ma.getSharedPreferences("bookch", MainActivity.MODE_PRIVATE).getString(e.name, "");
            int idx = 0;
            for (int i = 0; i < tracks.size(); i++) if (tracks.get(i).uri.equals(last)) idx = i;
            PlaybackState.get().setShuffle(false);
            PlayerService.playQueue(ma, new ArrayList<>(tracks), idx);
        });
        start.setOnClickListener(x -> { if (!tracks.isEmpty()) { PlaybackState.get().setShuffle(false); PlayerService.playQueue(ma, new ArrayList<>(tracks), 0); } });
    }

    void podcastActions(LinearLayout col, MainActivity.Ent e, List<PlayerService.Track> tracks) {
        LinearLayout r = new LinearLayout(ma);
        r.setGravity(Gravity.CENTER);
        r.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(6));
        TextView latest = kit.pill("▶ Play latest", true);
        TextView oldest = kit.pill("From the first episode", false);
        TextView sub = kit.pill(isSubscribed(e) ? "Following" : "+ Follow", isSubscribed(e));
        LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
        r.addView(latest, l); r.addView(oldest, l); r.addView(sub);
        col.addView(r);
        LinearLayout r2 = new LinearLayout(ma);   // v24.2: this show's own speed and intro/outro skipping
        r2.setGravity(Gravity.CENTER);
        r2.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
        TextView set = kit.pill("Podcast settings", false);
        r2.addView(set);
        col.addView(r2);
        set.setOnClickListener(x -> ma.podcastUi.settings(e.name));
        latest.setOnClickListener(x -> { if (!tracks.isEmpty()) PlayerService.playQueue(ma, new ArrayList<>(tracks), 0); });
        oldest.setOnClickListener(x -> {
            if (tracks.isEmpty()) return;
            List<PlayerService.Track> rev = new ArrayList<>(tracks);
            java.util.Collections.reverse(rev);
            PlayerService.playQueue(ma, rev, 0);
        });
        sub.setOnClickListener(x -> {
            boolean now = toggleSubscribe(e);
            sub.setText(now ? "Following" : "+ Follow");
            kit.setPill(sub, now);
            ma.toast(now ? "Added to your podcasts on the Online tab" : "Removed from your podcasts");
        });
    }

    List<MainActivity.Ent> followedPodcasts() {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(ma.prefs.getString("pods", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = o.optString("feed");
                e.name = o.optString("name"); e.sub = o.optString("by"); e.art = o.optString("art", null);
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("SpokenScreen/followedPodcasts", ignored); }
        return out;
    }

    boolean isSubscribed(MainActivity.Ent e) {
        for (MainActivity.Ent f : followedPodcasts()) if (f.id.equals(e.id)) return true;
        return false;
    }

    boolean toggleSubscribe(MainActivity.Ent e) {
        boolean was = isSubscribed(e);
        JSONArray out = new JSONArray();
        try {
            if (!was) {
                JSONObject o = new JSONObject();
                o.put("feed", e.id); o.put("name", e.name); o.put("by", e.sub); if (e.art != null) o.put("art", e.art);
                out.put(o);
            }
            JSONArray a = new JSONArray(ma.prefs.getString("pods", "[]"));
            for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("feed").equals(e.id)) out.put(a.getJSONObject(i));
        } catch (Exception ignored) { AppLog.w("SpokenScreen/toggleSubscribe", ignored); }
        ma.prefs.edit().putString("pods", out.toString()).apply();
        PodcastCheckJob.schedule(ma);
        if (!was) AppExecutors.bg().execute(() -> PodcastCheckJob.check(ma));
        return !was;
    }

    // ---------- v22.8: OPML import / export ----------
    void opmlMenu() {
        ma.new SBuilder(ma).setTitle("Podcast subscriptions")
                .setItems(new String[]{"Import from another app (OPML)", "Export my podcasts (OPML)"}, (d, w) -> {
                    if (w == 0) {
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*");
                        try { ma.startActivityForResult(i, MainActivity.REQ_OPML_IN); } catch (Exception e) { ma.toast("No file picker available"); }
                    } else {
                        if (followedPodcasts().isEmpty()) { ma.toast("You don't follow any podcasts yet"); return; }
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE)
                                .setType("text/x-opml").putExtra(android.content.Intent.EXTRA_TITLE, "armusic-podcasts.opml");
                        try { ma.startActivityForResult(i, MainActivity.REQ_OPML_OUT); } catch (Exception e) { ma.toast("No file picker available"); }
                    }
                }).show();
    }

    void importOpml(android.net.Uri u) {
        AppExecutors.bg().execute(() -> {
            int added = 0, total = 0;
            try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n; long max = 4L << 20;
                while (in != null && (n = in.read(b)) > 0 && bo.size() < max) bo.write(b, 0, n);
                List<MainActivity.Ent> l = PodDirs.parseOpml(bo.toString("UTF-8"));
                total = l.size();
                java.util.Set<String> have = new java.util.HashSet<>();
                for (MainActivity.Ent f : followedPodcasts()) have.add(PersianPods.key(f.id));
                JSONArray a = new JSONArray(ma.prefs.getString("pods", "[]"));
                for (MainActivity.Ent e : l) {
                    if (!have.add(PersianPods.key(e.id))) continue;
                    JSONObject o = new JSONObject();
                    o.put("feed", e.id); o.put("name", e.name); o.put("by", e.sub == null ? "" : e.sub); if (e.art != null) o.put("art", e.art);
                    a.put(o); added++;
                }
                if (added > 0) ma.prefs.edit().putString("pods", a.toString()).apply();
            } catch (Exception x) { AppLog.w("OPML import", x); }
            final int fa = added, ft = total;
            kit.ui.post(() -> {
                if (ft == 0) { ma.toast("No podcasts found in this file"); return; }
                ma.toast(fa == 0 ? "You already follow all of them" : ("Added " + fa + " podcasts"));
                if (fa > 0) { PodcastCheckJob.schedule(ma); AppExecutors.bg().execute(() -> PodcastCheckJob.check(ma)); }
            });
        });
    }

    void exportOpml(android.net.Uri u) {
        String xml = PodDirs.buildOpml(followedPodcasts());
        try (java.io.OutputStream o = ma.getContentResolver().openOutputStream(u)) {
            if (o == null) throw new java.io.IOException("no stream");
            o.write(xml.getBytes("UTF-8"));
            ma.toast("Exported " + followedPodcasts().size() + " podcasts");
        } catch (Exception e) { AppLog.w("OPML export", e); ma.toast("Couldn't save the file"); }
    }
}
