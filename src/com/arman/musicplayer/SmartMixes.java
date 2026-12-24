package com.arman.musicplayer;

import android.text.TextUtils;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Smart mixes and taste-model plumbing (withTaste), Right now, sound mixes.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class SmartMixes {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    SmartMixes(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void openSmart(int k) {
        if (k == 0) { ma.statsScreen.showStats(); return; }
        if (k == 8) { ma.pickerDialogs.showGenres(); return; }
        if (k == 9) { ma.pickerDialogs.showDecades(); return; }
        if (k == 6 || k == 10) { openTasteMix(k == 6); return; }
        JSONObject counts = Stats.obj(ma, "counts"), last = Stats.obj(ma, "last");
        List<PlayerService.Track> src = new ArrayList<>(lib.allLocal);
        // include favorites and playlist songs (online too) for play-history lists
        if (k == 1 || k == 2 || k == 6 || k == 7) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (PlayerService.Track t : src) seen.add(t.uri);
            for (PlayerService.Track t : lib.favs) if (seen.add(t.uri)) src.add(t);
            for (MainActivity.Album a : lib.playlists) for (PlayerService.Track t : a.tracks) if (seen.add(t.uri)) src.add(t);
        }
        List<PlayerService.Track> out = new ArrayList<>();
        String name;
        switch (k) {
            case 1:
                name = "Most played";
                for (PlayerService.Track t : src) if (Stats.count(counts, t) > 0) out.add(t);
                java.util.Collections.sort(out, (a, b) -> Integer.compare(Stats.count(counts, b), Stats.count(counts, a)));
                while (out.size() > 50) out.remove(out.size() - 1);
                break;
            case 2:
                name = "Recently played";
                for (PlayerService.Track t : src) if (last.optLong(t.uri) > 0) out.add(t);
                java.util.Collections.sort(out, (a, b) -> Long.compare(last.optLong(b.uri), last.optLong(a.uri)));
                while (out.size() > 50) out.remove(out.size() - 1);
                break;
            case 3:
                name = "Recently added";
                out.addAll(src);
                java.util.Collections.sort(out, (a, b) -> Long.compare(b.dateAdded, a.dateAdded));
                while (out.size() > 50) out.remove(out.size() - 1);
                break;
            case 4:
                name = "Never played";
                for (PlayerService.Track t : src) if (Stats.count(counts, t) == 0) out.add(t);
                java.util.Collections.shuffle(out, ma.rnd);
                break;
            case 6: {
                name = "Daily mix";
                Random r = new Random(Long.parseLong(Stats.day(System.currentTimeMillis())));
                List<PlayerService.Track> top = new ArrayList<>(), fresh = new ArrayList<>();
                for (PlayerService.Track t : src) { if (t.live) continue; if (Stats.count(counts, t) >= 2) top.add(t); else fresh.add(t); }
                java.util.Collections.shuffle(top, r); java.util.Collections.shuffle(fresh, r);
                java.util.Set<String> favU = new java.util.HashSet<>();
                for (PlayerService.Track t : lib.favs) favU.add(t.uri);
                int ti = 0, fi = 0;
                while (out.size() < 30 && (ti < top.size() || fi < fresh.size())) {
                    if (ti < top.size()) out.add(top.get(ti++));
                    if (ti < top.size() && out.size() < 30) out.add(top.get(ti++));
                    if (fi < fresh.size() && out.size() < 30) out.add(fresh.get(fi++));
                }
                java.util.Collections.shuffle(out, r);
                break;
            }
            case 7: {
                name = "Forgotten favorites";
                long cut = System.currentTimeMillis() - 30L * 86400000L;
                java.util.Set<String> favU = new java.util.HashSet<>();
                for (PlayerService.Track t : lib.favs) favU.add(t.uri);
                for (PlayerService.Track t : src) {
                    long lp = last.optLong(t.uri);
                    boolean loved = Stats.count(counts, t) >= 3 || favU.contains(t.uri);
                    if (loved && lp < cut) out.add(t);
                }
                java.util.Collections.sort(out, (a, b) -> Integer.compare(Stats.count(counts, b), Stats.count(counts, a)));
                while (out.size() > 50) out.remove(out.size() - 1);
                break;
            }
            default:
                name = "Duplicates";
                java.util.Map<String, List<PlayerService.Track>> g = new java.util.LinkedHashMap<>();
                for (PlayerService.Track t : src) {
                    String key = MainActivity.normTitle(t.title) + "|" + MainActivity.normTitle(t.artist);
                    List<PlayerService.Track> l = g.get(key);
                    if (l == null) { l = new ArrayList<>(); g.put(key, l); }
                    l.add(t);
                }
                for (List<PlayerService.Track> l : g.values()) {
                    if (l.size() < 2) continue;
                    List<PlayerService.Track> keep = new ArrayList<>();
                    for (PlayerService.Track t : l) {
                        for (PlayerService.Track o : l) if (o != t && Math.abs(o.duration - t.duration) <= 3000) { keep.add(t); break; }
                    }
                    if (keep.size() >= 2) out.addAll(keep);
                }
                break;
        }
        if (out.isEmpty()) {
            ma.toast(k == 5 ? "No duplicates found" : (k == 1 || k == 2) ? "Play some songs first" : k == 7 ? "No forgotten favorites yet. Check back later!" : "Nothing here yet");
            return;
        }
        MainActivity.Album a = new MainActivity.Album();
        a.name = name + " • " + out.size();
        a.key = "smart:" + k;
        a.tracks.addAll(out);
        ma.libraryScreen.openDetail(a);
        if (k == 5) ma.toast("Same title and artist, similar length. Use ⋮ on a song to manage it.");
    }

    List<PlayerService.Track> tasteLib() {
        List<PlayerService.Track> src = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PlayerService.Track t : lib.localSnap.get()) if (seen.add(t.uri)) src.add(t);   // v19.4: the published copy, safe on any thread
        return src;
    }

    /** Artists to look up, his favourites first, then the rest of the library.
     *  v19.4: works on copies ([lib], [fv]) taken before the background job starts, never on allLocal/favs. */
    List<String> tasteArtists(Taste.Model m, String first, List<PlayerService.Track> lib, List<PlayerService.Track> fv) {
        List<String> names = new ArrayList<>();
        if (first != null) names.add(first);
        List<java.util.Map.Entry<String, Double>> l = new ArrayList<>(m.artist.entrySet());
        java.util.Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        java.util.Map<String, String> display = new java.util.HashMap<>();
        for (PlayerService.Track t : lib) if (t.artist != null) display.put(Taste.key(t.artist), t.artist);
        JSONObject on = Taste.online(ma);
        for (java.util.Iterator<String> it = on.keys(); it.hasNext(); ) { String k = it.next(); JSONObject o = on.optJSONObject(k); if (o != null && !display.containsKey(k)) display.put(k, o.optString("n")); }
        for (PlayerService.Track t : fv) if (t.artist != null && !display.containsKey(Taste.key(t.artist))) display.put(Taste.key(t.artist), t.artist);
        for (java.util.Map.Entry<String, Double> e : l) { String d = display.get(e.getKey()); if (d != null) names.add(d); }
        return names;
    }
    void withTaste(String seedArtist, int max, java.util.function.Consumer<Taste.Model> done) {
        if (seedArtist == null && ma.tasteModel != null && System.currentTimeMillis() - ma.tasteModelAt < 20 * 60000L) {
            try { done.accept(ma.tasteModel); } catch (Throwable t) { AppLog.w("withTaste cached", t); }
            if (!ma.tasteBusy && System.currentTimeMillis() - ma.tasteModelAt > 3 * 60000L) withTasteRun(seedArtist, max, null);   // quiet refresh
            return;
        }
        ma.tastePending = done; ma.tastePendingNav = ma.navTok;
        if (ma.tasteBusy) { ma.toast("Almost ready…"); return; }
        ma.toast("Learning your taste…");
        withTasteRun(seedArtist, max, done);
    }

    void withTasteRun(String seedArtist, int max, java.util.function.Consumer<Taste.Model> done0) {
        ma.tasteBusy = true;
        final List<PlayerService.Track> lib = tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
        AppExecutors.bg().execute(() -> {
            Taste.Model m = Taste.build(ma, lib, fv);
            final java.util.Map<String, String> titles = new java.util.HashMap<>();
            for (PlayerService.Track t : lib) if (t.artist != null && t.title != null && !titles.containsKey(Taste.key(t.artist))) titles.put(Taste.key(t.artist), t.title);
            JSONObject on = Taste.online(ma);
            for (java.util.Iterator<String> it = on.keys(); it.hasNext(); ) { String k = it.next(); JSONObject o = on.optJSONObject(k); if (o != null && o.has("t") && !titles.containsKey(k)) titles.put(k, o.optString("t")); }
            final List<String> who = tasteArtists(m, seedArtist, lib, fv);
            final int[] got = {0};
            Thread lt = AppExecutors.newThread(() -> { try { got[0] = Taste.learn(ma, who, titles, max); } catch (Throwable t) { AppLog.w("taste learn", t); } }, "armusic-taste");
            lt.start();
            try { lt.join(done0 == null ? 60000 : 6000); } catch (InterruptedException ignored) { L.d("SmartMixes/withTasteRun", ignored); }
            m = Taste.build(ma, lib, fv);   // whatever it learned so far
            final Taste.Model fm = m;
            kit.ui.post(() -> {
                ma.tasteBusy = false;
                if (seedArtist == null) { ma.tasteModel = fm; ma.tasteModelAt = System.currentTimeMillis(); }
                java.util.function.Consumer<Taste.Model> d = ma.tastePending;
                if (done0 == null && d == null) return;   // quiet refresh
                if (d == null) d = done0;
                ma.tastePending = null;
                if (ma.navTok != ma.tastePendingNav || ma.isFinishing()) { ma.toast("Your taste is ready. Tap again to open it"); return; }
                try { d.accept(fm); } catch (Throwable t) { AppLog.w("withTaste done", t); }
            });
            // keep learning the rest of the library quietly, so the next mix knows more
            try { lt.join(90000); } catch (InterruptedException ignored) { L.d("SmartMixes/withTasteRun#2", ignored); }   // never two learners at once
            if (!MainActivity.tasteBg && !lt.isAlive()) {
                MainActivity.tasteBg = true;
                try { Taste.learn(ma, tasteArtists(fm, null, lib, fv), titles, 80); } catch (Exception ignored) { AppLog.w("SmartMixes/withTasteRun#3", ignored); }
                MainActivity.tasteBg = false;
            }
        });
    }

    void openTasteMix(boolean daily) {
        withTaste(null, 20, m -> {
            long seed = daily ? Long.parseLong(Stats.day(System.currentTimeMillis())) : System.currentTimeMillis();
            List<PlayerService.Track> out = Taste.allowed(ma, Taste.mix(ma, m, tasteLib(), seed));
            if (out.isEmpty()) { ma.toast("Nothing here yet"); return; }
            MainActivity.Album a = new MainActivity.Album();
            a.name = (daily ? "Daily mix" : "For you") + " • " + out.size();
            a.key = "smart:" + (daily ? 6 : 10);
            a.tracks.addAll(out);
            ma.libraryScreen.openDetail(a);
            List<String> g = Taste.topGenres(m, 3);
            List<String> tg = Taste.topTags(Taste.profile(Taste.cache(ma), m, tasteLib()), 4);
            if (m.signals < 5 || out.size() < 12) ma.toast("Play, like or skip a few more songs and this gets sharper");
            else if (!tg.isEmpty()) ma.toast("Your taste: " + TextUtils.join(", ", tg));
        });
    }

    /** "Right now": a mix shaped by what he plays at this time of day (b = -1 for the current one). */
    void openRightNow(int b0) {
        final int b = b0 < 0 ? Stats.bucket(System.currentTimeMillis()) : b0;
        withTaste(null, 20, m -> {
            long seed = Long.parseLong(Stats.day(System.currentTimeMillis())) * 10 + b;
            List<PlayerService.Track> out = Taste.allowed(ma, Taste.mix(ma, m, tasteLib(), seed, b));
            if (out.isEmpty()) { ma.toast("Nothing here yet"); return; }
            MainActivity.Album a = new MainActivity.Album();
            a.name = (b0 < 0 ? "Right now • " : "") + Stats.BUCKETS[b] + " mix • " + out.size();
            a.key = "smart:21";
            a.tracks.addAll(out);
            ma.libraryScreen.openDetail(a);
            if (Taste.hourSignals(ma, b) < 5) ma.toast("Still learning your " + Stats.BUCKETS[b].toLowerCase(java.util.Locale.ROOT) + " sound. It sharpens as you listen");
        });
    }

    /** Full-length songs in one of his tags, from Audius, minus anything he hid or skipped. */
    void playSoundOnline(String tag) {
        ma.toast("Finding " + tag + " online…");
        ma.net.execute(() -> {
            JSONObject skips = Stats.obj(ma, "skips");
            java.util.Set<String> seen = new java.util.HashSet<>();
            List<PlayerService.Track> got = new ArrayList<>();
            for (String q : new String[]{tag, tag + " ambient", tag + " mix"}) {
                for (PlayerService.Track t : ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(q) + "&limit=30&app_name=Armusic")) {
                    if (t.duration < 90000 || Taste.junkTrack(t) || skips.optInt(t.uri) >= 3 || !seen.add(t.uri)) continue;
                    t.desc = "Your sound: " + tag;
                    got.add(t);
                }
                if (got.size() >= 25) break;
            }
            for (PlayerService.Track t : ma.onlineSources.archiveTracks(tag, 5, 2, new java.util.Random())) if (skips.optInt(t.uri) < 3 && seen.add(t.uri)) { t.desc = "Your sound: " + tag + " • netlabel"; got.add(t); }
            for (PlayerService.Track t : ma.onlineSources.jamendoTracks(tag, 20)) if (skips.optInt(t.uri) < 3 && seen.add(t.uri)) { t.desc = "Your sound: " + tag; got.add(t); }
            for (PlayerService.Track t : ma.onlineSources.ccmixterTracks("tags=" + MainActivity.enc(tag.replace(" ", "_")))) if (skips.optInt(t.uri) < 3 && seen.add(t.uri)) { t.desc = "Your sound: " + tag; got.add(t); }
            List<PlayerService.Track> clean = new ArrayList<>();
            for (PlayerService.Track t : got) if (!Taste.junkTrack(t)) clean.add(t);
            got = clean;
            final List<PlayerService.Track> out = Taste.allowed(ma, got);
            java.util.Collections.shuffle(out);
            kit.ui.post(() -> {
                if (out.isEmpty()) { ma.toast("Couldn't find " + tag + " online right now"); return; }
                PlayerService.playQueue(ma, out, 0);
                ma.toast(out.size() + " " + tag + " songs • like or skip to teach it");
            });
        });
    }

    void withTasteQuiet(java.util.function.Consumer<Taste.Model> done) {
        final List<PlayerService.Track> lib = tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
        AppExecutors.bg().execute(() -> { Taste.Model mm = Taste.build(ma, lib, fv); kit.ui.post(() -> done.accept(mm)); });
    }
}
