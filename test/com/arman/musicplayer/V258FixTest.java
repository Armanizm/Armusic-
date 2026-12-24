package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v25.8: atomic lyrics file writes and FLAC tag reading (lyrics and CUESHEET share one reader). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class V258FixTest {

    static byte[] le(int v) { return new byte[]{(byte) v, (byte) (v >> 8), (byte) (v >> 16), (byte) (v >> 24)}; }

    static byte[] flac(String... comments) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] vendor = "x".getBytes(StandardCharsets.UTF_8);
        body.write(le(vendor.length)); body.write(vendor);
        body.write(le(comments.length));
        for (String c : comments) { byte[] b = c.getBytes(StandardCharsets.UTF_8); body.write(le(b.length)); body.write(b); }
        byte[] vb = body.toByteArray();
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write("fLaC".getBytes(StandardCharsets.US_ASCII));
        f.write(new byte[]{0, 0, 0, 34}); f.write(new byte[34]);          // STREAMINFO
        f.write(new byte[]{(byte) 0x84, (byte) (vb.length >> 16), (byte) (vb.length >> 8), (byte) vb.length});
        f.write(vb);
        return f.toByteArray();
    }

    static String read(byte[] file, String... keys) throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream(file);
        byte[] head = new byte[10];
        assertEquals(10, Lyr.read(in, head));
        return Lyr.flacTag(in, head, keys);
    }

    @Test public void flacTags() throws Exception {
        byte[] f = flac("TITLE=a", "lyrics=hello", "CUESHEET=FILE \"x.flac\" WAVE");
        assertEquals("hello", read(f, "LYRICS"));
        assertEquals("FILE \"x.flac\" WAVE", read(f, "CUESHEET"));
        assertNull(read(f, "NOPE"));
        ByteArrayInputStream in = new ByteArrayInputStream(f); byte[] h = new byte[10]; Lyr.read(in, h);
        assertEquals("hello", Lyr.flac(in, h));
    }

    @Test public void atomicWrite() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("lyr").toFile();
        assertTrue(LyrSearch.writeFile(dir, "{\"a\":1}"));
        assertTrue(LyrSearch.writeFile(dir, "{\"a\":2}"));
        assertEquals("{\"a\":2}", new String(java.nio.file.Files.readAllBytes(new File(dir, "lyrics.json").toPath()), StandardCharsets.UTF_8));
        assertFalse(new File(dir, "lyrics.json.tmp").exists());
    }
}
