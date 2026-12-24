package com.arman.musicplayer;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * v11.0: "what's playing" on internet radio. Most stations send the song title inside the stream
 * (ICY metadata) when asked with "Icy-MetaData: 1": after every icy-metaint bytes of audio comes one length
 * byte (x16) and a text block like StreamTitle='Artist - Title';
 * We read it on our own connection in the background while the station plays, throw the audio away,
 * and stop as soon as the station changes or playback stops.
 */
final class Icy {
    private Icy() {}

    interface Listener { void onTitle(String uri, String title); }

    static volatile String title = null;     // current song on the station, or null
    static volatile String forUri = null;    // which station that title belongs to
    private static volatile int gen = 0;
    private static volatile String running = null;

    /** The song now playing on [t], when t is the station that is reading titles. */
    static String now(PlayerService.Track t) {
        if (t == null || !t.live || t.uri == null) return null;
        String s = title;
        return s != null && t.uri.equals(forUri) && !s.isEmpty() ? s : null;
    }

    static synchronized void start(final String uri, final Listener l) {
        if (uri == null || !uri.startsWith("http")) return;
        if (uri.equals(running)) return;
        final int my = ++gen;
        running = uri;
        if (!uri.equals(forUri)) { title = null; forUri = uri; }
        Thread th = AppExecutors.newThread(() -> {
            int fails = 0;
            while (my == gen && fails < 3) {
                try { read(uri, my, l); fails = 0; }
                catch (Exception e) { fails++; if (fails == 3) AppLog.w("Icy " + host(uri), e); }
                if (my != gen) break;
                try { Thread.sleep(4000L * (fails + 1)); } catch (InterruptedException ie) { break; }
            }
            synchronized (Icy.class) { if (my == gen) running = null; }
        }, "armusic-icy");
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    /** v23.9: stop the background reader if it is reading [uri]. */
    static synchronized void stopIf(String uri) {
        if (uri != null && uri.equals(running)) { gen++; running = null; }
    }

    static synchronized void stop() {
        gen++;
        running = null;
    }

    static String host(String u) { try { return new URL(u).getHost(); } catch (Exception e) { return "?"; } }

    private static void read(String uri, int my, Listener l) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(uri).openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(20000);
        c.setRequestProperty("Icy-MetaData", "1");
        c.setRequestProperty("User-Agent", "Armusic/11.0 (Android)");
        try {
            int metaint = 0;
            String mi = c.getHeaderField("icy-metaint");
            if (mi != null) try { metaint = Integer.parseInt(mi.trim()); } catch (NumberFormatException ignored) { L.d("Icy/read", ignored); }
            if (metaint <= 0 || metaint > 1_000_000) {   // station sends no titles: give up quietly, nothing to show
                synchronized (Icy.class) { if (my == gen) { gen++; running = null; } }
                return;
            }
            InputStream in = c.getInputStream();
            byte[] skip = new byte[8192];
            while (my == gen) {
                int left = metaint;
                while (left > 0) {
                    int n = in.read(skip, 0, Math.min(skip.length, left));
                    if (n < 0) throw new java.io.EOFException();
                    left -= n;
                    if (my != gen) return;
                }
                int len = in.read();
                if (len < 0) throw new java.io.EOFException();
                len *= 16;
                if (len == 0) continue;
                byte[] meta = new byte[len];
                int off = 0;
                while (off < len) { int n = in.read(meta, off, len - off); if (n < 0) throw new java.io.EOFException(); off += n; }
                String t = parse(meta);
                if (t != null && my == gen && !t.equals(title)) {
                    title = t; forUri = uri;
                    if (l != null) l.onTitle(uri, t);
                }
            }
        } finally { c.disconnect(); }
    }

    static String parse(byte[] meta) {
        String s;
        try { s = new String(meta, "UTF-8"); } catch (Exception e) { return null; }
        if (s.indexOf('\uFFFD') >= 0) try { s = new String(meta, "ISO-8859-1"); } catch (Exception ignored) { AppLog.w("Icy/parse", ignored); }
        int i = s.indexOf("StreamTitle='");
        if (i < 0) return null;
        i += 13;
        int j = s.indexOf("';", i);
        if (j < 0) j = s.lastIndexOf('\'');
        if (j < i) return null;
        String t = s.substring(i, j).trim();
        // stations put ads/ids here sometimes; those aren't songs
        if (t.isEmpty() || t.equals("-") || t.length() < 2) return "";
        return t;
    }

    /** "Artist - Title" split, best effort: {artist, title}. */
    static String[] split(String s) {
        if (s == null) return new String[]{"", ""};
        int k = s.indexOf(" - ");
        if (k < 0) return new String[]{"", s.trim()};
        return new String[]{s.substring(0, k).trim(), s.substring(k + 3).trim()};
    }
}
