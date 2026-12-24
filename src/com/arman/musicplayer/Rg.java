package com.arman.musicplayer;

import android.content.Context;
import android.net.Uri;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * v18.4 Volume levelling (ReplayGain).
 *  - A small tag reader for REPLAYGAIN_TRACK/ALBUM_GAIN/PEAK in ID3v2 TXXX frames, Vorbis comments
 *    (FLAC, Ogg Vorbis, Opus, incl. R128_TRACK/ALBUM_GAIN) and MP4 "----:com.apple.iTunes" freeform atoms.
 *    It only reads headers (seeks past pictures), so it is cheap enough to run when a song starts.
 *  - Gain math: mode (off / track / album-when-an-album-plays-in-order), pre-amp, peak clipping protection,
 *    boost capped at +6 dB. Untagged songs fall back to the loudness AudioFx already measured (never a new scan).
 *  - Volume composition: song gain x fade/crossfade ramp x ducking x sleep fade, multiplied and clamped to 1.0.
 * Results are cached per song uri in SongCache ("tg;tp;ag;ap", "x" = missing); v18.9 moved them out of prefs "rg".
 *
 * v18.9 volume safety:
 *  - an untagged song (gain only estimated from its opening) may be turned down freely but up by at most +2 dB;
 *  - the automatic boost and the user's Volume boost share one ceiling (MAX_TOTAL_MB), and when the tags give
 *    a peak, the automatic part never pushes the total past what that peak allows;
 *  - tags are read on a background thread (never on the main thread); until they are known the song plays
 *    with a cut-only gain and the real one is applied when the read finishes. The next queued song is pre-read.
 */
final class Rg {
    private Rg() {}

    static final int OFF = 0, TRACK = 1, ALBUM = 2;
    static final double MAX_BOOST_DB = 6, MIN_DB = -24, PREAMP_MAX = 6;
    /** v18.9: at most this much boost for a song without ReplayGain tags. */
    static final double UNTAGGED_MAX_DB = 2;
    /** v18.9: Volume boost + automatic boost together, in millibels (10 dB, the Volume boost slider's own top). */
    static final int MAX_TOTAL_MB = 1000;

    /** Gains (dB) and peaks (linear, 1.0 = full scale) found in a file; NaN = not there. */
    static final class Tags {
        double tg = Double.NaN, tp = Double.NaN, ag = Double.NaN, ap = Double.NaN;
        boolean any() { return !Double.isNaN(tg) || !Double.isNaN(ag); }
        String encode() { return f(tg) + ";" + f(tp) + ";" + f(ag) + ";" + f(ap); }
        static String f(double d) { return Double.isNaN(d) ? "x" : String.valueOf(d); }
        static Tags decode(String s) {
            Tags t = new Tags();
            if (s == null) return t;
            String[] a = s.split(";");
            if (a.length == 4) { t.tg = d(a[0]); t.tp = d(a[1]); t.ag = d(a[2]); t.ap = d(a[3]); }
            return t;
        }
        static double d(String s) { try { return "x".equals(s) ? Double.NaN : Double.parseDouble(s); } catch (Exception e) { return Double.NaN; } }
    }

    // ================================================================ settings
    static int mode(Context c) { return AudioFx.ui(c).getInt("rgMode", TRACK); }
    static int preampDb(Context c) { return AudioFx.ui(c).getInt("rgPre", 0); }

