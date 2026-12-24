package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.List;

/** v24.2: songs and episodes to and from JSON (queue, recents, backups). Moved out of PlayerService unchanged. */
final class TrackJson {
    private TrackJson() {}

    static org.json.JSONArray toJson(List<PlayerService.Track> list) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (PlayerService.Track t : list) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("title", t.title); o.put("sub", t.subtitle); o.put("uri", t.uri); o.put("live", t.live);
                if (t.art != null) o.put("art", t.art);
                o.put("artist", t.artist); o.put("album", t.album); o.put("dur", t.duration);
                o.put("src", t.source); if (t.downloadUrl != null) o.put("dl", t.downloadUrl);
                if (t.track > 0) o.put("tn", t.disc * 1000 + t.track);   // v20.0, optional: older builds ignore them
                if (t.year > 0) o.put("yr", t.year);
                if (t.albumArtist != null && !t.albumArtist.isEmpty()) o.put("aa", t.albumArtist);
                if (t.genre != null && !t.genre.isEmpty()) o.put("gn", t.genre);
                if (t.path != null && !t.live) o.put("path", t.path);   // v20.5: lets a restore find the song again (Relink)
                if (t.chapUrl != null) o.put("chu", t.chapUrl);   // v24.2 podcast chapters
                if (t.chapIn != null) o.put("chi", t.chapIn);
                a.put(o);
            }
        } catch (Exception x11) { AppLog.w("tracksToJson", x11); }
        return a;
    }

    /** Last 25 live stations played, newest first. */
    static void rememberStation(android.content.Context c, PlayerService.Track t) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("radio", android.content.Context.MODE_PRIVATE);
            List<PlayerService.Track> r = fromJson(sp.getString("recent", "[]"));
            for (int i = r.size() - 1; i >= 0; i--) if (t.uri.equals(r.get(i).uri)) r.remove(i);
            r.add(0, t);
            while (r.size() > 25) r.remove(r.size() - 1);
            sp.edit().putString("recent", toJson(r).toString()).apply();
        } catch (Exception x11) { AppLog.w("rememberStation", x11); }
    }

    static List<PlayerService.Track> fromJson(String json) {
        List<PlayerService.Track> out = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), o.optString("sub"), o.optString("uri"), o.optBoolean("live"));
                t.art = o.has("art") ? o.optString("art") : null;
                t.artist = o.optString("artist"); t.album = o.optString("album");
                t.duration = o.optLong("dur");
                t.source = o.optString("src"); t.downloadUrl = o.has("dl") ? o.optString("dl") : null;
                int tn = o.optInt("tn", 0); t.disc = AlbumModel.discOf(tn); t.track = AlbumModel.trackOf(tn);
                t.year = o.optInt("yr", 0); t.albumArtist = o.optString("aa", ""); t.genre = o.optString("gn", "");
                if (o.has("path")) t.path = o.optString("path", null);
                if (o.has("chu")) t.chapUrl = o.optString("chu", null);
                if (o.has("chi")) t.chapIn = o.optString("chi", null);
                out.add(t);
            }
        } catch (Exception x11) { AppLog.w("tracksFromJson", x11); }
        return out;
    }
}
