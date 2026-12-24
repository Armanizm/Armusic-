package com.arman.musicplayer;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import android.net.Uri;
import android.provider.MediaStore;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The browse tree Android Auto shows: Shuffle all, Favorites, Playlists, Albums, Artists, Songs. */
public class AutoCatalog {
    static class Pick { List<PlayerService.Track> list = new ArrayList<>(); int index = 0; boolean shuffle = false; }

    static List<PlayerService.Track> cache;
    static long cacheAt = 0;

    static synchronized List<PlayerService.Track> songs(Context c) {
        if (cache != null && System.currentTimeMillis() - cacheAt < 60000) return cache;
        List<PlayerService.Track> list = new ArrayList<>();
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        // v20.1: same columns as the library scan (track / disc / year / album artist / genre, date added, path)
        String[] cols = LibraryLoader.scanColumns(android.os.Build.VERSION.SDK_INT, true);
        boolean hideShort = c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("hideShort", true);
        boolean tidy = c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("cleanTags", true);   // v20.7
        JSONObject covers = covers(c);
        Cursor q0;
        try { q0 = c.getContentResolver().query(base, cols, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"); }
        catch (Exception e) {
            q0 = c.getContentResolver().query(base, LibraryLoader.scanColumns(android.os.Build.VERSION.SDK_INT, false), MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
        }
        try (Cursor cu = q0) {
            if (cu != null) while (cu.moveToNext()) {
                long dur = cu.getLong(5);
                if (hideShort && dur > 0 && dur < 30000) continue;
                Uri u = ContentUris.withAppendedId(base, cu.getLong(0));
                String artist = cu.getString(2);
                if (artist == null || artist.equals("<unknown>")) artist = "Unknown artist";
                String album = cu.getString(3) == null ? "Unknown album" : cu.getString(3);
                String title = cu.getString(1);
                if (tidy) {   // v20.7: the car shows the same tidy names as the phone
                    String[] ta = CleanTags.song(title, artist);
                    if (ta[0] != null) title = ta[0];
                    artist = ta[1];
                    album = CleanTags.name(album);
                }
                PlayerService.Track t = new PlayerService.Track(title, artist, u.toString(), false);
                t.artist = artist; t.album = album; t.albumId = cu.getLong(4); t.duration = dur;
                t.dateAdded = cu.getLong(6);
                t.path = cu.getString(7);
                t.folder = t.path != null && t.path.lastIndexOf('/') > 0 ? t.path.substring(0, t.path.lastIndexOf('/')) : "Unknown folder";
                LibraryLoader.albumFields(t, LibraryLoader.col(cu, MediaStore.Audio.Media.TRACK), LibraryLoader.col(cu, "disc_number"),
                        LibraryLoader.col(cu, MediaStore.Audio.Media.YEAR), LibraryLoader.col(cu, "album_artist"), LibraryLoader.col(cu, "genre"));
                String cv = covers.optString(String.valueOf(t.albumId), "");
                if (!ImageLoader.realAlbum(album, null)) cv = covers.optString("u:" + cu.getLong(0), "");
                t.art = ImageLoader.localArt(u.toString(), cv);
                list.add(t);
            }
        } catch (Exception ignored) { AppLog.w("AutoCatalog/songs", ignored); }
        cache = list; cacheAt = System.currentTimeMillis();
        return list;
    }

    static JSONObject covers(Context c) {
        try { return new JSONObject(c.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("covers", "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }

    static List<PlayerService.Track> favs(Context c) {
        return PlayerService.tracksFromJson(Store.get(c, "ui/favs", "[]"));
    }

    static Map<String, List<PlayerService.Track>> playlists(Context c) {
        Map<String, List<PlayerService.Track>> m = new LinkedHashMap<>();
        try {
            JSONArray arr = new JSONArray(Store.get(c, "ui/playlists", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                JSONArray t = o.optJSONArray("tracks");
                m.put(o.optString("name"), PlayerService.tracksFromJson(t == null ? "[]" : t.toString()));
            }
        } catch (Exception ignored) { AppLog.w("AutoCatalog/playlists", ignored); }
        return m;
    }

    static Map<String, List<PlayerService.Track>> group(List<PlayerService.Track> all, boolean byAlbum) {
        Map<String, List<PlayerService.Track>> m = new LinkedHashMap<>();
        for (PlayerService.Track t : all) {
            String k = byAlbum ? String.valueOf(t.albumId) : t.artist;
            List<PlayerService.Track> l = m.get(k);
            if (l == null) { l = new ArrayList<>(); m.put(k, l); }
            l.add(t);
        }
        for (List<PlayerService.Track> l : m.values())   // v20.1: albums play disc → track, artists year → album → track
            java.util.Collections.sort(l, byAlbum ? AlbumModel.ALBUM_ORDER : AlbumModel.ARTIST_ORDER);
        return m;
    }

    // ---------- v18.5: Media3 browse tree (MediaLibrarySession) ----------
    /** Where the tree's data comes from: the device library in the app, fakes in unit tests. */
    interface Source {
        List<PlayerService.Track> songs();
        List<PlayerService.Track> favs();
        Map<String, List<PlayerService.Track>> playlists();
        /** v20.1 smart playlists by name, already evaluated (none by default). */
        default Map<String, List<PlayerService.Track>> smart() { return new LinkedHashMap<>(); }
    }

    /** v20.1: every smart playlist (built-in and the user's) evaluated against the songs, favourites and play stats. */
    static Map<String, List<PlayerService.Track>> smart(Context c, List<PlayerService.Track> songs, List<PlayerService.Track> favs) {
        Map<String, List<PlayerService.Track>> m = new LinkedHashMap<>();
        try {
            SmartRules.Ctx x = SmartRules.Ctx.of(songs, Stats.obj(c, "counts"), Stats.obj(c, "last"), favs, System.currentTimeMillis());
            for (SmartRules.Rule r : SmartRules.all(c)) {
                List<PlayerService.Track> l = SmartRules.eval(r, x);
                if (!l.isEmpty()) m.put(r.name, l);
            }
        } catch (Exception e) { AppLog.w("AutoCatalog/smart", e); }
        return m;
    }

    // v20.4 (M2): the evaluated smart lists, reused while the songs, favourites, play stats, rules and day are the same
    private static String smartKey;
    private static Map<String, List<PlayerService.Track>> smartCache;

    /** Pure: the cache key of one smart-list evaluation. */
    static String smartKey(List<PlayerService.Track> songs, String favs, String counts, String last, String rules, long now) {
        return System.identityHashCode(songs) + ":" + songs.size() + ":" + favs.hashCode() + ":" + counts.hashCode() + ":" + last.hashCode()
                + ":" + rules.hashCode() + ":" + (now / 3_600_000L);   // "days ago" rules move with time: at most an hour old
    }

    static synchronized Map<String, List<PlayerService.Track>> smartCached(Context c) {
        List<PlayerService.Track> songs = songs(c);
        String k = smartKey(songs, Store.get(c, "ui/favs", "[]"), Stats.raw(c, "counts"), Stats.raw(c, "last"),
                Store.get(c, SmartRules.KEY, "[]"), System.currentTimeMillis());
        if (smartCache == null || !k.equals(smartKey)) { smartCache = smart(c, songs, favs(c)); smartKey = k; }
        return smartCache;
    }

    static Source source(final Context c) {
        return new Source() {
            @Override public List<PlayerService.Track> songs() { return AutoCatalog.songs(c); }
            @Override public List<PlayerService.Track> favs() { return AutoCatalog.favs(c); }
            @Override public Map<String, List<PlayerService.Track>> playlists() { return AutoCatalog.playlists(c); }
            @Override public Map<String, List<PlayerService.Track>> smart() { return AutoCatalog.smartCached(c); }
        };
    }

    static final String ROOT = "root";
    /** Untrusted callers get this root: it has no children (the connection still works). */
    static final String EMPTY_ROOT = "__empty__";
    /** Android Auto shows about 100 items per list: longer nodes are split into "1–100", "101–200", ... folders. */
    static final int PAGE = 100;
    static final String CHUNK = "#p:";
    /** Authority of ArtProvider (content:// artwork for the car), or null (unit tests: http artwork only). */
    static String artAuthority;

    static MediaItem folder(String id, String title, String sub) {
        return new MediaItem.Builder().setMediaId(id).setMediaMetadata(new MediaMetadata.Builder()
                .setTitle(title).setSubtitle(sub).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build();
    }

    static MediaItem playable(String id, PlayerService.Track t, String sub) {
        MediaMetadata.Builder m = new MediaMetadata.Builder().setTitle(t.title).setSubtitle(sub).setArtist(t.artist)
                .setAlbumTitle(t.album).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC);
        Uri art = artUri(t);
        if (art != null) m.setArtworkUri(art);
        return new MediaItem.Builder().setMediaId(id).setMediaMetadata(m.build()).build();
    }

    static Uri artUri(PlayerService.Track t) {
        String a = t.art == null ? "" : t.art;
        int bar = a.indexOf("|http");
        if (a.startsWith("http")) return Uri.parse(a);
        if (bar >= 0) return Uri.parse(a.substring(bar + 1));
        String id = ArtProvider.audioId(t.uri);
        if (artAuthority != null && id != null) return Uri.parse("content://" + artAuthority + "/" + id);
        return null;
    }

    /** The children of a node, paged at {@link #PAGE}. */
    static List<MediaItem> children(Context c, String parent) { return children(source(c), parent); }

    static List<MediaItem> children(Source s, String parent) {
        if (parent == null || EMPTY_ROOT.equals(parent)) return new ArrayList<>();
        int k = parent.lastIndexOf(CHUNK);
        if (k > 0) {
            List<MediaItem> all = full(s, parent.substring(0, k));
            try {
                int n = Integer.parseInt(parent.substring(k + CHUNK.length()));
                return n < 0 ? new ArrayList<>() : new ArrayList<>(page(all, n, PAGE));
            } catch (NumberFormatException e) { return new ArrayList<>(); }
        }
        List<MediaItem> all = full(s, parent);
        if (all.size() <= PAGE) return all;
        List<MediaItem> out = new ArrayList<>();
        for (int n = 0; n * PAGE < all.size(); n++) {
            int from = n * PAGE, to = Math.min(all.size(), from + PAGE);
            out.add(folder(parent + CHUNK + n, (from + 1) + "–" + to,
                    all.get(from).mediaMetadata.title + " – " + all.get(to - 1).mediaMetadata.title));
        }
        return out;
    }

    /** One page of a list (Media3 page / pageSize); empty past the end. */
    static <T> List<T> page(List<T> list, int page, int pageSize) {
        if (page < 0 || pageSize <= 0) return new ArrayList<>();
        long from = (long) page * pageSize;
        if (from >= list.size()) return new ArrayList<>();
        return list.subList((int) from, (int) Math.min(list.size(), from + pageSize));
    }

    /** Every child of a node before paging (same tree and caps as the v18.4 AutoService). */
    static List<MediaItem> full(Source s, String parent) {
        List<MediaItem> out = new ArrayList<>();
        try {
            if (ROOT.equals(parent)) {
                List<PlayerService.Track> all = s.songs();
                MediaItem sh = new MediaItem.Builder().setMediaId("shuffle").setMediaMetadata(new MediaMetadata.Builder()
                        .setTitle(Tr.t("Shuffle all")).setSubtitle(Tr.count(all.size(), "song", "songs"))
                        .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()).build();
                out.add(sh);
                out.add(folder("favs", Tr.t("Favorites"), null));
                out.add(folder("pls", Tr.t("Playlists"), null));
                out.add(folder("smart", Tr.t("Smart playlists"), null));   // v20.1
                out.add(folder("albums", Tr.t("Albums"), null));
                out.add(folder("artists", Tr.t("Artists"), null));
                out.add(folder("songs", Tr.t("Songs"), null));
            } else if ("favs".equals(parent)) {
                List<PlayerService.Track> f = s.favs();
                for (int i = 0; i < f.size() && i < 300; i++) out.add(playable("fav:" + i, f.get(i), f.get(i).artist));
            } else if ("pls".equals(parent)) {
                for (Map.Entry<String, List<PlayerService.Track>> e : s.playlists().entrySet())
                    out.add(folder("pl:" + e.getKey(), e.getKey(), Tr.count(e.getValue().size(), "song", "songs")));
            } else if (parent.startsWith("pl:")) {
                List<PlayerService.Track> l = s.playlists().get(parent.substring(3));
                if (l != null) for (int i = 0; i < l.size() && i < 300; i++)
                    out.add(playable("plt:" + i + ":" + parent.substring(3), l.get(i), l.get(i).artist));
            } else if ("smart".equals(parent)) {
                for (Map.Entry<String, List<PlayerService.Track>> e : s.smart().entrySet())
                    out.add(folder("sm:" + e.getKey(), Tr.t(e.getKey()), Tr.count(e.getValue().size(), "song", "songs")));
            } else if (parent.startsWith("sm:")) {
                List<PlayerService.Track> l = s.smart().get(parent.substring(3));
                if (l != null) for (int i = 0; i < l.size() && i < 300; i++)
                    out.add(playable("smt:" + i + ":" + parent.substring(3), l.get(i), l.get(i).artist));
            } else if ("albums".equals(parent)) {
                for (Map.Entry<String, List<PlayerService.Track>> e : group(s.songs(), true).entrySet())
                    out.add(folder("al:" + e.getKey(), e.getValue().get(0).album, e.getValue().get(0).artist));
            } else if (parent.startsWith("al:")) {
                List<PlayerService.Track> l = group(s.songs(), true).get(parent.substring(3));
                if (l != null) for (int i = 0; i < l.size(); i++) out.add(playable("alt:" + i + ":" + parent.substring(3), l.get(i), l.get(i).artist));
            } else if ("artists".equals(parent)) {
                for (Map.Entry<String, List<PlayerService.Track>> e : group(s.songs(), false).entrySet())
                    out.add(folder("ar:" + e.getKey(), e.getKey(), Tr.count(e.getValue().size(), "song", "songs")));
            } else if (parent.startsWith("ar:")) {
                List<PlayerService.Track> l = group(s.songs(), false).get(parent.substring(3));
                if (l != null) for (int i = 0; i < l.size(); i++) out.add(playable("art:" + i + ":" + parent.substring(3), l.get(i), l.get(i).album));
            } else if ("songs".equals(parent)) {
                List<PlayerService.Track> all = s.songs();
                for (int i = 0; i < all.size() && i < 500; i++) out.add(playable("song:" + i, all.get(i), all.get(i).artist));
            }
        } catch (Exception ignored) { AppLog.w("AutoCatalog/children", ignored); }
        return out;
    }

    /** onGetItem: a folder or playable by id, or null for an unknown id. */
    static MediaItem item(Source s, String id) {
        if (id == null || EMPTY_ROOT.equals(id)) return null;
        if (ROOT.equals(id)) return folder(ROOT, "Armusic", null);
        int k = id.lastIndexOf(CHUNK);
        if (k > 0) {
            for (MediaItem m : children(s, id.substring(0, k))) if (id.equals(m.mediaId)) return m;
            return null;
        }
        for (MediaItem m : full(s, ROOT)) if (id.equals(m.mediaId)) return m;
        if (id.startsWith("pl:") || id.startsWith("al:") || id.startsWith("ar:") || id.startsWith("sm:")) {
            String parent = id.startsWith("pl:") ? "pls" : id.startsWith("al:") ? "albums" : id.startsWith("sm:") ? "smart" : "artists";
            for (MediaItem m : full(s, parent)) if (id.equals(m.mediaId)) return m;
            return null;
        }
        Pick p = resolve(s, id);
        if (p == null || p.list.isEmpty() || !playableId(id)) return null;
        PlayerService.Track t = p.list.get(p.index);
        return playable(id, t, t.artist);
    }

    static boolean playableId(String id) {
        return id.startsWith("fav:") || id.startsWith("song:") || id.startsWith("plt:") || id.startsWith("alt:")
                || id.startsWith("art:") || id.startsWith("srch:") || id.startsWith("smt:");
    }

    /** onGetSearchResult: playable results (title matches first, then artist / album), capped at {@link #PAGE}. */
    static List<MediaItem> searchItems(Source s, String q) {
        List<MediaItem> out = new ArrayList<>();
        if (q == null || q.trim().isEmpty()) return out;
        Pick p = search(s, q);
        for (int i = 0; i < p.list.size() && i < PAGE; i++) out.add(playable("srch:" + i + ":" + q, p.list.get(i), p.list.get(i).artist));
        return out;
    }

    /** onAddMediaItems / onSetMediaItems: a browsed id becomes an item with the real track URI and metadata. The media
     *  id is kept, so SessionPlayer still plays the whole list it came from. Unknown items (resume, search) pass through. */
    static MediaItem resolveItem(Source s, MediaItem in) {
        if (in == null || in.mediaId == null || in.mediaId.isEmpty() || in.localConfiguration != null) return in;
        if (!playableId(in.mediaId) && !"shuffle".equals(in.mediaId)) return in;
        Pick p = resolve(s, in.mediaId);
        if (p == null || p.list.isEmpty()) return in;
        PlayerService.Track t = p.list.get(p.index);
        if (t.uri == null) return in;
        return in.buildUpon().setUri(t.uri).setMediaMetadata(playable(in.mediaId, t, t.artist).mediaMetadata).build();
    }

    static Pick resolve(Context c, String id) { return resolve(source(c), id); }

    static Pick resolve(Source s, String id) {
        Pick p = new Pick();
        try {
            if ("shuffle".equals(id)) {
                p.list = s.songs(); p.shuffle = true;
                p.index = p.list.isEmpty() ? 0 : new java.util.Random().nextInt(p.list.size());
            } else if (id.startsWith("fav:")) { p.list = s.favs(); p.index = Integer.parseInt(id.substring(4)); }
            else if (id.startsWith("song:")) { p.list = s.songs(); p.index = Integer.parseInt(id.substring(5)); }
            else {
                String[] parts = id.split(":", 3);
                int i = Integer.parseInt(parts[1]);
                List<PlayerService.Track> l = null;
                if ("plt".equals(parts[0])) l = s.playlists().get(parts[2]);
                else if ("alt".equals(parts[0])) l = group(s.songs(), true).get(parts[2]);
                else if ("art".equals(parts[0])) l = group(s.songs(), false).get(parts[2]);
                else if ("srch".equals(parts[0])) l = search(s, parts[2]).list;
                else if ("smt".equals(parts[0])) l = s.smart().get(parts[2]);
                if (l != null) { p.list = l; p.index = i; }
            }
            if (p.index < 0 || p.index >= p.list.size()) p.index = 0;
        } catch (Exception e) { return null; }
        return p;
    }

    static Pick search(Context c, String q) { return search(source(c), q); }

    static Pick search(Source s, String q) {
        Pick p = new Pick();
        List<PlayerService.Track> all = s.songs();
        if (q == null || q.trim().isEmpty()) {
            p.list = all; p.shuffle = true;
            p.index = all.isEmpty() ? 0 : new java.util.Random().nextInt(all.size());
            return p;
        }
        // v20.1: Persian-aware (SearchNorm): Arabic ي/ك, ZWNJ, diacritics and digits don't matter
        String l = SearchNorm.norm(q), lc = SearchNorm.compact(l);
        List<PlayerService.Track> byArtist = new ArrayList<>();
        for (PlayerService.Track t : all) {
            String[] f = SearchNorm.fields(t);
            if (f[0].contains(l) || (!lc.isEmpty() && SearchNorm.compact(f[0]).contains(lc))) { p.list.add(t); }
            else if ((f[1] + " " + f[2]).contains(l) || (!lc.isEmpty() && SearchNorm.compact(f[1] + f[2]).contains(lc))) byArtist.add(t);
        }
        p.list.addAll(byArtist);
        return p;
    }
}
