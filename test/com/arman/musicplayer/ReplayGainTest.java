package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** v18.4 Volume levelling: ReplayGain tag reading (synthetic byte fixtures), gain math, clipping, composition. */
public class ReplayGainTest {
    static final double E = 1e-6;

    // ------------------------------------------------------------------ fixture builders
    static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static byte[] be32(long v) { return new byte[]{(byte) (v >>> 24), (byte) (v >>> 16), (byte) (v >>> 8), (byte) v}; }
    static byte[] le32(long v) { return new byte[]{(byte) v, (byte) (v >>> 8), (byte) (v >>> 16), (byte) (v >>> 24)}; }
    static byte[] ss(int v) { return new byte[]{(byte) ((v >> 21) & 0x7f), (byte) ((v >> 14) & 0x7f), (byte) ((v >> 7) & 0x7f), (byte) (v & 0x7f)}; }
    static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    static byte[] txxx(int ver, String key, String val) {
        byte[] body = cat(new byte[]{3}, b(key), new byte[]{0}, b(val));
        return cat(b("TXXX"), ver == 4 ? ss(body.length) : be32(body.length), new byte[]{0, 0}, body);
    }
    static byte[] id3(int ver, byte[]... frames) {
        byte[] f = cat(frames);
        byte[] pad = new byte[20];
        return cat(b("ID3"), new byte[]{(byte) ver, 0, 0}, ss(f.length + pad.length), f, pad, new byte[]{(byte) 0xff, (byte) 0xfb, 0, 0});
    }
    static byte[] vc(String... entries) {
        List<byte[]> l = new ArrayList<>();
        l.add(le32(3)); l.add(b("lib")); l.add(le32(entries.length));
        for (String e : entries) { l.add(le32(b(e).length)); l.add(b(e)); }
        return cat(l.toArray(new byte[0][]));
    }
    static byte[] oggPage(int seq, byte[] packet) {
        // one packet per page, lacing values of 255... then the remainder (< 255 ends the packet)
        ByteArrayOutputStream lace = new ByteArrayOutputStream();
        int n = packet.length;
        while (n >= 255) { lace.write(255); n -= 255; }
        lace.write(n);
        byte[] lc = lace.toByteArray();
        byte[] h = cat(b("OggS"), new byte[]{0, (byte) (seq == 0 ? 2 : 0)}, new byte[8], le32(1234), le32(seq), new byte[4], new byte[]{(byte) lc.length});
        return cat(h, lc, packet);
    }
    static byte[] atom(String type, byte[]... body) { byte[] x = cat(body); return cat(be32(8 + x.length), b(type), x); }
    static byte[] fullAtom(String type, byte[]... body) { return atom(type, cat(new byte[4], cat(body))); }
    static byte[] freeform(String name, String val) {
        return atom("----", fullAtom("mean", b("com.apple.iTunes")), fullAtom("name", b(name)),
                atom("data", be32(1), new byte[4], b(val)));
    }

    static Rg.Tags read(byte[] f) throws Exception { return Rg.read(new Rg.Bytes(f)); }

    // ------------------------------------------------------------------ tag reading
    @Test public void id3v24Txxx() throws Exception {
        Rg.Tags t = read(id3(4, txxx(4, "REPLAYGAIN_TRACK_GAIN", "-7.50 dB"), txxx(4, "replaygain_track_peak", "0.988"),
                txxx(4, "REPLAYGAIN_ALBUM_GAIN", "-6.25 dB"), txxx(4, "REPLAYGAIN_ALBUM_PEAK", "1.02")));
        assertEquals(-7.5, t.tg, E); assertEquals(0.988, t.tp, E); assertEquals(-6.25, t.ag, E); assertEquals(1.02, t.ap, E);
    }

    @Test public void id3v23SkipsOtherFramesAndUtf16() throws Exception {
        byte[] apic = cat(b("APIC"), be32(300), new byte[]{0, 0}, new byte[300]);
        byte[] key = "REPLAYGAIN_TRACK_GAIN".getBytes(StandardCharsets.UTF_16LE), val = "+2.10 dB".getBytes(StandardCharsets.UTF_16LE);
        byte[] body = cat(new byte[]{1, (byte) 0xff, (byte) 0xfe}, key, new byte[]{0, 0, (byte) 0xff, (byte) 0xfe}, val);
        byte[] tx = cat(b("TXXX"), be32(body.length), new byte[]{0, 0}, body);
        Rg.Tags t = read(id3(3, apic, tx));
        assertEquals(2.1, t.tg, E);
        assertTrue(Double.isNaN(t.ag));
    }

