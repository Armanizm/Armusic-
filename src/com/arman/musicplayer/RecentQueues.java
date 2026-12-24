package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import com.arman.musicplayer.PlayerService.Track;
import java.util.ArrayList;
import java.util.List;

/** v27.2: the last 10 queues he played (Recent queues), out of PlayerService. Code unchanged. */
final class RecentQueues {
    private RecentQueues() {}

    static boolean sameList(List<Track> a, List<Track> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!String.valueOf(a.get(i).uri).equals(String.valueOf(b.get(i).uri))) return false;
        return true;
    }

    static String name(List<Track> q) {
        String al = q.get(0).album, ar = q.get(0).artist;
        boolean sameAl = al != null && !al.isEmpty(), sameAr = ar != null && !ar.isEmpty();
        for (Track t : q) {
            if (sameAl && !al.equals(t.album)) sameAl = false;
            if (sameAr && !ar.equals(t.artist)) sameAr = false;
        }
        if (sameAl) return al;
        if (sameAr) return ar;
        Track cur = PlayerService.current();
        return "Mix with " + (cur != null ? cur.title : q.get(0).title);
    }

    static void remember(Context c) {
        try {
            if (PlayerService.PS.queue().size() < 2 || PlayerService.PS.index() < 0 || PlayerService.PS.index() >= PlayerService.PS.queue().size()) return;
            List<Track> part = new ArrayList<>();
            for (Track t : PlayerService.PS.queue()) if (!t.live) part.add(t);
            if (part.size() < 2) return;
            Track cur = PlayerService.current();
            int idx = Math.max(0, part.indexOf(cur));
            if (part.size() > 300) { int from = Math.max(0, idx - 150); part = new ArrayList<>(part.subList(from, Math.min(part.size(), from + 300))); idx = Math.max(0, part.indexOf(cur)); }
            int pos = PlayerService.inst != null && PlayerService.inst.isPrepared() ? PlayerService.inst.position() : 0;
            SharedPreferences up = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
            org.json.JSONArray old = new org.json.JSONArray(up.getString("savedQueues", "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            org.json.JSONObject o = new org.json.JSONObject();
            String tj = PlayerService.tracksToJson(part).toString();
            o.put("name", name(part)); o.put("tracks", tj); o.put("index", idx); o.put("pos", pos); o.put("at", System.currentTimeMillis());
            out.put(o);
            for (int i = 0; i < old.length() && out.length() < 10; i++) {
                org.json.JSONObject e = old.optJSONObject(i);
                if (e == null) continue;
                List<Track> et = PlayerService.tracksFromJson(e.optString("tracks", "[]"));
                if (sameList(et, part)) continue;
                out.put(e);
            }
            up.edit().putString("savedQueues", out.toString()).apply();
        } catch (Exception x11) { AppLog.w("rememberQueue", x11); }
    }
}
