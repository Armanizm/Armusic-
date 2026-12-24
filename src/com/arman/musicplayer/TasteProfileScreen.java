package com.arman.musicplayer;

import android.text.TextUtils;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Taste profile page, accuracy card and playlist match.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class TasteProfileScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    TasteProfileScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- v10.0 accuracy meter, familiar <-> discovery, listening profiles ----------
    void tasteAccuracy(LinearLayout col) {
        try {
            ma.pageKit.sectionTitle(col, "How well it knows you");
            int[] w0 = Learn.accWeek(ma, 0), w1 = Learn.accWeek(ma, 1);
            int p0 = Learn.pct(w0), p1 = Learn.pct(w1);
            String note;
            if (p0 < 0) note = "Play a few suggested songs this week to see it";
            else note = w0[0] + Tr.t(" kept, ") + w0[1] + Tr.t(" skipped") + (p1 >= 0 ? Tr.t(" • last week ") + p1 + "%" : "");
            col.addView(barRow("Suggestions you keep", p0 < 0 ? "–" : p0 + "%", p0 < 0 ? 0 : p0 / 100.0, false, null));
            TextView nt = kit.text(note, Ui.TEXT_SMALL, MainActivity.SUB, false);
            nt.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
            col.addView(nt);
            if (p0 >= 0 && p1 >= 0) {
                TextView tr = kit.text(p0 > p1 ? "Getting better than last week" : p0 < p1 ? "A bit off this week. Skips teach it, keep going" : "Same as last week", Ui.TEXT_SMALL, MainActivity.ACCENT, false);
                tr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
                col.addView(tr);
            }
            // familiar <-> discovery
            LinearLayout fc = ma.eqScreen.card();
            fc.addView(kit.text("Familiar ↔ Discovery", Ui.TEXT_LEAD, MainActivity.TXT, true));
            final TextView fv = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
            final int cur = Learn.familiar(ma);
            fv.setText(famLabel(cur));
            fc.addView(fv);
            SeekBar sb = ma.eqScreen.slider(100, cur);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int v, boolean user) { fv.setText(famLabel(v)); }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) { ma.prefs.edit().putInt("familiar", b.getProgress()).apply(); ma.toast("Your next mixes will follow this"); }
            });
            fc.addView(sb);
            col.addView(fc);
            // profiles
            int nf = Learn.modeSignals(ma, "focus"), ns = Learn.modeSignals(ma, "sleep"), nn = Learn.modeSignals(ma, "normal");
            TextView pr = kit.text(Tr.t("Separate profiles") + ": " + Tr.t("Normal") + " " + nn + " • " + Tr.t("Focus") + " " + nf + " • " + Tr.t("Sleep") + " " + ns
                    + "\n" + Tr.t("Songs you play with the focus timer or a sleep timer teach the Focus and Sleep mixes only."), Ui.TEXT_SMALL, MainActivity.SUB, false);
            pr.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(8));
            col.addView(pr);
        } catch (Exception ignored) { AppLog.w("TasteProfileScreen/tasteAccuracy", ignored); }
    }

    String famLabel(int v) {
        if (v >= 75) return Tr.t("Mostly songs you already love") + " (" + v + "%)";
        if (v <= 15) return Tr.t("Mostly new discoveries") + " (" + v + "%)";
        return Tr.t("Songs you love") + " " + v + "% • " + Tr.t("new") + " " + (100 - v) + "%";
    }

    // ---------- v8.3 Your taste: what the app has learned, and a way to steer it ----------
    View barRow(String label, String note, double f, boolean hidden, View.OnClickListener tap) {
        LinearLayout r = new LinearLayout(ma);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(6));
        LinearLayout top = new LinearLayout(ma);
        TextView l = kit.text(label, Ui.TEXT_BODY, hidden ? MainActivity.SUB : MainActivity.TXT, true);
        if (hidden) l.setPaintFlags(l.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        top.addView(l, kit.lp(0, MainActivity.WC, 1));
        top.addView(kit.text(note, Ui.TEXT_SMALL, MainActivity.SUB, false));
        r.addView(top);
        LinearLayout bar = new LinearLayout(ma);
        bar.setBackground(kit.round(MainActivity.CARD, Ui.PILL));
        View fill = new View(ma);
        fill.setBackground(hidden ? kit.round(MainActivity.CARD2, Ui.PILL) : kit.gradient(Ui.PILL));
        float ff = (float) Math.max(0.03, Math.min(1, f));
        bar.addView(fill, kit.lp(0, kit.dp(6), ff));
        bar.addView(new View(ma), kit.lp(0, kit.dp(6), 1 - ff));
        LinearLayout.LayoutParams bl = kit.lp(MainActivity.MP, kit.dp(6), 0); bl.topMargin = kit.dp(4);
        r.addView(bar, bl);
        r.setOnClickListener(tap);
        return r;
    }

    void openTasteProfile() {
        ma.smartMixes.withTaste(null, 25, m -> {
            LinearLayout col = ma.pageKit.newPage();
            fillTasteProfile(col, m);
        });
    }

    void fillTasteProfile(LinearLayout col, Taste.Model m) {
        col.removeAllViews();
        JSONObject cache = Taste.cache(ma), on = Taste.online(ma);
        int known = 0;
        for (String k : m.artist.keySet()) if (cache.has(k)) known++;
        col.addView(ma.pageKit.pageHeader("Your taste", m.signals + " signals • " + known + " of " + m.artist.size() + " artists understood • tap a row to hide it"));
        java.util.Set<String> bT = Taste.blockSet(ma, "blockT"), bA = Taste.blockSet(ma, "blockA");
        TextView how = kit.text("It learns from songs you finish, replay and heart, songs you skip early, and what you play online. Hidden things never come back in mixes, Discover Weekly or radio.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        how.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        col.addView(how);
        tasteAccuracy(col);
        // sound
        Taste.blockedTags = new java.util.HashSet<>();
        Map<String, Double> prof = Taste.profile(cache, m, ma.smartMixes.tasteLib());
        List<String> tags = Taste.topTags(prof, 14);
        ma.pageKit.sectionTitle(col, "Your sound");
        if (tags.isEmpty()) col.addView(ma.pageKit.emptyLine("Play a few songs and I'll start to see your sound"));
        double tmax = 0;
        for (String tg : tags) tmax = Math.max(tmax, prof.get(tg) * Taste.idf(tg));
        for (String tg : tags) {
            final String tgF = tg;
            double f = tmax > 0 ? prof.get(tg) * Taste.idf(tg) / tmax : 0;
            col.addView(barRow(tg, bT.contains(tg) ? "hidden" : Math.round(f * 100) + "%", f, bT.contains(tg), x ->
                ma.new SBuilder(ma).setTitle(tgF).setItems(new String[]{"Play this sound online", bT.contains(tgF) ? "Bring it back" : "Less of this"}, (d, w) -> {
                    if (w == 0) { ma.smartMixes.playSoundOnline(tgF); return; }
                    boolean b = Taste.toggleBlock(ma, "blockT", tgF);
                    ma.toast(b ? "Less " + tgF + " from now on" : tgF + " is back");
                    fillTasteProfile(col, m);
                }).show()));
        }
        Taste.blockedTags = bT;
        // v9.3 what his music sounds like, measured from the audio itself
        ma.pageKit.sectionTitle(col, "How your music sounds");
        double[] sv = Sound.profile(ma, m.song);
        int nAn = Sound.count(ma);
        if (sv == null) col.addView(ma.pageKit.emptyLine(Tr.t("Listening to your songs in the background") + " (" + nAn + "/" + lib.allLocal.size() + ")"));
        else {
            TextView d = kit.text(Sound.describe(sv), Ui.TEXT_BODY, MainActivity.TXT, true);
            d.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(4));
            col.addView(d);
            String[] nm = {"Energy", "Brightness", "Beat", "Calm"};
            double[] fv = {sv[0], sv[1], sv[3], sv[4]};
            for (int q = 0; q < 4; q++) col.addView(barRow(Tr.t(nm[q]), Math.round(fv[q] * 100) + "%", fv[q], false, null));
            TextView nt = kit.text(Tr.t("Measured from the sound of") + " " + nAn + " " + Tr.t("songs, no internet"), Ui.TEXT_SMALL, MainActivity.SUB, false);
            nt.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(6));
            col.addView(nt);
        }
        // your day
        ma.pageKit.sectionTitle(col, "Your day • tap for a mix");
        int now = Stats.bucket(System.currentTimeMillis());
        List<PlayerService.Track> tl = ma.smartMixes.tasteLib();
        boolean anyDay = false;
        for (int b0 = 0; b0 < 4; b0++) {
            final int b = (now + b0) % 4;
            int n = Taste.hourSignals(ma, b);
            if (n < 3) continue;
            anyDay = true;
            List<String> ht = Taste.topTags(Taste.hourProfile(ma, cache, tl, b), 3);
            TextView tv = kit.text((b == now ? "● " : "") + Stats.BUCKETS[b] + "   " + (ht.isEmpty() ? n + " plays" : TextUtils.join(", ", ht)), Ui.TEXT_BODY, b == now ? MainActivity.TXT : MainActivity.SUB, b == now);
            tv.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8));
            tv.setOnClickListener(x -> ma.smartMixes.openRightNow(b));
            col.addView(tv);
        }
        if (!anyDay) col.addView(ma.pageKit.emptyLine("Listen at different times of day and I'll learn what fits each one"));
        // artists
        ma.pageKit.sectionTitle(col, "Artists you love");
        java.util.Map<String, String> display = new java.util.HashMap<>();
        java.util.Set<String> libK = new java.util.HashSet<>();
        for (PlayerService.Track t : lib.allLocal) if (t.artist != null) { display.put(Taste.key(t.artist), t.artist); libK.add(Taste.key(t.artist)); }
        for (java.util.Iterator<String> it = on.keys(); it.hasNext(); ) { String k = it.next(); JSONObject o = on.optJSONObject(k); if (o != null && !display.containsKey(k)) display.put(k, o.optString("n")); }
        for (PlayerService.Track t : lib.favs) if (t.artist != null && !display.containsKey(Taste.key(t.artist))) display.put(Taste.key(t.artist), t.artist);
        List<Map.Entry<String, Double>> l = new ArrayList<>(m.artist.entrySet());
        java.util.Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        int shown = 0;
        for (Map.Entry<String, Double> e : l) {
            if (shown >= 15 || e.getValue() <= 0) break;
            String name = display.get(e.getKey());
            if (name == null || Taste.junkArtist(name)) continue;
            shown++;
            final String k = e.getKey(), nm = name;
            JSONObject o = on.optJSONObject(k);
            String src = libK.contains(k) ? (o != null && o.optDouble("s", 0) > 0 ? "library + online" : "library") : "online";
            col.addView(barRow(name, src, e.getValue() / m.maxArtist, false, x -> confirmHideArtist(col, m, k, nm)));
        }
        if (shown == 0) col.addView(ma.pageKit.emptyLine("No favourite artists yet"));
        // online
        List<Object[]> onl = new ArrayList<>();
        for (java.util.Iterator<String> it = on.keys(); it.hasNext(); ) { String k = it.next(); JSONObject o = on.optJSONObject(k); if (o != null) onl.add(new Object[]{o.optLong("l"), o}); }
        java.util.Collections.sort(onl, (a, b) -> Long.compare((Long) b[0], (Long) a[0]));
        if (!onl.isEmpty()) {
            ma.pageKit.sectionTitle(col, "Recently learned online");
            int n = 0;
            for (Object[] x : onl) {
                if (n++ >= 8) break;
                JSONObject o = (JSONObject) x[1];
                double s = o.optDouble("s", 0);
                TextView tv = kit.text(o.optString("n") + "   " + (s > 0 ? "▲ " : s < 0 ? "▼ " : "• ") + o.optInt("p") + " plays", Ui.TEXT_BODY, s < 0 ? MainActivity.SUB : MainActivity.TXT, false);
                tv.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(6));
                col.addView(tv);
            }
        }
        // hidden
        if (!bA.isEmpty() || !bT.isEmpty()) {
            ma.pageKit.sectionTitle(col, "Hidden • tap to bring back");
            for (String a : bA) {
                String nm = display.containsKey(a) ? display.get(a) : a;
                TextView tv = kit.pill("✕ " + nm, false);
                LinearLayout rr = new LinearLayout(ma); rr.setPadding(kit.dp(16), kit.dp(3), kit.dp(16), kit.dp(3)); rr.addView(tv, kit.lp(MainActivity.WC, MainActivity.WC, 0)); col.addView(rr);
                tv.setOnClickListener(x -> { Taste.toggleBlock(ma, "blockA", a); ma.toast(nm + " is back"); ma.smartMixes.withTasteQuiet(mm -> fillTasteProfile(col, mm)); });
            }
            for (String tg : bT) {
                TextView tv = kit.pill("✕ " + tg, false);
                LinearLayout rr = new LinearLayout(ma); rr.setPadding(kit.dp(16), kit.dp(3), kit.dp(16), kit.dp(3)); rr.addView(tv, kit.lp(MainActivity.WC, MainActivity.WC, 0)); col.addView(rr);
                tv.setOnClickListener(x -> { Taste.toggleBlock(ma, "blockT", tg); ma.toast(tg + " is back"); fillTasteProfile(col, m); });
            }
        }
        ma.pageKit.sectionTitle(col, "Go further");
        LinearLayout act = new LinearLayout(ma); act.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(16));
        TextView r1 = kit.pill("Forget online history", false), r2 = kit.pill("New Discover Weekly", false);
        LinearLayout.LayoutParams al = kit.lp(MainActivity.WC, MainActivity.WC, 0); al.setMarginEnd(kit.dp(8));
        TextView r3 = kit.pill("Playlist match", true);
        LinearLayout.LayoutParams al3 = kit.lp(MainActivity.WC, MainActivity.WC, 0); al3.setMarginEnd(kit.dp(8));
        act.addView(r3, al3); act.addView(r2, al); act.addView(r1, kit.lp(MainActivity.WC, MainActivity.WC, 0));
        r3.setOnClickListener(x -> openPlaylistMatch());
        HorizontalScrollView ahs = new HorizontalScrollView(ma); ahs.setHorizontalScrollBarEnabled(false); ahs.addView(act);
        col.addView(ahs);
        r1.setOnClickListener(x -> ma.new SBuilder(ma).setTitle("Forget online history?").setMessage("Plays and skips of online songs stop counting toward your taste. Your library and hearts stay.")
                .setPositiveButton("Forget", (d, w) -> { Taste.p(ma).edit().remove("online").apply(); ma.toast("Online history cleared"); ma.smartMixes.withTasteQuiet(mm -> fillTasteProfile(col, mm)); })
                .setNegativeButton("Cancel", null).show());
        r2.setOnClickListener(x -> ma.discoverScreen.openDiscover(true));
    }

    // ---------- v8.5 Playlist match: online playlists that look like his library, and their songs he doesn't have ----------
    void openPlaylistMatch() {
        ma.smartMixes.withTaste(null, 25, m -> {
            LinearLayout col = ma.pageKit.newPage();
            col.addView(ma.pageKit.pageHeader("Playlist match", "Songs from online playlists that look like your library"));
            LinearLayout host = new LinearLayout(ma);
            host.setOrientation(LinearLayout.VERTICAL);
            col.addView(host);
            ma.pageKit.loadingLine(host);
            final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
            ma.net.execute(() -> {
                JSONObject cache = Taste.cache(ma), skips = Stats.obj(ma, "skips");
                java.util.Set<String> have = new java.util.HashSet<>();
                for (PlayerService.Track t : lib) { have.add(Taste.norm(t.artist) + "|" + Taste.norm(t.title)); have.add(Taste.songId(t.artist, t.title)); }
                // what to search for: his strongest sounds and artists
                List<String> qs = new ArrayList<>(Taste.topTags(Taste.profile(cache, m, lib), 5));
                List<java.util.Map.Entry<String, Double>> al = new ArrayList<>(m.artist.entrySet());
                java.util.Collections.sort(al, (a, b) -> Double.compare(b.getValue(), a.getValue()));
                java.util.Map<String, String> disp = new java.util.HashMap<>();
                for (PlayerService.Track t : lib) if (t.artist != null) disp.put(Taste.key(t.artist), Taste.firstArtist(t.artist));
                int na = 0;
                for (java.util.Map.Entry<String, Double> e : al) { if (na >= 5) break; String d = disp.get(e.getKey()); if (d != null && !Taste.junkArtist(d)) { qs.add(d); na++; } }
                // gather playlists (Deezer + Audius)
                List<Object[]> pls = new ArrayList<>();   // {name, tracks}
                java.util.Set<String> seenPl = new java.util.HashSet<>();
                for (String q : qs) {
                    try {
                        JSONArray arr = new JSONObject(MainActivity.get(MainActivity.DZ + "search/playlist?limit=3&q=" + MainActivity.enc(q))).optJSONArray("data");
                        if (arr != null) for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            int n = o.optInt("nb_tracks", 50);
                            if (n < 8 || n > 400 || !seenPl.add("dz" + o.optLong("id"))) continue;
                            List<PlayerService.Track> tr = ma.onlineSources.deezerTracks(MainActivity.DZ + "playlist/" + o.optLong("id") + "/tracks?limit=100", null);
                            if (!tr.isEmpty()) pls.add(new Object[]{o.optString("title"), tr});
                        }
                    } catch (Exception x11) { AppLog.w("playlistMatch", x11); }
                    try {
                        JSONArray arr = new JSONObject(MainActivity.get("https://api.audius.co/v1/playlists/search?query=" + MainActivity.enc(q) + "&limit=4&app_name=Armusic")).optJSONArray("data");
                        if (arr != null) for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            int n = o.optInt("track_count", 50);
                            if (n < 5 || n > 400 || !seenPl.add("au" + o.optString("id"))) continue;
                            List<PlayerService.Track> tr = ma.onlineSources.audiusTracks("https://api.audius.co/v1/playlists/" + o.optString("id") + "/tracks?app_name=Armusic");
                            if (!tr.isEmpty()) pls.add(new Object[]{o.optString("playlist_name"), tr});
                        }
                    } catch (Exception x11) { AppLog.w("playlistMatch", x11); }
                    if (pls.size() >= 24) break;
                }
                // how much each playlist looks like his taste, then score the songs in it
                java.util.Set<String> blockedA = Taste.blockSet(ma, "blockA");
                java.util.Map<String, Double> score = new java.util.HashMap<>();
                java.util.Map<String, PlayerService.Track> pick = new java.util.HashMap<>();
                java.util.Map<String, Integer> inPl = new java.util.HashMap<>();
                java.util.Map<String, String> fromPl = new java.util.HashMap<>();
                int usable = 0;
                for (Object[] p : pls) {
                    @SuppressWarnings("unchecked") List<PlayerService.Track> tr = (List<PlayerService.Track>) p[1];
                    double hit = 0;
                    for (PlayerService.Track t : tr) {
                        String k = Taste.key(t.artist);
                        if (m.artist.containsKey(k) && m.artist.get(k) > 0) hit += 1;
                        else if (m.near.containsKey(k)) hit += 0.5 * m.near.get(k);
                        if (have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title))) hit += 0.5;
                    }
                    double rel = hit / tr.size();
                    if (rel < 0.12) continue;   // v8.6: stricter, mixed "top hits" lists drop out
                    usable++;
                    for (PlayerService.Track t : tr) {
                        String id = Taste.songId(t.artist, t.title);
                        String k = Taste.key(t.artist);
                        if (have.contains(id) || have.contains(Taste.norm(t.artist) + "|" + Taste.norm(t.title)) || Taste.junkTrack(t) || skips.optInt(t.uri) >= 3 || blockedA.contains(k) || Taste.junkArtist(t.artist)) continue;
                        double aff = m.artist.containsKey(k) ? Math.max(0, m.artist.get(k)) / m.maxArtist : 0;
                        double nr = m.near.containsKey(k) ? m.near.get(k) : 0;
                        double s = rel * (1 + aff * 3 + nr * 2);
                        Double cur = score.get(id);
                        score.put(id, (cur == null ? 0 : cur) + s);
                        inPl.put(id, (inPl.containsKey(id) ? inPl.get(id) : 0) + 1);
                        PlayerService.Track old = pick.get(id);
                        if (old == null || ("Audius".equals(t.source) && !"Audius".equals(old.source))) pick.put(id, t);   // prefer full-length
                        if (!fromPl.containsKey(id)) fromPl.put(id, (String) p[0]);
                    }
                }
                List<java.util.Map.Entry<String, Double>> sl = new ArrayList<>(score.entrySet());
                java.util.Collections.sort(sl, (a, b) -> Double.compare(b.getValue(), a.getValue()));
                List<PlayerService.Track> out = new ArrayList<>();
                java.util.Map<String, Integer> per = new java.util.HashMap<>();
                for (java.util.Map.Entry<String, Double> e : sl) {
                    if (out.size() >= 40) break;
                    PlayerService.Track t = pick.get(e.getKey());
                    String k = Taste.key(t.artist);
                    boolean knownA = (m.artist.containsKey(k) && m.artist.get(k) > 0) || m.near.containsKey(k);
                    if (!knownA && inPl.get(e.getKey()) < 2) continue;   // a stranger needs two playlists vouching for it
                    int n = per.containsKey(k) ? per.get(k) : 0;
                    if (n >= 2) continue;
                    per.put(k, n + 1);
                    int c = inPl.get(e.getKey());
                    t.desc = c > 1 ? "In " + c + " playlists like yours" : "From “" + fromPl.get(e.getKey()) + "”";
                    out.add(t);
                }
                final int plN = pls.size(), useN = usable;
                kit.ui.post(() -> {
                    host.removeAllViews();
                    if (out.isEmpty()) { host.addView(ma.pageKit.emptyLine(plN == 0 ? "Couldn't reach the music services. Check your connection and try again" : "Found " + plN + " playlists but none looked enough like your library. Try again after more listening")); return; }
                    TextView sum = kit.text(out.size() + " songs from " + useN + " of " + plN + " playlists that share your artists and sound. Songs by artists you don't know yet only make it in when two playlists agree.", Ui.TEXT_SMALL, MainActivity.SUB, false);
                    sum.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
                    host.addView(sum);
                    ma.pageKit.actionRow(host, out, false);
                    ma.pageKit.addTracks(host, out, out.size(), true);
                    // v11.0: listen to the top candidates and move the ones that sound like his music up
                    MoreUi.rerankLater(ma, out, m, nl -> {
                        if (host.getParent() == null || !host.isAttachedToWindow()) return;
                        host.removeAllViews();
                        host.addView(sum);
                        host.addView(ma.focusScreen.soundNote());
                        ma.pageKit.actionRow(host, nl, false);
                        ma.pageKit.addTracks(host, nl, nl.size(), true);
                    });
                });
            });
        });
    }

    void confirmHideArtist(LinearLayout col, Taste.Model m, String k, String name) {
        ma.new SBuilder(ma).setTitle(name)
                .setItems(new String[]{"Songs like " + name, "Never recommend " + name}, (d, w) -> {
                    if (w == 0) {
                        for (PlayerService.Track t : lib.allLocal) if (Taste.key(t.artist).equals(k)) { ma.discoverScreen.openSimilar(t); return; }
                        ma.toast("No songs by " + name + " in your library");
                    } else { Taste.toggleBlock(ma, "blockA", k); ma.toast("Won't recommend " + name + " again"); ma.smartMixes.withTasteQuiet(mm -> fillTasteProfile(col, mm)); }
                }).show();
    }
}