    @Test public void flacVorbisCommentAfterPicture() throws Exception {
        byte[] streaminfo = cat(new byte[]{0, 0, 0, 34}, new byte[34]);
        byte[] pic = cat(new byte[]{6, 0, 0, 100}, new byte[100]);
        byte[] c = vc("TITLE=x", "REPLAYGAIN_TRACK_GAIN=-3.10 dB", "REPLAYGAIN_TRACK_PEAK=0.5", "REPLAYGAIN_ALBUM_GAIN=-4 dB");
        byte[] vcb = cat(new byte[]{(byte) 0x84, 0, (byte) (c.length >> 8), (byte) c.length}, c);
        Rg.Tags t = read(cat(b("fLaC"), streaminfo, pic, vcb, new byte[16]));
        assertEquals(-3.1, t.tg, E); assertEquals(0.5, t.tp, E); assertEquals(-4, t.ag, E);
    }

    @Test public void oggVorbisComment() throws Exception {
        byte[] ident = cat(new byte[]{1}, b("vorbis"), new byte[23]);
        byte[] comm = cat(new byte[]{3}, b("vorbis"), vc("REPLAYGAIN_ALBUM_GAIN=-8.00 dB", "REPLAYGAIN_ALBUM_PEAK=0.9"), new byte[]{1});
        Rg.Tags t = read(cat(oggPage(0, ident), oggPage(1, comm)));
        assertEquals(-8, t.ag, E); assertEquals(0.9, t.ap, E);
    }

    @Test public void opusR128AndLongPacket() throws Exception {
        byte[] head = cat(b("OpusHead"), new byte[11]);
        String pad = new String(new char[600]).replace('\0', 'a');   // forces a packet over 255 bytes
        byte[] tags = cat(b("OpusTags"), vc("COMMENT=" + pad, "R128_TRACK_GAIN=-1280"));
        Rg.Tags t = read(cat(oggPage(0, head), oggPage(1, tags)));
        assertEquals(-1280 / 256.0 + 5, t.tg, E);   // -5 dB vs -23 LUFS -> 0 dB ReplayGain
    }

    @Test public void mp4Freeform() throws Exception {
        byte[] ilst = atom("ilst", freeform("replaygain_track_gain", "-9.20 dB"), freeform("replaygain_track_peak", "0.75"));
        byte[] meta = fullAtom("meta", atom("hdlr", new byte[25]), ilst);
        byte[] f = cat(atom("ftyp", b("M4A "), new byte[4]), atom("mdat", new byte[64]), atom("moov", atom("mvhd", new byte[100]), atom("udta", meta)));
        Rg.Tags t = read(f);
        assertEquals(-9.2, t.tg, E); assertEquals(0.75, t.tp, E);
    }

    @Test public void untaggedAndGarbage() throws Exception {
        assertFalse(read(new byte[]{1, 2, 3}).any());
        assertFalse(read(id3(4, txxx(4, "SOMETHING", "1"))).any());
        assertFalse(read(cat(b("fLaC"), new byte[]{(byte) 0x84, (byte) 0xff, (byte) 0xff, (byte) 0xff})).any());   // truncated
        Rg.Tags x = new Rg.Tags(); x.tg = -2; x.ap = 0.5;
        Rg.Tags y = Rg.Tags.decode(x.encode());
        assertEquals(-2, y.tg, E); assertEquals(0.5, y.ap, E); assertTrue(Double.isNaN(y.tp));
    }

    // ------------------------------------------------------------------ gain math
    static Rg.Tags tags(double tg, double tp, double ag, double ap) { Rg.Tags t = new Rg.Tags(); t.tg = tg; t.tp = tp; t.ag = ag; t.ap = ap; return t; }