    // ================================================================ gain math (pure, tested)
    /**
     * Gain in dB for a song. [album] picks album gain (falls back to track gain, and the other way round).
     * [fallbackDb] is used when the song has no tag (NaN = 0 dB). Then pre-amp, then the peak limit
     * (never push the loudest sample above full scale), then the cap: at most +6 dB, at least -24 dB.
     */
    static double gainDb(Tags t, boolean album, double preamp, double fallbackDb) {
        double g = Double.NaN, pk = Double.NaN;
        if (t != null) {
            if (album && !Double.isNaN(t.ag)) { g = t.ag; pk = !Double.isNaN(t.ap) ? t.ap : t.tp; }
            else if (!Double.isNaN(t.tg)) { g = t.tg; pk = !Double.isNaN(t.tp) ? t.tp : t.ap; }
            else if (!Double.isNaN(t.ag)) { g = t.ag; pk = t.ap; }
        }
        boolean tagged = !Double.isNaN(g);
        if (!tagged) g = Double.isNaN(fallbackDb) ? 0 : fallbackDb;
        g += Math.max(-PREAMP_MAX, Math.min(PREAMP_MAX, preamp));
        if (g > 0) {
            // boost only as far as the peak allows; a tag without peak gets no boost above 0 dB, and (v18.9) an
            // untagged estimate, judged from the song's opening only, at most +2 dB.
            if (tagged && !Double.isNaN(pk) && pk > 0) g = Math.min(g, -20 * Math.log10(pk));
            else if (tagged) g = Math.min(g, 0);
            else g = Math.min(g, UNTAGGED_MAX_DB);
        }
        return Math.max(MIN_DB, Math.min(MAX_BOOST_DB, g));
    }

    /** The peak (linear) that goes with the gain gainDb picks, or NaN. */
    static double peakFor(Tags t, boolean album) {
        if (t == null) return Double.NaN;
        if (album && !Double.isNaN(t.ag)) return !Double.isNaN(t.ap) ? t.ap : t.tp;
        if (!Double.isNaN(t.tg)) return !Double.isNaN(t.tp) ? t.tp : t.ap;
        if (!Double.isNaN(t.ag)) return t.ap;
        return Double.NaN;
    }

    /**
     * v18.9 One ceiling for LoudnessEnhancer: the user's Volume boost [userMb] plus the song's automatic boost
     * [autoMb] (both millibels). The user's own setting is always honoured (up to MAX_TOTAL_MB); the automatic part
     * only fills what is left under MAX_TOTAL_MB and, when the song's [peak] is known, under its peak headroom.
     */
    static int totalBoostMb(int userMb, int autoMb, double peak) {
        int u = Math.max(0, Math.min(MAX_TOTAL_MB, userMb));
        int a = Math.max(0, autoMb);
        int cap = MAX_TOTAL_MB;
        if (!Double.isNaN(peak) && peak > 0) cap = Math.min(cap, (int) Math.round(Math.max(0, -20 * Math.log10(peak)) * 100));
        return Math.min(u + a, Math.max(u, cap));
    }

    /** What applyGain needs: the gain, the peak that goes with it, and whether the tags were known yet. */
    static final class Result {
        final double db, peak; final boolean known;
        Result(double db, double peak, boolean known) { this.db = db; this.peak = peak; this.known = known; }
    }
    static final Result NONE = new Result(0, Double.NaN, true);

    /** The part of a gain the player volume carries: 10^(dB/20), never above 1.0. */
    static float volume(double db) { return db >= 0 ? 1f : (float) Math.pow(10, db / 20); }

    /** The part above 0 dB, in millibels, for the LoudnessEnhancer (which already carries Volume boost). */
    static int boostMb(double db) { return db > 0 ? (int) Math.round(db * 100) : 0; }

    /** Final player volume: ramp (fade/crossfade) x song gain x ducking x sleep fade, clamped to 0..1. */
    static float compose(float ramp, float gain, float duck, float sleep) {
        float v = ramp * gain * duck * sleep;
        if (!(v > 0)) return 0f;   // also NaN
        return Math.min(1f, v);
    }

    /** Album gain when an album plays in order: shuffle off and the song next to it (before or after) is from the same album. */
    static boolean albumContext(List<PlayerService.Track> q, int i, boolean shuffle) {
        if (shuffle || q == null || i < 0 || i >= q.size()) return false;
        PlayerService.Track t = q.get(i);
        if (t == null || t.album == null || t.album.isEmpty()) return false;
        return same(t, i > 0 ? q.get(i - 1) : null) || same(t, i + 1 < q.size() ? q.get(i + 1) : null);
    }
    private static boolean same(PlayerService.Track a, PlayerService.Track b) {
        if (b == null || !a.album.equals(b.album)) return false;
        return a.albumId < 0 || b.albumId < 0 || a.albumId == b.albumId;
    }

