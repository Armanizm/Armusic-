package com.arman.musicplayer;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * v24.2: record the radio station that's playing to Music/Armusic Recordings, as the station sends it
 * (mp3/aac/ogg, no re-encoding). It reads the stream on its own connection, so it uses data while it runs,
 * and stops by itself when the station changes or stops for 15 s, or after 3 hours.
 */
final class RadioRecorder {
    private RadioRecorder() {}

    static volatile String uri;          // station being recorded, or null
    static volatile long startedAt, bytes;
    static volatile String fileName;
    private static volatile int gen;
    static final long MAX_MS = 3 * 3600_000L;

    static boolean recording() { return uri != null; }
    static boolean recording(PlayerService.Track t) { return t != null && t.uri != null && t.uri.equals(uri); }

    /** Pure: file extension for a stream's content type and address. */
    static String ext(String type, String u) {
        String t = type == null ? "" : type.toLowerCase(java.util.Locale.ROOT);
        String l = u == null ? "" : u.toLowerCase(java.util.Locale.ROOT);
        if (t.contains("aac") || t.contains("aacp") || l.endsWith(".aac")) return "aac";
        if (t.contains("ogg") || t.contains("opus") || l.endsWith(".ogg") || l.endsWith(".opus")) return "ogg";
        if (t.contains("mpegurl") || l.contains(".m3u8")) return null;   // HLS: pieces, not one stream
        return "mp3";
    }

    static String safe(String s) {
        String r = (s == null ? "Radio" : s).replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", " ").replaceAll("\\s+", " ").trim();
        if (r.length() > 60) r = r.substring(0, 60).trim();
        return r.isEmpty() ? "Radio" : r;
    }

    interface Done { void done(String message); }

    static synchronized void start(Context ctx, final PlayerService.Track t, final Done done) {
        if (t == null || !t.live || t.uri == null || !t.uri.startsWith("http")) { done.done("Only internet radio can be recorded"); return; }
        final Context c = ctx.getApplicationContext();
        final int my = ++gen;
        uri = t.uri; startedAt = System.currentTimeMillis(); bytes = 0;
        AppExecutors.newThread(() -> {
            String msg;
            try { msg = record(c, t, my); }
            catch (Exception e) { AppLog.w(c, "RadioRecorder", e); msg = "Recording stopped: the station didn't answer"; }
            synchronized (RadioRecorder.class) { if (gen == my) uri = null; }
            done.done(msg);
        }, "armusic-rec").start();
    }

    static synchronized void stop() { gen++; uri = null; }

    @android.annotation.SuppressLint("Recycle")   // the stream is closed by try-with-resources
    private static String record(Context c, PlayerService.Track t, int my) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(t.uri).openConnection();
        con.setConnectTimeout(15000); con.setReadTimeout(20000);
        con.setInstanceFollowRedirects(true);
        con.setRequestProperty("User-Agent", "Armusic/11.0 (Android)");   // no Icy-MetaData: plain audio only
        try {
            int code = con.getResponseCode();
            if (code >= 300) throw new java.io.IOException("HTTP " + code);
            String ext = ext(con.getContentType(), t.uri);
            if (ext == null) return "This station can't be recorded";
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(new java.util.Date());
            String name = safe(t.title) + " " + stamp + "." + ext;
            fileName = name;
            Uri item = null; File file = null; OutputStream out;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Audio.Media.MIME_TYPE, "aac".equals(ext) ? "audio/aac" : "ogg".equals(ext) ? "audio/ogg" : "audio/mpeg");
                v.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Armusic Recordings");
                v.put(MediaStore.Audio.Media.TITLE, t.title + " " + stamp);
                v.put(MediaStore.Audio.Media.ARTIST, t.title);
                v.put(MediaStore.Audio.Media.IS_PENDING, 1);
                item = c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                if (item == null) throw new java.io.IOException("no MediaStore item");
                out = c.getContentResolver().openOutputStream(item);   // closed by the try below
                if (out == null) throw new java.io.IOException("no output stream");
            } else {
                File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Armusic Recordings");
                if (!d.exists() && !d.mkdirs()) d = c.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
                file = new File(d, name);
                out = new java.io.FileOutputStream(file);
            }
            long notHere = 0;
            try (InputStream in = con.getInputStream(); OutputStream o = out) {
                byte[] b = new byte[16384]; int n;
                while (my == gen && (n = in.read(b)) > 0) {
                    o.write(b, 0, n); bytes += n;
                    long now = System.currentTimeMillis();
                    PlayerService.Track cur = PlayerService.current();
                    boolean same = cur != null && t.uri.equals(cur.uri) && PlayerService.inst != null && PlayerService.inst.isPlaying();
                    if (same) notHere = 0; else if (notHere == 0) notHere = now; else if (now - notHere > 15000) break;
                    if (now - startedAt > MAX_MS) break;
                }
            }
            if (item != null) {
                if (bytes < 32000) { c.getContentResolver().delete(item, null, null); return "Recording was too short to keep"; }
                ContentValues v = new ContentValues(); v.put(MediaStore.Audio.Media.IS_PENDING, 0);
                c.getContentResolver().update(item, v, null, null);
            } else if (file != null) {
                if (bytes < 32000) { file.delete(); return "Recording was too short to keep"; }
                android.media.MediaScannerConnection.scanFile(c, new String[]{file.getPath()}, null, null);
            }
            return "Saved to Music/Armusic Recordings: " + name;
        } finally { con.disconnect(); }
    }

    static String elapsed() {
        long s = Math.max(0, (System.currentTimeMillis() - startedAt) / 1000);
        String r = String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
        return Tr.on ? Tr.faDigits(r) : r;
    }
}
