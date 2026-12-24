package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** v19.3 text helpers moved out of MainActivity; the old static names still give the same answers. */
public class TextKitTest {
    @Test public void timeFormats() {
        assertEquals("3:07", TextKit.mmss(187_000));
        assertEquals("1:02:03", TextKit.mmss(3_723_000));
        assertEquals("62:03", TextKit.fmt(3_723_000L));
        assertEquals(TextKit.mmss(59_999), MainActivity.mmss(59_999));
        assertEquals(TextKit.fmt(61_000L), MainActivity.fmt(61_000L));
    }

    @Test public void titles() {
        assertEquals("bahardelneshin", TextKit.normTitle("Bahar Delneshin (Official Video) [HD]"));
        assertEquals("", TextKit.normTitle(null));
        assertEquals("Bahar Delneshin", TextKit.cleanTitle("03 - Bahar_Delneshin (Official audio)").replace("- ", "").trim());
        assertEquals(TextKit.normTitle("Song 320kbps"), MainActivity.normTitle("Song 320kbps"));
        assertEquals(TextKit.cleanTitle("01. Song [Lyrics]"), MainActivity.cleanTitle("01. Song [Lyrics]"));
    }

    @Test public void namesAndUrls() {
        assertEquals("a_b_c", TextKit.safeName("a/b:c"));
        assertEquals(90, TextKit.safeName(new String(new char[200]).replace('\0', 'x')).length());
        assertEquals("a+b%26c", TextKit.enc("a b&c"));
        assertEquals(TextKit.safeName("x?y"), MainActivity.safeName("x?y"));
    }
}
