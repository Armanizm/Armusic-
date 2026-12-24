package com.arman.musicplayer;

import android.Manifest;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Library data: permissions, hidden folders, MediaStore scan, cover finder, favourites file.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class LibraryLoader {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    LibraryLoader(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void closeDetail() { ma.multiSelect.clear(); ma.currentDetail = null; PageKit.closeOverlay(ma.detailBox); }   // v17.0 closes with the shared transition

    String audioPerm() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    boolean has(String perm) { return ma.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    /** v16.4: only the audio-read permission here (needed to show the library). Notifications are asked when playback
     *  first starts (MainActivity.maybeAskNotifications), the microphone and special permissions when their feature opens. */
    void askPermissions() {
        if (has(audioPerm())) loadLocal();
        else ma.requestPermissions(new String[]{audioPerm()}, 1);
    }

    /** v20.5: the "ui" settings (one place, so helpers here don't reach into the activity each time). */
    android.content.SharedPreferences prefs() { return ma.prefs; }

    /** v20.5 (M3): a hidden folder also hides the folders inside it. Pure. */
    static boolean isHidden(String folder, java.util.Set<String> hidden) {
        if (folder == null || hidden.isEmpty()) return false;
        if (hidden.contains(folder)) return true;
        for (String h : hidden) if (!h.isEmpty() && folder.startsWith(h.endsWith("/") ? h : h + "/")) return true;
        return false;
    }

    /** v20.5 (M3): folders seen for the first time that look like voice notes / call recordings (FirstRun.suggestHidden)
     *  and that the user never un-hid. Nothing on the very first scan (the setup guide asks then). Pure. */
    static java.util.Set<String> autoHide(java.util.Set<String> folders, java.util.Set<String> known, java.util.Set<String> unhid, java.util.Set<String> hidden) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (known.isEmpty()) return out;
        for (String f : folders)
            if (!known.contains(f) && !unhid.contains(f) && !isHidden(f, hidden) && FirstRun.suggestHidden(f)) out.add(f);
        return out;
    }

    java.util.Set<String> hiddenDirs() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        try { JSONArray a = new JSONArray(prefs().getString("hiddenDirs", "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); }
        catch (Exception ignored) { AppLog.w("LibraryLoader/hiddenDirs", ignored); }
        return out;
    }

    void setHiddenDir(String dir, boolean hide) {
        java.util.Set<String> h = hiddenDirs();
        if (hide) h.add(dir); else h.remove(dir);
        java.util.Set<String> unhid = new java.util.HashSet<>(prefs().getStringSet("unhidDirs", new java.util.HashSet<>()));
        if (hide) unhid.remove(dir); else unhid.add(dir);   // v20.5: never auto-hide a folder he showed again
        prefs().edit().putString("hiddenDirs", new JSONArray(h).toString()).putStringSet("unhidDirs", unhid).apply();
        AutoCatalog.cache = null;
    }

    void manageHiddenDirs() {
        final List<String> h = new ArrayList<>(hiddenDirs());
        if (h.isEmpty()) { ma.toast("No hidden folders. Long-press a folder in Library > Folders to hide it."); return; }
        final boolean[] keep = new boolean[h.size()];
        java.util.Arrays.fill(keep, true);
        ma.new SBuilder(ma).setTitle("Hidden folders (untick to show)")
                .setMultiChoiceItems(h.toArray(new String[0]), keep, (d, w, c) -> keep[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    for (int i = 0; i < h.size(); i++) if (!keep[i]) setHiddenDir(h.get(i), false);
                    loadLocal();
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Songs only share an album when the tag is a real album; loose singles are split by artist. */
    static String albumKey(PlayerService.Track t) {
        return realAlbum(t) ? String.valueOf(t.albumId) : t.albumId + "|" + looseKey(t.artist);
    }

    /** v20.0: a tagged album artist also proves a real album, even when the album is named like its folder (a compilation). */
    static boolean realAlbum(PlayerService.Track t) {
        return ImageLoader.realAlbum(t.album, t.folder) || (AlbumModel.real(t.albumArtist) && t.album != null && !t.album.trim().isEmpty() && !"Unknown album".equals(t.album));
    }

    /** Cover for a group: the first of its songs that has its own picture (tries up to four). */
    static String groupArt(List<PlayerService.Track> l) {
        StringBuilder b = new StringBuilder();
        String online = null;
        for (int i = 0; i < l.size() && i < 4; i++) {
            String a = l.get(i).art;
            if (a == null) continue;
            int bar = a.indexOf('|');
            if (bar > 0) { if (online == null) online = a.substring(bar + 1); a = a.substring(0, bar); }
            if (b.length() > 0) b.append('|');
            b.append(a);
        }
        if (online != null) b.append('|').append(online);
        return b.length() == 0 ? null : b.toString();
    }

    boolean hasLocalArt(PlayerService.Track t) {
        try {
            return ImageLoader.decode(ma.getApplicationContext(), "embed:" + t.uri, 64) != null;
        } catch (Throwable ignored) { AppLog.w("LibraryLoader/hasLocalArt", ignored); }
        return false;
    }

    static String looseKey(String s) {
        return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("\\(.*?\\)|\\[.*?\\]", "").replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    void findCovers(boolean manual) {
        if (ma.coversRunning) { if (manual) ma.toast("Already looking for covers"); return; }
        final List<PlayerService.Track> snap = new ArrayList<>(lib.allLocal);
        if (snap.isEmpty()) { if (manual) ma.toast("No songs yet"); return; }
        ma.coversRunning = true;
        if (manual) ma.toast("Looking for missing covers…");
        ma.net.execute(() -> {
            int found = 0, missing = 0;
            try {
                JSONObject covers = AutoCatalog.covers(ma);
                JSONObject tried = new JSONObject(prefs().getString("coversTried", "{}"));
                Map<String, PlayerService.Track> groups = new LinkedHashMap<>();
                for (PlayerService.Track t : snap) {
                    String gk = ImageLoader.realAlbum(t.album, t.folder) ? String.valueOf(t.albumId) : "u:" + Uri.parse(t.uri).getLastPathSegment();
                    if (!groups.containsKey(gk)) groups.put(gk, t);
                }
                for (Map.Entry<String, PlayerService.Track> ge : groups.entrySet()) {
                    PlayerService.Track t = ge.getValue();
                    String k = ge.getKey();
                    boolean single = k.startsWith("u:");
                    if (covers.has(k) || (!manual && tried.has(k))) continue;
                    if (hasLocalArt(t)) { tried.put(k, 1); continue; }
                    missing++;
                    String artist = "Unknown artist".equals(t.artist) ? "" : t.artist;
                    String album = single || "Unknown album".equals(t.album) ? "" : t.album;
                    String url = null;
                    try {
                        if (!album.isEmpty()) {
                            JSONArray d = new JSONObject(MainActivity.get(MainActivity.DZ + "search/album?q=" + MainActivity.enc((artist + " " + album).trim()) + "&limit=5")).optJSONArray("data");
                            for (int i = 0; d != null && i < d.length() && url == null; i++) {
                                JSONObject o = d.getJSONObject(i);
                                String an = o.getJSONObject("artist").optString("name");
                                if (artist.isEmpty() || looseKey(an).contains(looseKey(artist)) || looseKey(artist).contains(looseKey(an)))
                                    url = o.optString("cover_xl", o.optString("cover_big", null));
                            }
                        }
                        if (url == null && t.title != null) {
                            JSONArray d = new JSONObject(MainActivity.get(MainActivity.DZ + "search?q=" + MainActivity.enc((artist + " " + t.title).trim()) + "&limit=5")).optJSONArray("data");
                            for (int i = 0; d != null && i < d.length() && url == null; i++) {
                                JSONObject o = d.getJSONObject(i);
                                String an = o.getJSONObject("artist").optString("name");
                                if (looseKey(o.optString("title")).startsWith(looseKey(t.title)) && (artist.isEmpty() || looseKey(an).contains(looseKey(artist)) || looseKey(artist).contains(looseKey(an))))
                                    url = o.getJSONObject("album").optString("cover_xl", null);
                            }
                        }
                    } catch (Exception ignored) { AppLog.w("LibraryLoader/findCovers", ignored); }
                    tried.put(k, 1);
                    if (url != null && url.startsWith("http")) { covers.put(k, url); found++; }
                }
                prefs().edit().putString("covers", covers.toString()).putString("coversTried", tried.toString()).apply();
            } catch (Exception ignored) { AppLog.w("LibraryLoader/findCovers#2", ignored); }
            final int f = found, m = missing;
            kit.ui.post(() -> {
                ma.coversRunning = false;
                if (f > 0) loadLocal();
                if (manual) ma.toast(m == 0 ? "Every album already has a cover" : "Found " + f + " of " + m + " missing covers");
            });
        });
    }

    /** v20.0 extra MediaStore columns: track (disc × 1000 + track), year, album artist; disc and genre on Android 11+. */
    static String[] scanColumns(int sdk, boolean extended) {
        List<String> c = new ArrayList<>(java.util.Arrays.asList(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATA));
        if (extended) {
            c.add(MediaStore.Audio.Media.TRACK);
            c.add(MediaStore.Audio.Media.YEAR);
            c.add("album_artist");   // MediaStore.Audio.AudioColumns.ALBUM_ARTIST; the column exists before API 30 too
            if (sdk >= 30) { c.add("disc_number"); c.add("genre"); }
        }
        return c.toArray(new String[0]);
    }

    /** Below Android 11 the genre is not a column; read the genre tables once per scan (one small query per genre). */
    private Map<Long, String> genresOldApi() {
        Map<Long, String> out = new java.util.HashMap<>();
        if (Build.VERSION.SDK_INT >= 30) return out;
        try (Cursor c = ma.getContentResolver().query(MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME}, null, null, null)) {
            if (c != null) while (c.moveToNext()) {
                String name = c.getString(1);
                if (name == null || name.trim().isEmpty()) continue;
                try (Cursor m = ma.getContentResolver().query(MediaStore.Audio.Genres.Members.getContentUri("external", c.getLong(0)),
                        new String[]{MediaStore.Audio.Genres.Members.AUDIO_ID}, null, null, null)) {
                    if (m != null) while (m.moveToNext()) { long id = m.getLong(0); if (!out.containsKey(id)) out.put(id, name.trim()); }
                } catch (Exception e) { AppLog.w("LibraryLoader/genres", e); }
            }
        } catch (Exception e) { AppLog.w("LibraryLoader/genres#2", e); }
        return out;
    }

    static String col(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        if (i < 0) return null;
        try { return c.getString(i); } catch (Exception e) { return null; }
    }

    /** v20.0: fill disc / track / year / album artist / genre for one row; file-name numbers when the tag has none. */
    static void albumFields(PlayerService.Track t, String trackRaw, String discRaw, String yearRaw, String albumArtist, String genre) {
        int raw = AlbumModel.num(trackRaw);
        t.disc = AlbumModel.discOf(raw);
        t.track = AlbumModel.trackOf(raw);
        int d = AlbumModel.num(discRaw);
        if (d > 0 && t.disc == 0) t.disc = d;
        if (t.track == 0) {
            int[] f = AlbumModel.fromFileName(t.path);
            t.track = f[1];
            if (t.disc == 0) t.disc = f[0];
        }
        t.year = AlbumModel.year(yearRaw);
        t.albumArtist = AlbumModel.real(albumArtist) ? albumArtist.trim() : "";
        t.genre = genre == null ? "" : genre.trim();
    }

    /** v20.4 (M4): each scan takes a number; a scan that finishes after a newer one started is dropped. */
    static final java.util.concurrent.atomic.AtomicInteger scanGen = new java.util.concurrent.atomic.AtomicInteger();

    /** Pure: true when the scan numbered [gen] is still the newest one. */
    static boolean current(int gen) { return gen == scanGen.get(); }

    void loadLocal() {
        final int gen = scanGen.incrementAndGet();
        AppExecutors.bg().execute(() -> {
            if (!current(gen)) return;   // a newer scan was asked for before this one started
            List<PlayerService.Track> list = new ArrayList<>();
            Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            boolean hideShort = prefs().getBoolean("hideShort", true);
            boolean tidy = prefs().getBoolean("cleanTags", true);   // v20.7 CleanTags
            JSONObject covers = AutoCatalog.covers(ma);
            java.util.Set<String> hiddenDirs = hiddenDirs();
            Map<Long, String> oldGenres = genresOldApi();
            Cursor c = null;
            java.util.Set<String> seen = new java.util.HashSet<>();
            try {
                try {
                    c = ma.getContentResolver().query(base, scanColumns(Build.VERSION.SDK_INT, true), MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                            MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
                } catch (Exception e) {   // a provider without one of the extra columns: scan as before
                    AppLog.w("LibraryLoader/extendedScan", e);
                    c = ma.getContentResolver().query(base, scanColumns(Build.VERSION.SDK_INT, false), MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                            MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
                }
                if (c != null) while (c.moveToNext()) {
                    long dur = c.getLong(5);
                    if (hideShort && dur > 0 && dur < 30000) continue; // skip short clips / ringtones
                    long id = c.getLong(0);
                    String title = c.getString(1);
                    String artist = c.getString(2);
                    if (artist == null || artist.equals("<unknown>")) artist = "Unknown artist";
                    String album = c.getString(3);
                    if (album == null) album = "Unknown album";
                    if (tidy) {   // v20.7: no "Telegram: @channel", links or ".mp3" in what the app shows
                        String[] ta = CleanTags.song(title, artist);
                        if (ta[0] != null) title = ta[0];
                        artist = ta[1];
                        album = CleanTags.name(album);
                    }
                    Uri u = ContentUris.withAppendedId(base, id);
                    PlayerService.Track t = new PlayerService.Track(title, artist + " • " + MainActivity.fmt(dur), u.toString(), false);
                    t.artist = artist; t.album = album; t.albumId = c.getLong(4);
                    t.duration = dur; t.dateAdded = c.getLong(6);
                    String data = c.getString(7);
                    t.path = data;
                    t.folder = data != null && data.lastIndexOf('/') > 0 ? data.substring(0, data.lastIndexOf('/')) : "Unknown folder";
                    seen.add(t.folder);
                    if (isHidden(t.folder, hiddenDirs)) continue;   // v20.5: subfolders too
                    String g = col(c, "genre");
                    if (g == null) g = oldGenres.get(id);
                    albumFields(t, col(c, MediaStore.Audio.Media.TRACK), col(c, "disc_number"), col(c, MediaStore.Audio.Media.YEAR), col(c, "album_artist"), g);
                    String cv = ImageLoader.realAlbum(t.album, t.folder)
                            ? covers.optString(String.valueOf(t.albumId), "") : covers.optString("u:" + id, "");
                    t.art = ImageLoader.localArt(u.toString(), cv);
                    list.add(t);
                }
            } catch (Exception ignored) { AppLog.w("LibraryLoader/loadLocal", ignored); }
            finally { if (c != null) try { c.close(); } catch (Exception ignored) { L.d("LibraryLoader/close", ignored); } }
            if (!current(gen)) return;
            try {   // v26.0: songs from music folders the user picked, that the media scan missed
                java.util.Set<String> names = new java.util.HashSet<>();
                for (PlayerService.Track t : list) if (t.path != null) names.add(t.path.substring(t.path.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT));
                if (!Folders.list(ma).isEmpty()) list.addAll(Folders.scan(ma, names, hideShort, hiddenDirs));
            } catch (Throwable e) { AppLog.w("Folders/scan", e); }
            if (!current(gen)) return;
            try {   // v20.5 (M3): new voice-note / call-recording folders are hidden on arrival
                android.content.SharedPreferences hp = prefs();
                java.util.Set<String> known = new java.util.HashSet<>(hp.getStringSet("knownDirs", new java.util.HashSet<>()));
                java.util.Set<String> add = autoHide(seen, known, hp.getStringSet("unhidDirs", new java.util.HashSet<>()), hiddenDirs);
                if (!add.isEmpty()) {
                    java.util.Set<String> h = hiddenDirs(); h.addAll(add);
                    hp.edit().putString("hiddenDirs", new JSONArray(h).toString()).apply();
                    for (int i = list.size() - 1; i >= 0; i--) if (isHidden(list.get(i).folder, add)) list.remove(i);
                    AutoCatalog.cache = null;
                }
                if (!known.containsAll(seen)) { known.addAll(seen); hp.edit().putStringSet("knownDirs", known).apply(); }
            } catch (Throwable e) { AppLog.w("autoHide", e); }
            // v20.5 (H2): move favourites, playlists, queues and stats to songs whose id changed (restore, new phone)
            final android.content.SharedPreferences sp = prefs();
            int relinked = 0; boolean relinkRan = !sp.getBoolean(Relink.MIGRATED, false) || sp.getBoolean(Relink.PENDING, false);
            try { relinked = Relink.run(ma, list, sp); } catch (Throwable e) { AppLog.w("Relink", e); }
            final boolean reloadSaved = relinked > 0 || relinkRan;
            if (!current(gen)) return;
            SortKey.warm(list);   // v20.4: sort and search keys built here, not on the first keystroke
            final AlbumModel.Lib grouped = AlbumModel.group(list, Tr.on);   // v20.0: disc → track order, album artists, compilations
            for (MainActivity.Album a : grouped.albums) { SearchNorm.groupName(a); SearchNorm.groupSub(a); }
            for (MainActivity.Album a : grouped.artists) SearchNorm.groupName(a);
            for (MainActivity.Album a : grouped.folders) { SearchNorm.groupName(a); SearchNorm.groupSub(a); }
            kit.ui.post(() -> {
                if (!current(gen)) return;   // v20.4 (M4): an older scan finishing late never replaces a newer library
                if (reloadSaved) loadFavs();   // v20.5: favourites and playlists as Relink rewrote them
                lib.setScan(list, grouped);   // v20.2: songs, the background copy (v19.1) and the groups in one step
                ma.libraryScreen.filterLibrary();
                try { ma.firstRun.onLibraryLoaded(); } catch (Throwable t) { AppLog.w("firstRun lib", t); }
                // v14.6: sound analysis and cover search wait a few seconds so the first scroll stays smooth
                kit.ui.postDelayed(() -> {
                    if (ma.isFinishing() || !current(gen)) return;   // v20.4: only the newest scan queues the follow-up work
                    try { if (prefs().getBoolean("soundScan", true)) Sound.scan(ma, new ArrayList<>(list), 150); } catch (Throwable t) { AppLog.w("soundScan", t); }
                    try { if (prefs().getBoolean("autoCovers", true)) findCovers(false); } catch (Throwable t) { AppLog.w("findCovers", t); }
                }, 5000);
            });
        });
    }

    // ---------- favorites ----------
    void loadFavs() {
        lib.favs.clear();
        lib.favs.addAll(PlayerService.tracksFromJson(Store.get(ma, "ui/favs", "[]")));
        ma.playlistOps.loadPlaylists();
    }
}