    @Test public void trackVsAlbumAndFallback() {
        Rg.Tags t = tags(-7, 0.9, -5, 1.0);
        assertEquals(-7, Rg.gainDb(t, false, 0, Double.NaN), E);
        assertEquals(-5, Rg.gainDb(t, true, 0, Double.NaN), E);
        assertEquals(-7, Rg.gainDb(tags(-7, 0.9, Double.NaN, Double.NaN), true, 0, Double.NaN), E);   // no album gain -> track
        assertEquals(0, Rg.gainDb(new Rg.Tags(), false, 0, Double.NaN), E);                             // nothing -> 0 dB
        assertEquals(-2.5, Rg.gainDb(new Rg.Tags(), false, 0, -2.5), E);                                 // measured loudness
        assertEquals(-4, Rg.gainDb(t, false, 3, Double.NaN), E);                                         // pre-amp
    }

    @Test public void peakProtectionAndCaps() {
        // +8 dB wanted, peak 0.5 allows +6.02 -> capped at +6
        assertEquals(6, Rg.gainDb(tags(8, 0.5, Double.NaN, Double.NaN), false, 0, Double.NaN), E);
        // +4 dB wanted, peak 0.8 allows +1.94
        assertEquals(-20 * Math.log10(0.8), Rg.gainDb(tags(4, 0.8, Double.NaN, Double.NaN), false, 0, Double.NaN), E);
        // tag without peak: no boost above 0 dB
        assertEquals(0, Rg.gainDb(tags(3, Double.NaN, Double.NaN, Double.NaN), false, 0, Double.NaN), E);
        // pre-amp pushing a peak-1.0 song above 0 stays at 0
        assertEquals(0, Rg.gainDb(tags(-1, 1.0, Double.NaN, Double.NaN), false, 6, Double.NaN), E);
        // pre-amp clamp to +/-6 and floor -24
        assertEquals(-20, Rg.gainDb(tags(-26, 0.5, Double.NaN, Double.NaN), false, 20, Double.NaN), E);
        assertEquals(-24, Rg.gainDb(tags(-30, 0.5, Double.NaN, Double.NaN), false, -6, Double.NaN), E);
    }

    @Test public void volumeNeverAboveOne() {
        assertEquals(1f, Rg.volume(4), 0);
        assertEquals(1f, Rg.volume(0), 0);
        assertEquals(0.5012f, Rg.volume(-6), 1e-4);
        assertEquals(400, Rg.boostMb(4));
        assertEquals(0, Rg.boostMb(-3));
    }

    // ------------------------------------------------------------------ composition
    @Test public void composeMultipliesFactors() {
        float g = Rg.volume(-6);
        assertEquals(0.5f * g, Rg.compose(0.5f, g, 1f, 1f), 1e-6);                 // crossfade halfway
        assertEquals(0.3f * g, Rg.compose(1f, g, 0.3f, 1f), 1e-6);                 // ducked
        assertEquals(0.25f * 0.3f * 0.5f * g, Rg.compose(0.25f, g, 0.3f, 0.5f), 1e-6);   // all at once
        assertEquals(1f, Rg.compose(1.5f, 1f, 1f, 1f), 0);                         // never above 1.0
        assertEquals(0f, Rg.compose(Float.NaN, 1f, 1f, 1f), 0);
        assertEquals(0f, Rg.compose(-1f, 1f, 1f, 1f), 0);
        // a ramp from 0 to 1 never exceeds the song gain
        for (int i = 0; i <= 10; i++) assertTrue(Rg.compose(i / 10f, g, 1f, 1f) <= g + 1e-6);
    }

    @Test public void albumContextOnlyInOrder() {
        List<PlayerService.Track> q = new ArrayList<>();
        for (int i = 0; i < 3; i++) { PlayerService.Track t = new PlayerService.Track("s" + i, "", "content://x/" + i, false); t.album = "A"; t.albumId = 7; q.add(t); }
        PlayerService.Track o = new PlayerService.Track("o", "", "content://x/o", false); o.album = "B"; q.add(o);
        assertTrue(Rg.albumContext(q, 1, false));
        assertTrue(Rg.albumContext(q, 2, false));
        assertFalse(Rg.albumContext(q, 1, true));    // shuffle
        assertFalse(Rg.albumContext(q, 3, false));   // lone song of album B
        assertFalse(Rg.albumContext(q, -1, false));
    }
}