    /**
     * Gain for the song now starting, everything included; never touches the file (v18.9). When the tags are not
     * cached yet, known=false and the gain is the safe one: the measured estimate, but cut-only.
     */
    static Result gainFor(Context c, PlayerService.Track t, boolean album) {
        if (t == null || t.live || t.uri == null || !PlayerService.isLocalUri(t.uri)) return NONE;
        int m = mode(c);
        if (m == OFF) return NONE;
        // v20.2 (review N5 residue): on the main thread only the memory cache is asked. A song not in memory is
        // "not known yet" (cut-only), and the background read that applyGain starts then looks in the database
        // (and only opens the file when the database has nothing), exactly as for a song never read before.
        boolean memOnly = onMain() && !SongCache.inMem(t.uri);
        Tags tags = memOnly ? null : cachedTags(c, t.uri);
        boolean known = tags != null;
        if (tags == null) tags = new Tags();
        double fb = Double.NaN;
        if (!tags.any()) fb = memOnly ? 0 : AudioFx.gainDb(c, t);   // measured loudness if cached and "Even out volume" is on; else 0
        boolean alb = m == ALBUM && album;
        double g = gainDb(tags, alb, preampDb(c), fb);
        if (!known) g = Math.min(g, 0);
        return new Result(g, peakFor(tags, alb), known);
    }

    private static boolean onMain() {
        android.os.Looper m = android.os.Looper.getMainLooper();
        return m != null && m == android.os.Looper.myLooper();
    }

    /** Tags from the cache only (memory, then one database row), or null when the file was never read. */
    static Tags cachedTags(Context c, String uri) {
        String s = SongCache.get(c, SongCache.RG, uri);
        return s == null ? null : Tags.decode(s);
    }

