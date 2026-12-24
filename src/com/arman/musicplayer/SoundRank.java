package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v11.0 sound-based discovery: online suggestions are listened to before they're ranked.
 * For the top ~15 candidates of a list it downloads the preview (or the first ~400 KB, about 20 s) to a temp file,
 * runs the same on-device analysis as local songs (Sound.decode + Sound.features), and caches the result by URL
 * (prefs "soundUrl"). Lists are then nudged toward songs that sound like his music (Sound.profile + Sound.sim).
 * Gentle: one song at a time, lowest priority, 6 songs at most on mobile data, nothing re-downloaded.
 */
final class SoundRank {
    private SoundRank() {}

    static final int MAX = 15, MAX_METERED = 6;
    static final long MAX_BYTES = 420_000;
    static final Object lock = new Object();

    static SharedPreferences p(Context c) { return c.getSharedPreferences("soundUrl", Context.MODE_PRIVATE); }

    static double[] cached(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null) return null;
        String s = p(c).getString(t.uri, null);
        if (s == null) return null;
        try {
            JSONArray a = new JSONArray(s);
            if (a.length() < 6 || a.optInt(0) != Sound.VER || a.optDouble(1) < 0) return null;
            double[] v = new double[5];
            for (int i = 0; i < 5; i++) v[i] = a.optDouble(i + 1);
            return v;
        } catch (Exception e) { return null; }
    }

    static boolean tried(Context c, PlayerService.Track t) { return t != null && t.uri != null && p(c).contains(t.uri); }

    static boolean metered(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm == null || cm.isActiveNetworkMetered();
        } catch (Exception e) { return true; }
    }

    /** Where the audio of an online track can be fetched. */
    static String audioUrl(PlayerService.Track t) throws Exception {
        if (t.uri.startsWith("deezer:")) {
            String pv = new JSONObject(Net.get("https://api.deezer.com/track/" + t.uri.substring(7))).optString("preview", "");
            return pv.isEmpty() ? null : pv;
        }
        if (t.uri.startsWith("http")) return Net.audiusStream(t.uri);
        return null;
    }

    /** Downloads the start of [t] and measures it. Network + CPU; call off the UI thread. */
    static double[] analyse(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null || t.live) return null;
        double[] v = null;
        File tmp = new File(c.getCacheDir(), "soundrank.tmp");
        synchronized (lock) {
            try {
                String u = audioUrl(t);
                if (u == null) throw new java.io.IOException("no audio url");
                HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
                con.setConnectTimeout(12000); con.setReadTimeout(20000);
                con.setRequestProperty("User-Agent", "Armusic/11.0 (Android)");
                con.setRequestProperty("Range", "bytes=0-" + (MAX_BYTES - 1));
                try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] b = new byte[16384]; int n; long tot = 0;
                    while (tot < MAX_BYTES && (n = in.read(b, 0, (int) Math.min(b.length, MAX_BYTES - tot))) > 0) { out.write(b, 0, n); tot += n; }
                } finally { con.disconnect(); }
                float[][] r = Sound.decode(c, Uri.fromFile(tmp), 0, 18);
                if (r != null) {
                    int got = (int) r[1][0], sr = (int) r[1][1];
                    if (got >= sr * 5) v = Sound.features(r[0], got, sr);
                }
            } catch (Throwable e) {
                AppLog.w(c, "SoundRank " + (t.source == null ? "" : t.source), e);
            } finally { tmp.delete(); }
        }
        JSONArray a = new JSONArray();
        a.put(Sound.VER);
        try { if (v == null) for (int i = 0; i < 5; i++) a.put(-1); else for (double d : v) a.put(Math.round(d * 1000) / 1000.0); } catch (Exception ignored) { AppLog.w("SoundRank/analyse", ignored); }
        SharedPreferences sp = p(c);
        if (sp.getAll().size() > 3000) sp.edit().clear().apply();   // keep it small
        sp.edit().putString(t.uri, a.toString()).apply();
        return v;
    }

    /**
     * Re-ranks [in]: songs that sound like [his] move up, the rest keep their order.
     * analyse = measure up to MAX not-yet-measured top candidates first (slow); false = use only what is cached.
     * Returns a new list (never changes [in]).
     */
    static List<PlayerService.Track> rerank(Context c, List<PlayerService.Track> in, double[] his, boolean analyse) {
        List<PlayerService.Track> out = new ArrayList<>(in);
        if (his == null || in.size() < 3) return out;
        if (analyse) {
            int budget = metered(c) ? MAX_METERED : MAX, done = 0;
            for (int i = 0; i < in.size() && i < MAX * 2 && done < budget; i++) {
                PlayerService.Track t = in.get(i);
                if (t.live || PlayerService.isLocalUri(t.uri) || tried(c, t)) continue;
                analyse(c, t);
                done++;
                try { Thread.sleep(120); } catch (InterruptedException e) { break; }
            }
        }
        final Map<PlayerService.Track, Double> sc = new HashMap<>();
        double sum = 0; int n = 0;
        Map<PlayerService.Track, Double> sims = new HashMap<>();
        for (PlayerService.Track t : in) {
            double[] v = PlayerService.isLocalUri(t.uri) ? Sound.get(c, t.uri) : cached(c, t);
            if (v == null) continue;
            double s = Sound.sim(his, v);
            sims.put(t, s); sum += s; n++;
        }
        if (n < 2) return out;
        double mean = sum / n;
        for (int i = 0; i < in.size(); i++) {
            PlayerService.Track t = in.get(i);
            Double s = sims.get(t);
            // original rank is worth up to ~3 places' lead; sound can move a song up or down about as much
            double base = -i / (double) Math.max(1, in.size()) * 3.0;
            sc.put(t, base + ((s == null ? mean : s) - mean) * 6.0);
        }
        Collections.sort(out, (a, b) -> Double.compare(sc.get(b), sc.get(a)));
        return out;
    }

    /** His sound, or null until enough local songs are analysed. */
    static double[] his(Context c, Taste.Model m) { return m == null ? null : Sound.profile(c, m.song); }
}
