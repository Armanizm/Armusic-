package com.arman.musicplayer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Network catalogue fetchers: radio-browser, Deezer, Audius, Jamendo, ccMixter, archive.org.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class OnlineSources {
    final MainActivity ma;

    OnlineSources(MainActivity ma) { this.ma = ma; }

    static String radioTag(String g) {
        if (g == null) return "pop";
        String l = g.toLowerCase(java.util.Locale.ROOT);
        if (l.contains("rap") || l.contains("hip")) return "hip hop";
        if (l.contains("r&b") || l.contains("soul")) return "rnb";
        if (l.contains("dance") || l.contains("electro")) return "dance";
        if (l.contains("rock")) return "rock";
        if (l.contains("metal")) return "metal";
        if (l.contains("jazz")) return "jazz";
        if (l.contains("classical")) return "classical";
        if (l.contains("latin") || l.contains("reggaeton")) return "latin";
        if (l.contains("country")) return "country";
        if (l.contains("alternative") || l.contains("indie")) return "indie";
        if (l.contains("reggae")) return "reggae";
        if (l.contains("blues")) return "blues";
        if (l.contains("film") || l.contains("soundtrack")) return "soundtrack";
        return "pop";
    }

    List<PlayerService.Track> radioStations(String url) { return radioStations(url, false); }

    List<PlayerService.Track> radioStations(String url, boolean musicOnly) {
        try { return parseRadioStations(MainActivity.get(url), musicOnly); }
        catch (Exception x11) { AppLog.w("radioStations", x11); return new ArrayList<>(); }
    }

    /** v16.6 (moved out of radioStations, for tests): radio-browser station JSON -> live tracks. */
    static List<PlayerService.Track> parseRadioStations(String json, boolean musicOnly) {
        List<PlayerService.Track> st = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String u = o.optString("url_resolved", o.optString("url"));
                if (u == null || u.isEmpty() || !seen.add(u)) continue;
                if (o.has("lastcheckok") && o.optInt("lastcheckok", 1) == 0) continue;   // v23.3: radio-browser's own check says it's down
                if (DeadStations.isDead(u)) continue;   // v23.3: it stopped answering here in the last day
                if (musicOnly) {
                    String tg = (o.optString("tags") + "," + o.optString("name")).toLowerCase(java.util.Locale.ROOT);
                    if (tg.contains("news") || tg.contains("talk") || tg.contains("christian") || tg.contains("relig") || tg.contains("quran")
                            || tg.contains("farda") || tg.contains("international") || tg.contains(" tv") || tg.contains("turk")) continue;
                }
                String country = o.optString("country");
                PlayerService.Track t = new PlayerService.Track(o.optString("name").trim(), "LIVE" + (country.isEmpty() ? "" : " • " + country), u, true);
                String fav = o.optString("favicon");
                t.art = fav.startsWith("http") ? fav : null;
                t.artist = country; t.source = "Radio";
                st.add(t);
            }
        } catch (Exception x11) { AppLog.w("radioStations", x11); }
        return st;
    }

    List<PlayerService.Track> deezerTracks(String url, MainActivity.Ent album) {
        try { return parseDeezerTracks(MainActivity.get(url), album); }
        catch (Exception x11) { AppLog.w("deezerTracks", x11); return new ArrayList<>(); }
    }

    /** v16.6 (moved out of deezerTracks, for tests): Deezer track JSON -> 30 s preview tracks. */
    static List<PlayerService.Track> parseDeezerTracks(String json, MainActivity.Ent album) {
        List<PlayerService.Track> st = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(json).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.optBoolean("readable", true) || o.optString("preview").isEmpty()) continue;
                String artist = o.optJSONObject("artist") != null ? o.getJSONObject("artist").optString("name") : "";
                long dur = o.optLong("duration") * 1000;
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), artist + " • preview of " + MainActivity.fmt(dur),
                        "deezer:" + o.optLong("id"), false);
                JSONObject al = o.optJSONObject("album");
                if (al != null) { t.art = al.optString("cover_xl", al.optString("cover_big", null)); t.album = al.optString("title"); }
                else if (album != null) { t.art = album.art; t.album = album.name; }
                t.artist = artist; t.duration = dur; t.source = "Deezer";
                st.add(t);
            }
        } catch (Exception x11) { AppLog.w("deezerTracks", x11); }
        return st;
    }

    List<MainActivity.Ent> deezerArtists(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 0; e.src = "Deezer";
                e.id = String.valueOf(o.optLong("id")); e.name = o.optString("name");
                int fans = o.optInt("nb_fan");
                e.sub = fans >= 1000000 ? (fans / 1000000) + "M fans" : fans >= 1000 ? (fans / 1000) + "K fans" : fans > 0 ? fans + " fans" : "";
                e.art = o.optString("picture_xl", o.optString("picture_big", null));
                out.add(e);
            }
        } catch (Exception x11) { AppLog.w("deezerArtists", x11); }
        return out;
    }

    List<MainActivity.Ent> deezerAlbums(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Deezer";
                e.id = String.valueOf(o.optLong("id")); e.name = o.optString("title");
                JSONObject ar = o.optJSONObject("artist");
                String yr = o.optString("release_date", "");
                e.sub = ar != null ? ar.optString("name") : (yr.length() >= 4 ? yr.substring(0, 4) : o.optString("record_type"));
                e.art = o.optString("cover_xl", o.optString("cover_big", null));
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/deezerAlbums", ignored); }
        return out;
    }
    List<PlayerService.Track> audiusTracks(String url) {
        try { return parseAudiusTracks(MainActivity.get(url)); }
        catch (Exception x11) { AppLog.w("audiusTracks", x11); return new ArrayList<>(); }
    }

    /** v16.6 (moved out of audiusTracks, for tests): Audius track JSON -> full-length stream tracks. */
    static List<PlayerService.Track> parseAudiusTracks(String json) {
        List<PlayerService.Track> st = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(json).getJSONArray("data");
            String base = "https://api.audius.co/v1/tracks/";
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.optBoolean("is_streamable", true)) continue;
                String id = o.optString("id");
                String artist = o.optJSONObject("user") != null ? o.getJSONObject("user").optString("name") : "";
                long dur = o.optLong("duration") * 1000;
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), artist + " • " + MainActivity.fmt(dur),
                        base + id + "/stream?app_name=Armusic", false);
                JSONObject artw = o.optJSONObject("artwork");
                if (artw != null) t.art = artw.optString("480x480", null);
                t.artist = artist; t.duration = dur; t.source = "Audius";
                if (o.optBoolean("is_downloadable")) t.downloadUrl = base + id + "/download?app_name=Armusic";
                st.add(t);
            }
        } catch (Exception x11) { AppLog.w("audiusTracks", x11); }
        return st;
    }

    // ---------- v8.6 Internet Archive netlabels (full, free, no key) and Jamendo (full, free client ID) ----------
    static long parseLen(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            if (s.contains(":")) { long t = 0; for (String p : s.split(":")) t = t * 60 + Long.parseLong(p.trim().split("\\.")[0]); return t * 1000; }
            return (long) (Double.parseDouble(s) * 1000);
        } catch (Exception e) { return 0; }
    }

    /** Releases on archive.org netlabels tagged with [subject], most-downloaded first; up to [perItem] songs each. */
    List<PlayerService.Track> archiveTracks(String subject, int items, int perItem, java.util.Random r) {
        List<PlayerService.Track> out = new ArrayList<>();
        try {
            String q = "collection:netlabels AND mediatype:audio AND (subject:(\"" + subject + "\") OR title:(\"" + subject + "\"))";
            JSONArray docs = new JSONObject(MainActivity.get("https://archive.org/advancedsearch.php?q=" + MainActivity.enc(q)
                    + "&fl%5B%5D=identifier&fl%5B%5D=creator&rows=40&sort%5B%5D=downloads+desc&output=json"))
                    .getJSONObject("response").getJSONArray("docs");
            List<JSONObject> l = new ArrayList<>();
            for (int i = 0; i < docs.length(); i++) l.add(docs.getJSONObject(i));
            if (r != null) java.util.Collections.shuffle(l, r);
            int took = 0;
            for (JSONObject d : l) {
                if (took >= items) break;
                String creator = d.optString("creator", "");
                if (creator.isEmpty() || creator.equalsIgnoreCase("various") || creator.toLowerCase(java.util.Locale.ROOT).startsWith("various")) continue;
                String id = d.optString("identifier");
                try {
                    JSONObject md = new JSONObject(MainActivity.get("https://archive.org/metadata/" + MainActivity.enc(id)));
                    JSONArray files = md.optJSONArray("files");
                    JSONObject meta = md.optJSONObject("metadata");
                    String album = meta == null ? "" : meta.optString("title");
                    String art = "https://archive.org/services/img/" + id;
                    int n = 0;
                    if (files != null) for (int i = 0; i < files.length() && n < perItem; i++) {
                        JSONObject f = files.getJSONObject(i);
                        if (!f.optString("format").contains("MP3") || f.optString("name").contains("_64kb")) continue;
                        long dur = parseLen(f.optString("length"));
                        String title = f.optString("title", f.optString("name").replaceAll("\\.mp3$", "").replace('_', ' '));
                        String artist = f.optString("artist", f.optString("creator", creator));
                        PlayerService.Track t = new PlayerService.Track(title, artist + " • " + MainActivity.fmt(dur),
                                "https://archive.org/download/" + id + "/" + android.net.Uri.encode(f.optString("name"), "/"), false);
                        t.artist = artist; t.duration = dur; t.source = "Archive"; t.album = album; t.art = art;
                        t.downloadUrl = t.uri;
                        if (Taste.junkTrack(t)) continue;
                        out.add(t); n++;
                    }
                    if (n > 0) took++;
                } catch (Exception x11) { AppLog.w("archiveTracks", x11); }
            }
        } catch (Exception x11) { AppLog.w("archiveTracks", x11); }
        return out;
    }

    String jamendoKey() { return ma.getSharedPreferences("keys", MainActivity.MODE_PRIVATE).getString("jamendo", ""); }

    List<PlayerService.Track> jamendoTracks(String tags, int limit) {
        List<PlayerService.Track> out = new ArrayList<>();
        String key = jamendoKey();
        if (key.isEmpty()) {   // no key: Jamendo through Openverse (smaller, but full songs)
            List<PlayerService.Track> ov = jamendoTracks("tags=" + MainActivity.enc(tags));
            if (ov.size() < 5) ov.addAll(jamendoTracks("q=" + MainActivity.enc(tags)));
            for (PlayerService.Track t : ov) if (!Taste.junkTrack(t)) out.add(t);
            return out;
        }
        try {
            out.addAll(parseJamendoTracks(MainActivity.get("https://api.jamendo.com/v3.0/tracks/?format=json&audioformat=mp32&order=popularity_total&limit=" + limit
                    + "&client_id=" + MainActivity.enc(key) + "&fuzzytags=" + MainActivity.enc(tags.replace(' ', '+')))));
        } catch (Exception x11) { AppLog.w("jamendoTracks", x11); }
        return out;
    }

    /** v16.6 (moved out of jamendoTracks, for tests): Jamendo API JSON -> tracks, junk filtered out. */
    static List<PlayerService.Track> parseJamendoTracks(String json) {
        List<PlayerService.Track> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(json).optJSONArray("results");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String audio = o.optString("audio", "");
                if (audio.isEmpty()) continue;
                long dur = o.optLong("duration") * 1000;
                PlayerService.Track t = new PlayerService.Track(o.optString("name"), o.optString("artist_name") + " • " + MainActivity.fmt(dur), audio, false);
                t.artist = o.optString("artist_name"); t.duration = dur; t.source = "Jamendo";
                t.album = o.optString("album_name"); t.art = o.optString("image", null);
                if (o.optBoolean("audiodownload_allowed")) t.downloadUrl = o.optString("audiodownload", null);
                if (!Taste.junkTrack(t)) out.add(t);
            }
        } catch (Exception x11) { AppLog.w("jamendoTracks", x11); }
        return out;
    }

    List<MainActivity.Ent> audiusUsers(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (o.optInt("track_count") == 0) continue;
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 0; e.src = "Audius";
                e.id = o.optString("id"); e.name = o.optString("name");
                int fc = o.optInt("follower_count");
                e.sub = fc >= 1000 ? (fc / 1000) + "K followers" : fc + " followers";
                JSONObject pp = o.optJSONObject("profile_picture");
                if (pp != null) e.art = pp.optString("480x480", null);
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/audiusUsers", ignored); }
        return out;
    }

    List<MainActivity.Ent> deezerPlaylists(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Deezer"; e.id = "pl" + o.optLong("id");
                e.name = o.optString("title");
                int n = o.optInt("nb_tracks");
                JSONObject u = o.optJSONObject("user");
                e.sub = (u != null && !u.optString("name").isEmpty() ? u.optString("name") + " • " : "") + (n > 0 ? Tr.count(n, "song", "songs") : "Playlist");
                e.art = o.optString("picture_xl", o.optString("picture_big", null));
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/deezerPlaylists", ignored); }
        return out;
    }

    List<MainActivity.Ent> audiusPlaylists(String url) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get(url)).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Audius";
                e.id = o.optString("id"); e.name = o.optString("playlist_name");
                e.sub = o.optJSONObject("user") != null ? o.getJSONObject("user").optString("name") : "";
                JSONObject artw = o.optJSONObject("artwork");
                if (artw != null) e.art = artw.optString("480x480", null);
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/audiusPlaylists", ignored); }
        return out;
    }

    List<PlayerService.Track> jamendoTracks(String params) {
        List<PlayerService.Track> st = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(MainActivity.get("https://api.openverse.org/v1/audio/?source=jamendo&page_size=20&" + params)).getJSONArray("results");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String u = o.optString("url");
                if (!u.startsWith("http")) continue;
                long dur = o.optLong("duration");
                String artist = o.optString("creator");
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), artist + (dur > 0 ? " • " + MainActivity.fmt(dur) : ""), u, false);
                t.art = o.optString("thumbnail", null);
                JSONObject set = o.optJSONObject("audio_set");
                if (set != null) t.album = set.optString("title", "");
                t.artist = artist; t.duration = dur; t.source = "Jamendo"; t.downloadUrl = u;
                st.add(t);
            }
        } catch (Exception x11) { AppLog.w("jamendoOpenverse", x11); }
        return st;
    }

    List<PlayerService.Track> ccmixterTracks(String params) {
        List<PlayerService.Track> st = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(MainActivity.get("https://ccmixter.org/api/query?f=json&limit=30&sort=rank&" + params));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                JSONArray files = o.optJSONArray("files");
                String u = null, len = "";
                if (files != null) for (int k = 0; k < files.length(); k++) {
                    JSONObject fo = files.getJSONObject(k);
                    String du = fo.optString("download_url");
                    if (du.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3")) {
                        u = du.replace("http://", "https://");
                        JSONObject fi = fo.optJSONObject("file_format_info");
                        if (fi != null) len = fi.optString("ps");
                        break;
                    }
                }
                if (u == null) continue;
                String artist = o.optString("user_real_name", o.optString("user_name"));
                PlayerService.Track t = new PlayerService.Track(o.optString("upload_name"), artist + (len.isEmpty() ? "" : " • " + len), u, false);
                t.artist = artist; t.source = "ccMixter"; t.downloadUrl = u;
                st.add(t);
            }
        } catch (Exception x11) { AppLog.w("ccmixterTracks", x11); }
        return st;
    }

    List<MainActivity.Ent> archiveAlbums(String q, int rows) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try {
            String url = "https://archive.org/advancedsearch.php?q=" + MainActivity.enc(q)
                    + "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&rows=" + rows + "&sort%5B%5D=downloads+desc&output=json";
            JSONArray docs = new JSONObject(MainActivity.get(url)).getJSONObject("response").getJSONArray("docs");
            for (int i = 0; i < docs.length(); i++) {
                JSONObject o = docs.getJSONObject(i);
                MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Archive";
                e.id = o.optString("identifier");
                e.name = str(o.opt("title"));
                e.sub = str(o.opt("creator"));
                e.art = "https://archive.org/services/img/" + e.id;
                out.add(e);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/archiveAlbums", ignored); }
        return out;
    }

    List<PlayerService.Track> archiveTracks(MainActivity.Ent album) {
        try { return parseArchiveAlbum(MainActivity.get("https://archive.org/metadata/" + MainActivity.enc(album.id)), album); }
        catch (Exception ignored) { AppLog.w("OnlineSources/archiveTracks", ignored); return new ArrayList<>(); }
    }

    /** v16.6 (moved out of archiveTracks(album), for tests): archive.org item metadata JSON -> the item's MP3s. */
    static List<PlayerService.Track> parseArchiveAlbum(String json, MainActivity.Ent album) {
        List<PlayerService.Track> tracks = new ArrayList<>();
        try {
            JSONObject meta = new JSONObject(json);
            JSONArray files = meta.getJSONArray("files");
            String server = "https://archive.org/download/" + MainActivity.enc(album.id) + "/";
            String artist = meta.has("metadata") ? str(meta.getJSONObject("metadata").opt("creator")) : "";
            if (artist.isEmpty()) artist = album.sub == null ? "" : album.sub;
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.optString("name");
                String low = name.toLowerCase(java.util.Locale.ROOT);
                if (!low.endsWith(".mp3") || low.contains("_64kb")) continue;
                String title = f.optString("title", "");
                if (title.isEmpty()) title = name.substring(name.lastIndexOf('/') + 1).replaceAll("(?i)\\.mp3$", "");
                String path = server + MainActivity.enc(name).replace("+", "%20").replace("%2F", "/");
                String len = f.optString("length", "");
                PlayerService.Track t = new PlayerService.Track(title,
                        (artist.isEmpty() ? album.name : artist) + (len.isEmpty() ? "" : " • " + SettingsScreen.fmtLen(len)), path, false);
                t.art = album.art; t.artist = artist; t.album = album.name;
                t.source = "Archive"; t.downloadUrl = path;
                tracks.add(t);
            }
        } catch (Exception ignored) { AppLog.w("OnlineSources/parseArchiveAlbum", ignored); }
        return tracks;
    }

    static String audiusGenre(String g) {
        switch (g) {
            case "pop": return "Pop"; case "rock": return "Rock"; case "hip hop": return "Hip-Hop/Rap";
            case "jazz": return "Jazz"; case "classical": return "Classical"; case "electronic": return "Electronic";
            case "lofi": return "Lo-Fi"; case "ambient": return "Ambient"; case "blues": return "Blues";
            case "metal": return "Metal"; case "rnb": case "soul": return "R&B/Soul"; case "reggae": return "Reggae";
            case "country": return "Country"; case "dance": return "House"; case "folk": return "Folk";
            case "chillout": return "Downtempo";
        }
        return null;
    }

    static String str(Object o) {
        if (o == null) return "";
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; return a.length() > 0 ? a.optString(0) : ""; }
        return o.toString();
    }
}
