package com.arman.musicplayer;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Discover weekly, SomaFM, release radar, song radio, mood mixes, similar songs.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class DiscoverScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    DiscoverScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- v7.1 Discover Weekly: new songs from artists linked to his taste, renewed every Saturday ----------
    static String weekKey() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int back = (cal.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.SATURDAY + 7) % 7;
        cal.add(java.util.Calendar.DAY_OF_MONTH, -back);
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(cal.getTime());
    }

    void openDiscover(boolean fresh) {
        android.content.SharedPreferences sp = ma.getSharedPreferences("taste", MainActivity.MODE_PRIVATE);
        String wk = weekKey();
        if (!fresh && wk.equals(sp.getString("dwWeek", ""))) {
            List<PlayerService.Track> saved = PlayerService.tracksFromJson(sp.getString("dwTracks", "[]"));
            if (!saved.isEmpty()) { showDiscover(saved); return; }
        }
        ma.smartMixes.withTaste(null, 20, m -> {
            ma.toast("Finding new music for you…");
            final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
            ma.net.execute(() -> {
                java.util.Random r = new java.util.Random(Long.parseLong(wk) + (fresh ? System.currentTimeMillis() : 0));
                java.util.Set<String> have = new java.util.HashSet<>();
                for (PlayerService.Track t : lib) have.add(Taste.norm(t.artist) + "|" + Taste.norm(t.title));
                JSONObject skips = Stats.obj(ma, "skips");
                List<PlayerService.Track> dz = new ArrayList<>(), au = new ArrayList<>();
                for (String a : Taste.discoverArtists(ma, m, 18)) {
                    if (dz.size() >= 30) break;
                    try {
                        JSONArray hits = new JSONObject(MainActivity.get(MainActivity.DZ + "search/artist?limit=3&q=" + MainActivity.enc(a))).optJSONArray("data");
                        long id = -1;
                        if (hits != null) for (int i = 0; i < hits.length(); i++)
                            if (Taste.close(hits.getJSONObject(i).optString("name"), a)) { id = hits.getJSONObject(i).optLong("id"); break; }
                        if (id <= 0) continue;
                        List<PlayerService.Track> top = ma.onlineSources.deezerTracks(MainActivity.DZ + "artist/" + id + "/top?limit=8", null);
                        java.util.Collections.shuffle(top, r);
                        int took = 0;
                        for (PlayerService.Track t : top) {
                            if (took >= 2) break;
                            if (have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title)) || skips.optInt(t.uri) >= 5) continue;
                            t.desc = "Because you like artists close to " + a;
                            dz.add(t); took++;
                        }
                    } catch (Exception x11) { AppLog.w("discover", x11); }
                }
                // full-length songs on Audius in his strongest moods
                List<String> tags = Taste.topTags(Taste.profile(Taste.cache(ma), m, lib), 3);
                for (String tg : tags) {   // v8.6: netlabels and Jamendo too
                    for (PlayerService.Track t : ma.onlineSources.archiveTracks(tg, 2, 1, r))
                        if (!have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title)) && skips.optInt(t.uri) < 3) au.add(t);
                    List<PlayerService.Track> jm = ma.onlineSources.jamendoTracks(tg, 20);
                    java.util.Collections.shuffle(jm, r);
                    for (int q = 0; q < Math.min(2, jm.size()); q++) if (skips.optInt(jm.get(q).uri) < 3) au.add(jm.get(q));
                }
                for (String tg : tags) {
                    List<PlayerService.Track> found = ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(tg) + "&limit=25&app_name=Armusic");
                    java.util.Collections.shuffle(found, r);
                    int took = 0;
                    for (PlayerService.Track t : found) {
                        if (took >= 4) break;
                        if (t.duration < 90000 || Taste.junkTrack(t) || have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title)) || skips.optInt(t.uri) >= 3) continue;
                        au.add(t); took++;
                    }
                }
                List<PlayerService.Track> out0 = new ArrayList<>();
                int i = 0, j = 0;
                List<PlayerService.Track> dzA = Taste.allowed(ma, dz), auA = Taste.allowed(ma, au);
                dz.clear(); dz.addAll(dzA); au.clear(); au.addAll(auA);
                while (i < dz.size() || j < au.size()) {   // 2 discoveries, then 1 full song
                    if (i < dz.size()) out0.add(dz.get(i++));
                    if (i < dz.size()) out0.add(dz.get(i++));
                    if (j < au.size()) out0.add(au.get(j++));
                }
                final List<PlayerService.Track> out = out0;
                if (!out.isEmpty()) sp.edit().putString("dwWeek", wk).putString("dwTracks", PlayerService.tracksToJson(out).toString()).apply();
                kit.ui.post(() -> {
                    if (out.isEmpty()) { ma.toast("Couldn't reach the music services. Check your connection and try again"); return; }
                    showDiscover(out);
                });
            });
        });
    }

    void openSoma() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Ambient radio", "SomaFM • commercial-free, listener-supported"));
        TextView heard = kit.pill("♥ Heard on radio", false);   // v11.0
        heard.setTextSize(Ui.TEXT_SMALL);
        LinearLayout hr = new LinearLayout(ma); hr.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(6));
        hr.addView(heard);
        col.addView(hr);
        heard.setOnClickListener(x -> MoreUi.openHeard(ma));
        final LinearLayout host = new LinearLayout(ma);
        host.setOrientation(LinearLayout.VERTICAL);
        col.addView(host);
        ma.pageKit.loadingLine(host);
        ma.net.execute(() -> {
            JSONArray arr = null;
            try { arr = new JSONObject(MainActivity.get("https://somafm.com/channels.json")).optJSONArray("channels"); } catch (Exception x11) { AppLog.w("openSoma", x11); }
            final JSONArray fa = arr;
            kit.ui.post(() -> renderSoma(host, fa));
        });
    }

    /** Score: how well a station's genre and blurb fit his ambient/psychedelic taste, plus how much he has listened to it. */
    double somaScore(JSONObject c, JSONObject plays) {
        String g = (c.optString("genre") + " " + c.optString("description") + " " + c.optString("title")).toLowerCase(java.util.Locale.ROOT);
        double sc = 0;
        for (String k : MainActivity.SOMA_LIKE) if (g.contains(k)) sc += k.equals("ambient") || k.equals("drone") || k.equals("space") ? 3 : 1;
        if (g.contains("holiday") || g.contains("news") || g.contains("spoken") || g.contains("metal") || g.contains("scanner")) sc -= 6;
        sc += Math.sqrt(plays.optInt(c.optString("id"))) * 2;
        sc += Math.log10(1 + c.optDouble("listeners", 0)) * 0.3;
        return sc;
    }

    void renderSoma(LinearLayout host, JSONArray arr) {
        host.removeAllViews();
        if (arr == null || arr.length() == 0) {
            TextView e = kit.text("Couldn't reach SomaFM. Check your connection and try again.", Ui.TEXT_BODY, MainActivity.SUB, false);
            e.setPadding(kit.dp(16), kit.dp(16), kit.dp(16), kit.dp(16));
            host.addView(e);
            return;
        }
        JSONObject plays;
        try { plays = new JSONObject(ma.prefs.getString("somaPlays", "{}")); } catch (Exception e) { plays = new JSONObject(); }
        final List<JSONObject> ch = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) { JSONObject c = arr.optJSONObject(i); if (c != null) ch.add(c); }
        final JSONObject fp = plays;
        java.util.Collections.sort(ch, (a, b) -> Double.compare(somaScore(b, fp), somaScore(a, fp)));
        final List<PlayerService.Track> q = new ArrayList<>();
        for (JSONObject c : ch) {
            PlayerService.Track t = new PlayerService.Track(c.optString("title"), "LIVE • SomaFM", "https://ice6.somafm.com/" + c.optString("id") + "-128-mp3", true);
            t.artist = "SomaFM"; t.source = "Radio";
            t.art = c.optString("largeimage", c.optString("image", null));
            q.add(t);
        }
        for (int i = 0; i < ch.size(); i++) {
            final JSONObject c = ch.get(i);
            final int idx = i;
            LinearLayout row = new LinearLayout(ma);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8));
            ImageView iv = new ImageView(ma);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setBackground(kit.round(MainActivity.CARD2, Ui.MEDIUM));
            ImageLoader.load(ma, c.optString("image"), iv, R.drawable.art_placeholder, kit.dp(60));
            row.addView(iv, kit.lp(kit.dp(60), kit.dp(60), 0));
            LinearLayout tx = new LinearLayout(ma);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(kit.dp(12), 0, 0, 0);
            TextView ti = kit.text(c.optString("title"), Ui.TEXT_LEAD, MainActivity.TXT, true);
            ti.setMaxLines(1); ti.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(ti);
            String gn = c.optString("genre").replace("|", " • ");
            TextView ds = kit.text(c.optString("description"), Ui.TEXT_SMALL, MainActivity.SUB, false);
            ds.setMaxLines(2); ds.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(ds);
            String now = c.optString("lastPlaying");
            TextView nw = kit.text("♪ " + (now.isEmpty() ? gn : now) + "   👥 " + c.optString("listeners"), Ui.TEXT_CAPTION, MainActivity.ACCENT, false);
            nw.setMaxLines(1); nw.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(nw);
            row.addView(tx, kit.lp(0, MainActivity.WC, 1));
            row.setOnClickListener(x -> {
                try {
                    JSONObject pl = new JSONObject(ma.prefs.getString("somaPlays", "{}"));
                    pl.put(c.optString("id"), pl.optInt(c.optString("id")) + 1);
                    ma.prefs.edit().putString("somaPlays", pl.toString()).apply();
                } catch (Exception ignored) { AppLog.w("DiscoverScreen/renderSoma", ignored); }
                PlayerService.playQueue(ma, q, idx);
                ma.toast(Tr.t("Next / previous switches station"));
            });
            host.addView(row);
        }
        // v11.0: more stations in his sound from Radio Browser, below SomaFM
        java.util.Set<String> somaUrls = new java.util.HashSet<>();
        for (PlayerService.Track t : q) somaUrls.add(t.uri);
        MoreUi.moreAmbient(ma, host, somaUrls);
    }

    void openReleaseRadar() {
        ma.smartMixes.withTaste(null, 20, m -> {
            LinearLayout col = ma.pageKit.newPage();
            col.addView(ma.pageKit.pageHeader("Release Radar", "New releases from artists you play • last 90 days"));
            LinearLayout host = new LinearLayout(ma);
            host.setOrientation(LinearLayout.VERTICAL);
            col.addView(host);
            ma.pageKit.loadingLine(host);
            List<java.util.Map.Entry<String, Double>> l = new ArrayList<>(m.artist.entrySet());
            java.util.Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
            JSONObject cache = Taste.cache(ma);
            final List<PlayerService.Track> libSnap = lib.localSnap.get();   // v19.4: never allLocal off the main thread
            ma.net.execute(() -> {
                String cut = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date(System.currentTimeMillis() - 90L * 86400000L));
                List<Object[]> found = new ArrayList<>();
                int asked = 0;
                for (java.util.Map.Entry<String, Double> e : l) {
                    if (asked >= 30 || e.getValue() <= 0) break;
                    JSONObject a = cache.optJSONObject(e.getKey());
                    if (a == null || a.optLong("id") <= 0) continue;
                    asked++;
                    try {
                        JSONArray arr = new JSONObject(MainActivity.get(MainActivity.DZ + "artist/" + a.optLong("id") + "/albums?limit=15")).optJSONArray("data");
                        if (arr == null) continue;
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            String d = o.optString("release_date", "");
                            if (d.compareTo(cut) < 0 || d.compareTo("9999") > 0) continue;
                            MainActivity.Ent en = new MainActivity.Ent(); en.kind = 1; en.src = "Deezer";
                            en.id = String.valueOf(o.optLong("id")); en.name = o.optString("title");
                            String who = "";
                            for (PlayerService.Track t : libSnap) if (Taste.key(t.artist).equals(e.getKey())) { who = t.artist; break; }
                            en.sub = who + " • " + d + ("single".equals(o.optString("record_type")) ? " • single" : "");
                            en.art = o.optString("cover_xl", o.optString("cover_big", null));
                            found.add(new Object[]{d, en});
                        }
                    } catch (Exception ignored) { AppLog.w("DiscoverScreen/openReleaseRadar", ignored); }
                }
                java.util.Collections.sort(found, (x, y) -> ((String) y[0]).compareTo((String) x[0]));
                final int askedF = asked;
                kit.ui.post(() -> {
                    host.removeAllViews();
                    if (found.isEmpty()) {
                        host.addView(ma.pageKit.emptyLine(askedF == 0 ? "Still learning your artists. Open Daily mix once, then try again" : "No new releases from your artists in the last 90 days"));
                        return;
                    }
                    LinearLayout row = null;
                    for (int i = 0; i < found.size(); i++) {
                        if (i % 2 == 0) { row = new LinearLayout(ma); row.setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(6)); host.addView(row); }
                        row.addView(ma.pageKit.entCard((MainActivity.Ent) found.get(i)[1]), kit.lp(0, MainActivity.WC, 1));
                    }
                    if (found.size() % 2 == 1) row.addView(new View(ma), kit.lp(0, 1, 1));
                });
            });
        });
    }

    // ---------- v7.2 Song radio: his similar songs mixed with songs from linked artists online ----------
    void startRadio(PlayerService.Track seed) {
        ma.smartMixes.withTaste(seed.artist, 8, m -> {
            final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
            List<PlayerService.Track> local = Taste.similar(ma, m, lib, seed);
            ma.toast("Starting radio…");
            ma.net.execute(() -> {
                JSONObject cache = Taste.cache(ma);
                JSONObject sa = cache.optJSONObject(Taste.key(seed.artist));
                List<String> artists = new ArrayList<>();
                artists.add(Taste.firstArtist(seed.artist == null ? "" : seed.artist));
                JSONArray rel = Taste.rel(sa);
                if (rel != null) for (int i = 0; i < rel.length() && artists.size() < 14; i++) artists.add(rel.optString(i));
                java.util.Set<String> have = new java.util.HashSet<>();
                for (PlayerService.Track t : lib) have.add(Taste.norm(t.artist) + "|" + Taste.norm(t.title));
                JSONObject skips = Stats.obj(ma, "skips");
                java.util.Random r = new java.util.Random();
                List<PlayerService.Track> online = new ArrayList<>();
                for (String a : artists) {
                    if (a == null || a.isEmpty()) continue;
                    try {
                        JSONObject ca = cache.optJSONObject(Taste.key(a));
                        long id = ca != null ? ca.optLong("id") : 0;
                        if (id <= 0) {
                            JSONArray hits = new JSONObject(MainActivity.get(MainActivity.DZ + "search/artist?limit=3&q=" + MainActivity.enc(a))).optJSONArray("data");
                            if (hits != null) for (int i = 0; i < hits.length(); i++)
                                if (Taste.close(hits.getJSONObject(i).optString("name"), a)) { id = hits.getJSONObject(i).optLong("id"); break; }
                        }
                        if (id <= 0) continue;
                        List<PlayerService.Track> top = ma.onlineSources.deezerTracks(MainActivity.DZ + "artist/" + id + "/top?limit=8", null);
                        java.util.Collections.shuffle(top, r);
                        int took = 0;
                        for (PlayerService.Track t : top) {
                            if (took >= 2) break;
                            if (have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title)) || skips.optInt(t.uri) >= 5 || t.uri.equals(seed.uri)) continue;
                            online.add(t); took++;
                        }
                    } catch (Exception x11) { AppLog.w("startRadio", x11); }
                }
                java.util.Collections.shuffle(online, r);
                // v11.0: songs already listened to by SoundRank move toward his sound; the rest get measured for next time
                final double[] hisSound = SoundRank.his(ma, m);
                online = SoundRank.rerank(ma, online, hisSound, false);
                if (hisSound != null && !online.isEmpty()) MoreUi.rerankLater(ma, online, m, nl -> {});
                List<PlayerService.Track> q = new ArrayList<>();
                q.add(seed);
                int i = 0, j = 0;
                while ((i < local.size() || j < online.size()) && q.size() < 50) {
                    if (i < local.size()) { PlayerService.Track t = local.get(i++); if (!t.uri.equals(seed.uri)) q.add(t); }
                    if (j < online.size()) q.add(online.get(j++));
                }
                kit.ui.post(() -> {
                    if (q.size() < 2) { ma.toast("Not enough to make a radio yet. Check your connection"); return; }
                    PlaybackState.get().setShuffle(false);
                    PlayerService.playQueue(ma, q, 0);
                    ma.toast("Radio: " + q.size() + " songs from " + (seed.artist == null ? "this song" : seed.artist) + " and similar");
                });
            });
        });
    }

    void showDiscover(List<PlayerService.Track> tracks) {
        showDiscover(tracks, false);
        // v11.0: once per week's picks, listen to the top ones and re-rank by sound
        android.content.SharedPreferences sp = ma.getSharedPreferences("taste", MainActivity.MODE_PRIVATE);
        final String wk = sp.getString("dwWeek", "");
        if (wk.equals(sp.getString("dwSound", ""))) return;
        final View page = ma.pages.isEmpty() ? null : ma.pages.get(ma.pages.size() - 1);
        MoreUi.rerankLater(ma, tracks, null, nl -> {
            sp.edit().putString("dwTracks", PlayerService.tracksToJson(nl).toString()).putString("dwSound", wk).apply();
            // swap the list in only if he hasn't started scrolling it; otherwise the new order shows next time
            if (page != null && !ma.pages.isEmpty() && ma.pages.get(ma.pages.size() - 1) == page && page.getScrollY() < kit.dp(40)) { ma.pageKit.popPage(); showDiscover(nl, true); }
        });
    }

    void showDiscover(List<PlayerService.Track> tracks, boolean sounded) {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Discover Weekly", "New for you • renews every Saturday"));
        ma.pageKit.actionRow(col, tracks, false);
        TextView re = kit.pill("New picks", false);
        re.setOnClickListener(x -> openDiscover(true));
        LinearLayout row = new LinearLayout(ma);
        row.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
        row.addView(re);
        col.addView(row);
        col.addView(ma.pageKit.previewNote());
        if (sounded) col.addView(ma.focusScreen.soundNote());
        ma.pageKit.addTracks(col, tracks, tracks.size(), true);
    }

    // ---------- v7.5 mood mixes from his own library ----------
    void playMoodMix(int mood) {
        final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
        AppExecutors.bg().execute(() -> {
            Taste.Model m = Taste.build(ma, lib, fv);
            List<PlayerService.Track> out = Taste.moodMix(ma, m, lib, mood, System.currentTimeMillis() / 3600000L);
            kit.ui.post(() -> { if (out.isEmpty()) ma.toast("No " + Taste.MOOD_NAMES[mood] + " songs yet"); else PlayerService.playQueue(ma, out, 0); });
        });
    }

    void openMoodMix(int mood) {
        final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
        AppExecutors.bg().execute(() -> {
            Taste.Model m = Taste.build(ma, lib, fv);
            List<PlayerService.Track> out = Taste.moodMix(ma, m, lib, mood, Long.parseLong(Stats.day(System.currentTimeMillis())));
            kit.ui.post(() -> {
                if (out.isEmpty()) { ma.toast("No songs with that mood yet"); return; }
                MainActivity.Album a = new MainActivity.Album();
                a.name = Taste.MOOD_NAMES[mood] + " • " + out.size();
                a.key = "smart:" + 10;
                a.tracks.addAll(out);
                ma.libraryScreen.openDetail(a);
            });
        });
    }

    void openSimilar(PlayerService.Track t) {
        ma.smartMixes.withTaste(t.artist, 8, m -> {
            List<PlayerService.Track> out = Taste.allowed(ma, Taste.similar(ma, m, ma.smartMixes.tasteLib(), t));
            if (out.isEmpty()) { ma.toast("Not enough to go on yet. Play it with songs you like and try again"); return; }
            MainActivity.Album a = new MainActivity.Album();
            a.name = "Like " + t.title + " • " + out.size();
            a.key = "smart:similar";
            a.tracks.addAll(out);
            if (ma.nowPlaying != null && ma.nowPlaying.getVisibility() == View.VISIBLE) ma.nowPlayingUi.closeNowPlaying();
            ma.showTab(0);
            ma.libraryScreen.openDetail(a);
        });
    }
}
