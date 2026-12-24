package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** v16.6: "now playing" titles from internet radio (ICY metadata blocks). */
public class IcyMetadataTest {

    /** A metadata block as a station sends it: padded with zero bytes to a multiple of 16. */
    static byte[] block(byte[] text) { return Arrays.copyOf(text, (text.length / 16 + 1) * 16); }
    static byte[] block(String s) { return block(s.getBytes(StandardCharsets.UTF_8)); }

    @Test public void streamTitle() {
        assertEquals("Artist - Song", Icy.parse(block("StreamTitle='Artist - Song';StreamUrl='';")));
    }

    @Test public void apostropheInsideTitle() {
        assertEquals("Don't Stop Me Now", Icy.parse(block("StreamTitle='Don't Stop Me Now';")));
    }

    @Test public void missingTerminatorUsesLastQuote() {
        assertEquals("Song", Icy.parse(block("StreamTitle='Song'")));
    }

    @Test public void blankOrPlaceholderTitlesAreEmpty() {
        assertEquals("", Icy.parse(block("StreamTitle='';")));
        assertEquals("", Icy.parse(block("StreamTitle=' - ';")));
        assertEquals("", Icy.parse(block("StreamTitle='x';")));
    }

    @Test public void noStreamTitleIsNull() {
        assertNull(Icy.parse(block("StreamUrl='http://x';")));
        assertNull(Icy.parse(new byte[16]));
    }

    @Test public void persianUtf8() {
        assertEquals("گوگوش - من آمده‌ام", Icy.parse(block("StreamTitle='گوگوش - من آمده‌ام';")));
    }

    @Test public void latin1FallbackForNonUtf8Stations() {
        byte[] latin = "StreamTitle='Café del Mar';".getBytes(StandardCharsets.ISO_8859_1);
        assertEquals("Café del Mar", Icy.parse(block(latin)));
    }
}