    /** Reads the tags from the file and caches them. Opens the file: background threads only. */
    static Tags tagsFor(Context c, PlayerService.Track t) {
        Tags k = cachedTags(c, t.uri);
        if (k != null) return k;
        Tags r = new Tags();
        try {
            if (t.uri.startsWith("content:") || t.uri.startsWith("file:")) {
                try (android.os.ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(Uri.parse(t.uri), "r");
                     java.io.FileInputStream in = new java.io.FileInputStream(pfd.getFileDescriptor())) {
                    r = read(new ChanSrc(in.getChannel()));
                }
            } else if (t.uri.startsWith("/")) {
                try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(t.uri, "r")) { r = read(new ChanSrc(f.getChannel())); }
            }
        } catch (Throwable e) { AppLog.w(c, "Rg.tags", e); }
        SongCache.put(c, SongCache.RG, t.uri, r.encode());
        return r;
    }

    /** uri -> callbacks waiting for a read already under way. */
    private static final java.util.Map<String, java.util.List<Runnable>> reading = new java.util.HashMap<>();

    /**
     * v18.9 Reads a song's tags on AppExecutors.io() when they are not cached yet; [done] (may be null) runs on that
     * thread afterwards. A second call for a song already being read just waits for that read.
     * Used for the song starting now and the next one in the queue.
     */
    static void prefetch(Context ctx, final PlayerService.Track t, final Runnable done) {
        if (ctx == null || t == null || t.live || t.uri == null || !PlayerService.isLocalUri(t.uri)) return;
        final Context c = ctx.getApplicationContext();
        if (mode(c) == OFF) return;
        final String u = t.uri;
        synchronized (reading) {
            java.util.List<Runnable> l = reading.get(u);
            if (l != null) { if (done != null) l.add(done); return; }
            l = new java.util.ArrayList<>();
            if (done != null) l.add(done);
            reading.put(u, l);
        }
        AppExecutors.io().execute(() -> {
            try {
                if (cachedTags(c, u) == null) tagsFor(c, t);
            } catch (Throwable e) { AppLog.w("Rg.prefetch", e); }
            finally {
                java.util.List<Runnable> l;
                synchronized (reading) { l = reading.remove(u); }
                if (l != null) for (Runnable r : l) try { r.run(); } catch (Throwable e) { AppLog.w("Rg.prefetch done", e); }
            }
        });
    }

    // ================================================================ tag reading
    /** Random-access bytes: a file channel on the phone, a byte array in tests. */
    interface Src {
        long size() throws java.io.IOException;
        /** Up to [n] bytes from [off]; shorter at the end of the file. */
        byte[] read(long off, int n) throws java.io.IOException;
    }

    static final class Bytes implements Src {
        final byte[] b;
        Bytes(byte[] b) { this.b = b; }
        public long size() { return b.length; }
        public byte[] read(long off, int n) {
            if (off < 0 || off >= b.length) return new byte[0];
            int k = (int) Math.min(n, b.length - off);
            byte[] r = new byte[k];
            System.arraycopy(b, (int) off, r, 0, k);
            return r;
        }
    }

    static final class ChanSrc implements Src {
        final java.nio.channels.FileChannel ch;
        ChanSrc(java.nio.channels.FileChannel ch) { this.ch = ch; }
        public long size() throws java.io.IOException { return ch.size(); }
        public byte[] read(long off, int n) throws java.io.IOException {
            java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(Math.max(0, n));
            while (bb.hasRemaining()) { int k = ch.read(bb, off + bb.position()); if (k <= 0) break; }
            byte[] r = new byte[bb.position()];
            bb.flip(); bb.get(r);
            return r;
        }
    }

    static Tags read(Src s) throws java.io.IOException {
        Tags t = new Tags();
        byte[] h = s.read(0, 10);
        long start = 0;
        if (h.length >= 10 && h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
            start = id3(s, h, t);
            if (t.any()) return t;
            h = s.read(start, 10);
        }
        if (h.length < 4) return t;
        if (h[0] == 'f' && h[1] == 'L' && h[2] == 'a' && h[3] == 'C') flac(s, start + 4, t);
        else if (h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S') ogg(s, start, t);
        else if (h.length >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') mp4(s, start, s.size(), 0, t);
        return t;
    }

    /** Stores one key/value if it is a gain or peak we know. Keys are case-insensitive. */
    static void put(Tags t, String key, String val) {
        if (key == null || val == null) return;
        String k = key.trim().toUpperCase(Locale.ROOT);
        double v = num(val);
        if (Double.isNaN(v)) return;
        switch (k) {
            case "REPLAYGAIN_TRACK_GAIN": t.tg = v; break;
            case "REPLAYGAIN_TRACK_PEAK": if (v > 0) t.tp = v; break;
            case "REPLAYGAIN_ALBUM_GAIN": t.ag = v; break;
            case "REPLAYGAIN_ALBUM_PEAK": if (v > 0) t.ap = v; break;
            // R128 (Opus): Q7.8 dB relative to -23 LUFS; ReplayGain's reference is about 5 dB louder.
            case "R128_TRACK_GAIN": if (Double.isNaN(t.tg)) t.tg = v / 256.0 + 5; break;
            case "R128_ALBUM_GAIN": if (Double.isNaN(t.ag)) t.ag = v / 256.0 + 5; break;
            default: break;
        }
    }

    /** "-6.54 dB", "+1,2 dB", "0.988" -> number; NaN when it isn't one. */
    static double num(String s) {
        s = s.trim().replace(',', '.');
        int e = 0;
        while (e < s.length() && "+-.0123456789eE".indexOf(s.charAt(e)) >= 0) e++;
        try { double d = Double.parseDouble(s.substring(0, e)); return Double.isInfinite(d) ? Double.NaN : d; } catch (Exception x) { return Double.NaN; }
    }

    // ---- ID3v2 (2.2 / 2.3 / 2.4): TXXX frames. Returns where the audio starts.
    static long id3(Src s, byte[] h, Tags t) throws java.io.IOException {
        int ver = h[3] & 0xff, flags = h[5] & 0xff;
        long size = syncsafe(h, 6);
        long end = 10 + size + ((flags & 0x10) != 0 ? 10 : 0);
        long p = 10;
        if (ver >= 3 && (flags & 0x40) != 0) {   // extended header
            byte[] x = s.read(p, 4);
            if (x.length < 4) return end;
            p += ver == 4 ? syncsafe(x, 0) : 4 + be(x, 0, 4);
        }
        int idLen = ver == 2 ? 3 : 4, hdr = ver == 2 ? 6 : 10;
        int guard = 0;
        while (p + hdr <= 10 + size && guard++ < 2000) {
            byte[] f = s.read(p, hdr);
            if (f.length < hdr || f[0] == 0) break;
            String id = new String(f, 0, idLen, StandardCharsets.ISO_8859_1);
            long fs = ver == 2 ? be(f, 3, 3) : ver == 4 ? syncsafe(f, 4) : be(f, 4, 4);
            if (fs <= 0) break;
            if ((id.equals("TXXX") || id.equals("TXX")) && fs < 4096) txxx(s.read(p + hdr, (int) fs), t);
            p += hdr + fs;
        }
        return end;
    }

    static void txxx(byte[] b, Tags t) {
        if (b.length < 2) return;
        int enc = b[0] & 0xff;
        boolean wide = enc == 1 || enc == 2;
        int i = 1, cut = -1;
        for (; wide ? i + 1 < b.length : i < b.length; i += wide ? 2 : 1) {
            if (b[i] == 0 && (!wide || b[i + 1] == 0)) { cut = i; break; }
        }
        if (cut < 0) return;
        String key = text(b, 1, cut, enc);
        int vs = cut + (wide ? 2 : 1);
        int ve = b.length;
        while (ve > vs && b[ve - 1] == 0) ve--;
        put(t, key, text(b, vs, ve, enc));
    }

    static String text(byte[] b, int from, int to, int enc) {
        if (to <= from) return "";
        switch (enc) {
            case 1: return new String(b, from, to - from, StandardCharsets.UTF_16).replace("\uFEFF", "");
            case 2: return new String(b, from, to - from, StandardCharsets.UTF_16BE);
            case 3: return new String(b, from, to - from, StandardCharsets.UTF_8);
            default: return new String(b, from, to - from, StandardCharsets.ISO_8859_1);
        }
    }

    // ---- FLAC: walk the metadata blocks, read VORBIS_COMMENT (type 4), skip pictures.
    static void flac(Src s, long p, Tags t) throws java.io.IOException {
        for (int guard = 0; guard < 64; guard++) {
            byte[] h = s.read(p, 4);
            if (h.length < 4) return;
            int type = h[0] & 0x7f;
            long len = be(h, 1, 3);
            if (type == 4) { if (len < (1 << 20)) vorbis(s.read(p + 4, (int) len), 0, t); return; }
            if ((h[0] & 0x80) != 0) return;
            p += 4 + len;
        }
    }

    /** Vorbis comment block (little-endian lengths) starting at [o]. */
    static void vorbis(byte[] b, int o, Tags t) {
        if (o + 4 > b.length) return;
        long vl = le(b, o);
        long q = o + 4 + vl;
        if (q + 4 > b.length) return;
        long n = le(b, (int) q); q += 4;
        for (long i = 0; i < n && q + 4 <= b.length; i++) {
            long l = le(b, (int) q); q += 4;
            if (l < 0 || q + l > b.length) return;
            String e = new String(b, (int) q, (int) l, StandardCharsets.UTF_8);
            q += l;
            int eq = e.indexOf('=');
            if (eq > 0) put(t, e.substring(0, eq), e.substring(eq + 1));
        }
    }

    // ---- Ogg (Vorbis / Opus): rebuild the second packet of the first stream from the first pages.
    static void ogg(Src s, long p, Tags t) throws java.io.IOException {
        java.io.ByteArrayOutputStream pk = new java.io.ByteArrayOutputStream();
        int packets = 0;
        long serial = -1;
        for (int guard = 0; guard < 64 && pk.size() < (1 << 20); guard++) {
            byte[] h = s.read(p, 27);
            if (h.length < 27 || h[0] != 'O' || h[1] != 'g' || h[2] != 'g' || h[3] != 'S') return;
            long ser = le(h, 14);
            int ns = h[26] & 0xff;
            byte[] lace = s.read(p + 27, ns);
            if (lace.length < ns) return;
            int body = 0;
            for (byte x : lace) body += x & 0xff;
            byte[] data = s.read(p + 27 + ns, body);
            p += 27 + ns + body;
            if (serial < 0) serial = ser;
            if (ser != serial) continue;
            int off = 0;
            for (int i = 0; i < ns && off <= data.length; i++) {
                int l = lace[i] & 0xff;
                if (packets == 1) pk.write(data, off, Math.min(l, data.length - off));
                off += l;
                if (l < 255) {   // packet ends here
                    if (packets == 1) { comment(pk.toByteArray(), t); return; }
                    packets++;
                }
            }
        }
    }

    static void comment(byte[] b, Tags t) {
        if (b.length > 7 && b[0] == 3 && new String(b, 1, 6, StandardCharsets.ISO_8859_1).equals("vorbis")) vorbis(b, 7, t);
        else if (b.length > 8 && new String(b, 0, 8, StandardCharsets.ISO_8859_1).equals("OpusTags")) vorbis(b, 8, t);
    }

    // ---- MP4 / M4A: moov > udta > meta > ilst > "----" (mean / name / data).
    static void mp4(Src s, long p, long end, int depth, Tags t) throws java.io.IOException {
        for (int guard = 0; p + 8 <= end && guard < 512; guard++) {
            byte[] h = s.read(p, 16);
            if (h.length < 8) return;
            long size = be(h, 0, 4);
            String type = new String(h, 4, 4, StandardCharsets.ISO_8859_1);
            int hl = 8;
            if (size == 1) { if (h.length < 16) return; size = (be(h, 8, 4) << 32) | be(h, 12, 4); hl = 16; }
            else if (size == 0) size = end - p;
            if (size < hl) return;
            long body = p + hl, bend = Math.min(end, p + size);
            switch (type) {
                case "moov": case "udta": case "ilst":
                    if (depth < 6) mp4(s, body, bend, depth + 1, t);
                    break;
                case "meta": {   // a full box in MP4 (4 bytes version/flags), a plain one in some QuickTime files
                    byte[] v = s.read(body, 8);
                    boolean full = !(v.length >= 8 && new String(v, 4, 4, StandardCharsets.ISO_8859_1).equals("hdlr"));
                    if (depth < 6) mp4(s, full ? body + 4 : body, bend, depth + 1, t);
                    break;
                }
                case "----":
                    if (size < 4096) freeform(s.read(body, (int) (bend - body)), t);
                    break;
                default: break;
            }
            p += size;
        }
    }

    static void freeform(byte[] b, Tags t) {
        String name = null, val = null;
        int q = 0;
        while (q + 8 <= b.length) {
            long sz = be(b, q, 4);
            if (sz < 8 || q + sz > b.length) break;
            String ty = new String(b, q + 4, 4, StandardCharsets.ISO_8859_1);
            if (ty.equals("name") && sz >= 12) name = new String(b, q + 12, (int) sz - 12, StandardCharsets.UTF_8);
            else if (ty.equals("data") && sz >= 16) val = new String(b, q + 16, (int) sz - 16, StandardCharsets.UTF_8);
            q += sz;
        }
        put(t, name, val);
    }

    // ---- byte helpers
    static long syncsafe(byte[] b, int o) { return ((b[o] & 0x7fL) << 21) | ((b[o + 1] & 0x7fL) << 14) | ((b[o + 2] & 0x7fL) << 7) | (b[o + 3] & 0x7fL); }
    static long be(byte[] b, int o, int n) { long v = 0; for (int i = 0; i < n; i++) v = (v << 8) | (b[o + i] & 0xffL); return v; }
    static long le(byte[] b, int o) { return (b[o] & 0xffL) | ((b[o + 1] & 0xffL) << 8) | ((b[o + 2] & 0xffL) << 16) | ((b[o + 3] & 0xffL) << 24); }
}
