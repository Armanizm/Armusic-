package com.arman.musicplayer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * v10.0 resilient network: every online request goes through here.
 * Retries with backoff, switches Audius to a working mirror, and keeps a disk cache
 * so a weak or dropped connection still shows the last results.
 */
public final class Net {
    private Net() {}

    static volatile File cacheDir;
    static final long FRESH_MS = 10 * 60 * 1000L;          // reuse an answer for 10 min
    static final long STALE_MS = 7L * 24 * 3600 * 1000L;    // fall back to it for a week when offline
    static volatile List<String> audiusHosts = new ArrayList<>();
    static volatile String audiusHost = null;               // the mirror that last worked
    static volatile long hostsAt = 0;
    static volatile int failures = 0, cacheHits = 0;

    static volatile android.net.ConnectivityManager conn;   // v22.8: to ask whether the phone is online

    static void init(Context c) {
        try { conn = (android.net.ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE); } catch (Throwable t) { conn = null; }
        try {
            File d = new File(c.getCacheDir(), "net");
            if (!d.exists()) d.mkdirs();
            cacheDir = d;
            AppExecutors.io().execute(() -> trim(d));   // v23.9: listing the cache folder no longer holds up the first screen
        } catch (Exception x11) { AppLog.w("Net", x11); }
    }

    /** Keep the cache under ~15 MB, oldest first out. */
    static void trim(File d) {
        try {
            File[] fs = d.listFiles();
            if (fs == null) return;
            long total = 0;
            for (File f : fs) total += f.length();
            if (total < 15L * 1024 * 1024) return;
            List<File> l = new ArrayList<>();
            Collections.addAll(l, fs);
            Collections.sort(l, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File f : l) { if (total < 10L * 1024 * 1024) break; total -= f.length(); f.delete(); }
        } catch (Exception x11) { AppLog.w("Net", x11); }
    }

    static File cacheFile(String u) {
        File d = cacheDir;
        if (d == null) return null;
        String k = Integer.toHexString(u.hashCode()) + "_" + Integer.toHexString(u.length() * 31 + (u.isEmpty() ? 0 : u.charAt(u.length() - 1)));
        return CacheKey.pick(d, CacheKey.name(u, ""), k);   // v24.0: 64-bit name, old file moved over
    }

