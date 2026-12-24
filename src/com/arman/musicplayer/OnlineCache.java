package com.arman.musicplayer;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v11.0: full Audius and Jamendo songs he listened to all the way are kept in the app's cache
 * (cache/online-cache/), so playing them again needs no internet. Oldest-used files go first when
 * the size cap in Settings is reached (default 500 MB; Off keeps nothing).
 */
final class OnlineCache {
    private OnlineCache() {}

    static final int[] SIZES_MB = {200, 500, 1000, 2000, 0};   // 0 = off
    static final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "armusic-ocache"); t.setPriority(Thread.MIN_PRIORITY); return t;
    });
    static final java.util.Set<String> busy = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    static int capMb(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("ocacheMb", 500); }

    static boolean eligible(PlayerService.Track t) {
        return t != null && !t.live && t.uri != null && t.uri.startsWith("http")
                && ("Audius".equals(t.source) || "Jamendo".equals(t.source));
    }

    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "online-cache");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static String key(String uri) {
        // Audius streams can be served by any mirror; the track id part is what identifies the song
        String u = uri.replaceAll("^https?://[^/]+", "").replaceAll("[?&]app_name=[^&]*", "");
        return CacheKey.name(u, ".audio");   // v24.0: 64-bit name
    }

    static String oldKey(String uri) {
        String u = uri.replaceAll("^https?://[^/]+", "").replaceAll("[?&]app_name=[^&]*", "");
        return Integer.toHexString(u.hashCode()) + "_" + Integer.toHexString(u.length()) + ".audio";
    }

    static File file(Context c, String uri) { return CacheKey.pick(dir(c), key(uri), oldKey(uri)); }

    /** The saved copy of [t], or null. Using it counts as a recent use. */
    static File cached(Context c, PlayerService.Track t) {
        if (!eligible(t) || capMb(c) <= 0) return null;
        File f = file(c, t.uri);
        if (!f.exists() || f.length() < 50000) return null;
        f.setLastModified(System.currentTimeMillis());
        return f;
    }

    /** Same as cached() without counting as a use (for lists). */
    static boolean cachedQuiet(Context c, PlayerService.Track t) {
        if (!eligible(t) || capMb(c) <= 0) return false;
        File f = file(c, t.uri);
        return f.exists() && f.length() >= 50000;
    }

    /** Called when he listened to [t] past 90% or to the end. Downloads in the background once. */
    static void save(Context ctx, final PlayerService.Track t) {
        final Context c = ctx.getApplicationContext();
        if (!eligible(t) || capMb(c) <= 0) return;
        final File f = file(c, t.uri);
        if (f.exists() && f.length() > 50000) return;
        if (!busy.add(f.getName())) return;
        final String url = Net.audiusStream(t.uri);
        io.execute(() -> {
            File part = new File(f.getPath() + ".part");
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setConnectTimeout(15000); con.setReadTimeout(30000);
                con.setInstanceFollowRedirects(true);
                con.setRequestProperty("User-Agent", "Armusic/11.0 (Android)");
                try {
                    int code = con.getResponseCode();
                    if (code >= 300) throw new java.io.IOException("HTTP " + code);
                    long max = Math.min(200L * 1024 * 1024, capMb(c) * 1024L * 1024 / 4);   // one song never takes more than a quarter
                    try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                        byte[] b = new byte[16384]; int n; long tot = 0;
                        while ((n = in.read(b)) > 0) { out.write(b, 0, n); tot += n; if (tot > max) throw new java.io.IOException("too big"); }
                    }
                } finally { con.disconnect(); }
                if (part.length() > 50000 && part.renameTo(f)) { trim(c); OfflineSongs.rememberCached(c, t); }
                else part.delete();
            } catch (Exception e) {
                part.delete();
                AppLog.w(c, "OnlineCache save", e);
            } finally { busy.remove(f.getName()); }
        });
    }

    static long size(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        return n;
    }

    static int count(Context c) {
        File[] fs = dir(c).listFiles();
        int n = 0;
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".audio")) n++;
        return n;
    }

    /** Oldest-used out until under the cap. */
    static void trim(Context c) {
        long cap = capMb(c) * 1024L * 1024;
        File[] fs = dir(c).listFiles();
        if (fs == null) return;
        List<File> l = new ArrayList<>();
        long tot = 0;
        for (File f : fs) { if (f.getName().endsWith(".part") && System.currentTimeMillis() - f.lastModified() > 3600000L) { f.delete(); continue; } l.add(f); tot += f.length(); }
        if (tot <= cap) return;
        Collections.sort(l, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : l) { if (tot <= cap) break; if (f.getName().endsWith(".part")) continue; tot -= f.length(); f.delete(); }
    }

    static void clear(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) if (!busy.contains(f.getName().replace(".part", ""))) f.delete();
    }
}
