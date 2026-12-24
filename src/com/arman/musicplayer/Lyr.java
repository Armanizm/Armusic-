package com.arman.musicplayer;

import android.content.Context;
import android.net.Uri;

import java.io.InputStream;
import java.nio.charset.Charset;

/** Lyrics stored with the song itself: ID3 USLT (MP3), Vorbis LYRICS (FLAC), or a .lrc file next to it. */
final class Lyr {
    /** Returns {synced, plain, ""} or null. */
    static String[] local(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null) return null;
        String txt = null;
        try { txt = embedded(c, Uri.parse(t.uri)); } catch (Throwable ignored) { AppLog.w("Lyr/local", ignored); }
        if (empty(txt)) try { txt = sidecar(c, Uri.parse(t.uri)); } catch (Throwable ignored) { AppLog.w("Lyr/local#2", ignored); }
        if (empty(txt)) return null;
        txt = txt.replace("\r\n", "\n").replace('\r', '\n').trim();
        boolean synced = java.util.regex.Pattern.compile("(?m)^\\s*\\[\\d+:\\d+").matcher(txt).find();
        return synced ? new String[]{txt, "", ""} : new String[]{"", txt, ""};
    }

    static boolean empty(String s) { return s == null || s.trim().isEmpty(); }

    static String embedded(Context c, Uri u) throws Exception {
        if (!"content".equals(u.getScheme()) && !"file".equals(u.getScheme())) return null;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) return null;
            byte[] head = new byte[10];
            if (read(in, head) < 10) return null;
            if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
                int ver = head[3];
                int size = ((head[6] & 0x7F) << 21) | ((head[7] & 0x7F) << 14) | ((head[8] & 0x7F) << 7) | (head[9] & 0x7F);
                if (size <= 0 || size > 30_000_000) return null;
                byte[] tag = new byte[size];
                int n = read(in, tag);
                return id3(tag, n, ver);
            }
            if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') return flac(in, head);
        }
        return null;
    }

    static String id3(byte[] b, int n, int ver) {
        int p = 0;
        while (p + 10 <= n) {
            String id = new String(b, p, 4, Charset.forName("ISO-8859-1"));
            if (id.charAt(0) == 0) break;
            int sz = ver >= 4
                    ? ((b[p + 4] & 0x7F) << 21) | ((b[p + 5] & 0x7F) << 14) | ((b[p + 6] & 0x7F) << 7) | (b[p + 7] & 0x7F)
                    : ((b[p + 4] & 0xFF) << 24) | ((b[p + 5] & 0xFF) << 16) | ((b[p + 6] & 0xFF) << 8) | (b[p + 7] & 0xFF);
            if (sz <= 0 || p + 10 + sz > n) break;
            if (id.equals("USLT") && sz > 5) {
                int s = p + 10, end = s + sz;
                int enc = b[s];
                int q = s + 4; // skip encoding + 3-byte language
                q = skipString(b, q, end, enc); // content descriptor
                if (q < end) {
                    String r = decode(b, q, end - q, enc);
                    if (!empty(r)) return r;
                }
            }
            p += 10 + sz;
        }
        return null;
    }

    static int skipString(byte[] b, int q, int end, int enc) {
        if (enc == 1 || enc == 2) {
            while (q + 1 < end && !(b[q] == 0 && b[q + 1] == 0)) q += 2;
            return q + 2;
        }
        while (q < end && b[q] != 0) q++;
        return q + 1;
    }

    static String decode(byte[] b, int off, int len, int enc) {
        try {
            String s;
            switch (enc) {
                case 1: s = new String(b, off, len, "UTF-16"); break;
                case 2: s = new String(b, off, len, "UTF-16BE"); break;
                case 3: s = new String(b, off, len, "UTF-8"); break;
                default:
                    // many Persian files mislabel UTF-8 as Latin-1, so try UTF-8 first
                    s = new String(b, off, len, "UTF-8");
                    if (s.indexOf('\uFFFD') >= 0) s = new String(b, off, len, "windows-1256");
            }
            return s.replace("\u0000", "").trim();
        } catch (Exception e) { return null; }
    }

    static String flac(InputStream in, byte[] head) throws Exception { return flacTag(in, head, "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS"); }

    /** v25.7: the first Vorbis comment in a FLAC file whose name is one of [keys] (upper case). */
    static String flacTag(InputStream in, byte[] head, String... keys) throws Exception {
        // head holds "fLaC" + first 6 bytes of the first block header
        byte[] h = new byte[4];
        h[0] = head[4]; h[1] = head[5]; h[2] = head[6]; h[3] = head[7];
        byte[] carry = {head[8], head[9]};
        boolean first = true;
        for (int guard = 0; guard < 64; guard++) {
            if (!first && read(in, h) < 4) return null;
            boolean last = (h[0] & 0x80) != 0;
            int type = h[0] & 0x7F;
            int len = ((h[1] & 0xFF) << 16) | ((h[2] & 0xFF) << 8) | (h[3] & 0xFF);
            byte[] body = new byte[len];
            int off = 0;
            if (first) { System.arraycopy(carry, 0, body, 0, Math.min(2, len)); off = Math.min(2, len); first = false; }
            if (len > off && read(in, body, off, len - off) < len - off) return null;
            if (type == 4) {
                int p = 0;
                int vlen = le(body, p); p += 4 + vlen;
                int count = le(body, p); p += 4;
                for (int i = 0; i < count && p + 4 <= len; i++) {
                    int cl = le(body, p); p += 4;
                    if (cl < 0 || p + cl > len) break;
                    String kv = new String(body, p, cl, "UTF-8"); p += cl;
                    int eq = kv.indexOf('=');
                    if (eq > 0) {
                        String k = kv.substring(0, eq).toUpperCase(java.util.Locale.ROOT);
                        for (String want : keys) if (k.equals(want)) return kv.substring(eq + 1);
                    }
                }
                return null;
            }
            if (last) return null;
        }
        return null;
    }

    static int le(byte[] b, int p) { return (b[p] & 0xFF) | ((b[p + 1] & 0xFF) << 8) | ((b[p + 2] & 0xFF) << 16) | ((b[p + 3] & 0xFF) << 24); }

    static int read(InputStream in, byte[] b) throws Exception { return read(in, b, 0, b.length); }

    static int read(InputStream in, byte[] b, int off, int len) throws Exception {
        int o = 0, n;
        while (o < len && (n = in.read(b, off + o, len - o)) > 0) o += n;
        return o;
    }

    /** A .lrc (or .txt) with the same name in the same folder. Works where the phone lets us read the path. */
    static String sidecar(Context c, Uri u) {
        String path = null;
        if ("file".equals(u.getScheme())) path = u.getPath();
        else try (android.database.Cursor cu = c.getContentResolver().query(u, new String[]{"_data"}, null, null, null)) {
            if (cu != null && cu.moveToFirst()) path = cu.getString(0);
        } catch (Exception ignored) { AppLog.w("Lyr/sidecar", ignored); }
        if (path == null) return null;
        int dot = path.lastIndexOf('.');
        if (dot < 0) return null;
        String base = path.substring(0, dot);
        for (String ext : new String[]{".lrc", ".LRC", ".txt"}) {
            java.io.File f = new java.io.File(base + ext);
            if (!f.canRead() || f.length() > 300_000) continue;
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                read(in, b);
                String s = new String(b, "UTF-8");
                if (s.indexOf('\uFFFD') >= 0) s = new String(b, "windows-1256");
                if (s.startsWith("\uFEFF")) s = s.substring(1);
                return s;
            } catch (Exception ignored) { AppLog.w("Lyr/sidecar#2", ignored); }
        }
        return null;
    }
}