    static String readCache(String u, long maxAge) {
        try {
            File f = cacheFile(u);
            if (f == null || !f.exists() || System.currentTimeMillis() - f.lastModified() > maxAge) return null;
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int off = 0, n;
                while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            }
            String s = new String(b, "UTF-8");
            return s.isEmpty() ? null : s;
        } catch (Exception e) { return null; }
    }

    static void writeCache(String u, String body) {
        try {
            File f = cacheFile(u);
            if (f == null || body == null || body.length() > 2_000_000) return;
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(body.getBytes("UTF-8")); }
        } catch (Exception x11) { AppLog.w("Net", x11); }
    }

    static boolean cacheable(String u) {
        // never cache stream links or one-off answers
        return !u.contains("/stream") && !u.contains("audd.io");
    }

    static String raw(String u, int connectMs, int readMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(connectMs); c.setReadTimeout(readMs);
        c.setRequestProperty("User-Agent", "Armusic/10.0 (Android)");
        try {
            int code = c.getResponseCode();
            if (code == 429 || code >= 500) throw new java.io.IOException("HTTP " + code);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(code >= 400 ? c.getErrorStream() : c.getInputStream(), "UTF-8"))) {
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = r.readLine()) != null) sb.append(line);
                if (code >= 400) throw new java.io.IOException("HTTP " + code + " " + sb);
                return sb.toString();
            }
        } finally { c.disconnect(); }
    }

    static boolean isAudius(String u) { return u.startsWith("https://api.audius.co/"); }

    // v20.8: radio-browser is run on a few volunteer servers; every call used to go to de1 only, so when de1 was down
    // the Persian/Iran radio rows, tag stations and the station search were all empty. Same idea as the Audius mirrors.
    static final String RB_MAIN = "https://de1.api.radio-browser.info";
    static final String[] RB_MIRRORS = {"https://de2.api.radio-browser.info", "https://fi1.api.radio-browser.info"};
    static volatile String radioHost = null;               // the radio-browser server that last worked

    static boolean isRadioBrowser(String u) { return u.startsWith(RB_MAIN + "/"); }

    /** Pure: the order to try a radio-browser url in: the server that last worked, then de1, then the mirrors. */
    static List<String> radioTries(String u, String lastGood) {
        List<String> out = new ArrayList<>();
        String path = u.substring(RB_MAIN.length());
        if (lastGood != null) out.add(lastGood + path);
        if (!out.contains(u)) out.add(u);
        for (String h : RB_MIRRORS) { String m = h + path; if (!out.contains(m)) out.add(m); }
        return out;
    }

    /** Mirrors Audius publishes at its root ({"data":[hosts]}). Refreshed every 6 hours. */
    static List<String> hosts() {
        if (!audiusHosts.isEmpty() && System.currentTimeMillis() - hostsAt < 6 * 3600 * 1000L) return audiusHosts;
        List<String> l = new ArrayList<>();
        try {
            String body;
            try { body = raw("https://api.audius.co", 8000, 8000); writeCache("audius-hosts", body); }
            catch (Exception e) { body = readCache("audius-hosts", STALE_MS); }
            if (body != null) {
                JSONArray a = new JSONObject(body).optJSONArray("data");
                if (a != null) for (int i = 0; i < a.length() && l.size() < 6; i++) {
                    String h = a.optString(i);
                    if (h.startsWith("https://")) l.add(h.replaceAll("/+$", ""));
                }
            }
        } catch (Exception x11) { AppLog.w("Net", x11); }
        Collections.shuffle(l);
        audiusHosts = l; hostsAt = System.currentTimeMillis();
        return l;
    }

    /** v22.9: set on a search thread: one round over the mirrors with short timeouts, so a slow source
     *  can't hold the results back; the cache still answers when everything fails. */
    static final ThreadLocal<Boolean> FAST = new ThreadLocal<>();
    static final int FAST_CONNECT_MS = 6000, FAST_READ_MS = 10000;

    static Runnable fast(Runnable r) {
        return () -> { FAST.set(Boolean.TRUE); try { r.run(); } finally { FAST.remove(); } };
    }

    static boolean fastNow() { return Boolean.TRUE.equals(FAST.get()); }

    /** Fetch text with retry, mirrors and cache. Throws only when nothing at all is available. */
    public static String get(String u) throws Exception {
        final boolean fast = fastNow();
        boolean cache = cacheable(u);
        if (cache) {
            String fresh = readCache(u, FRESH_MS);
            if (fresh != null) { cacheHits++; return fresh; }
        }
        // v22.8: no network at all: show what we had last time at once, instead of waiting through every retry
        if (cache && conn != null && !NetRecover.online(conn)) {
            String stale = readCache(u, STALE_MS);
            if (stale != null) { cacheHits++; return stale; }
        }
        List<String> tries = new ArrayList<>();
        if (isAudius(u)) {
            String path = u.substring("https://api.audius.co".length());
            if (audiusHost != null) tries.add(audiusHost + path);
            tries.add(u);
        } else if (isRadioBrowser(u)) tries.addAll(radioTries(u, radioHost));
        else tries.add(u);
        Exception last = null;
        long wait = 600;
        final int rounds = fast ? 1 : 3;
        for (int attempt = 0; attempt < rounds; attempt++) {
            for (String t : tries) {
                try {
                    String body = fast ? raw(t, FAST_CONNECT_MS, FAST_READ_MS) : raw(t, attempt == 0 ? 10000 : 15000, attempt == 0 ? 15000 : 25000);
                    if (cache) writeCache(u, body);
                    if (isAudius(u) && !t.startsWith("https://api.audius.co/")) audiusHost = t.substring(0, t.indexOf("/v1/"));
                    if (isRadioBrowser(u)) radioHost = t.substring(0, t.indexOf("/json/") > 0 ? t.indexOf("/json/") : t.indexOf(".info") + 5);
                    return body;
                } catch (Exception e) {
                    last = e;
                    String m = String.valueOf(e.getMessage());
                    if (m.startsWith("HTTP 4") && !m.startsWith("HTTP 429")) { attempt = 9; break; }   // a real "no", don't hammer
                }
            }
            if (attempt == 0 && isAudius(u)) {   // main gateway failed: add mirrors
                String path = u.substring("https://api.audius.co".length());
                for (String h : hosts()) { String m = h + path; if (!tries.contains(m)) tries.add(m); }
            }
            if (attempt < rounds - 1) try { Thread.sleep(wait); } catch (InterruptedException ie) { break; }
            wait *= 2.5;
        }
        failures++;
        if (cache) {
            String stale = readCache(u, STALE_MS);
            if (stale != null) { cacheHits++; return stale; }
        }
        throw last != null ? last : new java.io.IOException("offline");
    }

    /** Stream URLs for Audius go to the mirror that is working right now. */
    static String audiusStream(String u) {
        String h = audiusHost;
        return (h != null && isAudius(u)) ? h + u.substring("https://api.audius.co".length()) : u;
    }
}
