package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** v16.6: time, duration and size text shown across the app. */
public class TimeAndSizeFormatTest {

    @Test public void fmtIsMinutesAndSeconds() {
        assertEquals("0:00", MainActivity.fmt(0));
        assertEquals("0:00", MainActivity.fmt(999));
        assertEquals("1:01", MainActivity.fmt(61_000));
        assertEquals("62:05", MainActivity.fmt(3_725_000));   // no hour part by design
    }

    @Test public void mmssAddsHoursFromOneHour() {
        assertEquals("0:00", MainActivity.mmss(0));
        assertEquals("0:59", MainActivity.mmss(59_999));
        assertEquals("59:59", MainActivity.mmss(3_599_000));
        assertEquals("1:00:00", MainActivity.mmss(3_600_000));
        assertEquals("1:01:01", MainActivity.mmss(3_661_000));
    }

    @Test public void podcastDurationParsing() {
        assertEquals(3_723_000, SpokenScreen.parseDur("1:02:03"));
        assertEquals(2_730_000, SpokenScreen.parseDur("45:30.5"));
        assertEquals(1_800_000, SpokenScreen.parseDur(" 1800 "));
        assertEquals(12_500, SpokenScreen.parseDur("12.5"));
        assertEquals(0, SpokenScreen.parseDur(null));
        assertEquals(0, SpokenScreen.parseDur(""));
        assertEquals(0, SpokenScreen.parseDur("about an hour"));
    }

    @Test public void archiveLengthParsing() {
        assertEquals(205_000, OnlineSources.parseLen("03:25"));
        assertEquals(205_400, OnlineSources.parseLen("205.4"));
        assertEquals(0, OnlineSources.parseLen(""));
        assertEquals(0, OnlineSources.parseLen(null));
        assertEquals(0, OnlineSources.parseLen("n/a"));
    }

    @Test public void fmtLenKeepsClockTextAndConvertsSeconds() {
        assertEquals("3:25", SettingsScreen.fmtLen("3:25"));
        assertEquals("3:25", SettingsScreen.fmtLen("205.4"));
        assertEquals("abc", SettingsScreen.fmtLen("abc"));
    }

    @Test public void listenTimeText() {
        assertEquals("0 min", StatsScreen.fmtListen(59_999));
        assertEquals("59 min", StatsScreen.fmtListen(59 * 60_000L));
        assertEquals("1 h 1 min", StatsScreen.fmtListen(61 * 60_000L));
        assertEquals("2 h 5 min", WeekRecap.mins(125 * 60_000L));
        assertEquals("5 min", WeekRecap.mins(5 * 60_000L + 59_000));
    }

    @Test public void fileSizes() {
        assertEquals("", TrackMenu.fmtSize(0));
        assertEquals("2 KB", TrackMenu.fmtSize(2048));
        assertEquals("5.0 MB", TrackMenu.fmtSize(5L * 1024 * 1024));
        assertEquals("0 KB", MoreUi.mb(500));
        assertEquals("1.5 MB", MoreUi.mb(1_572_864));
    }

    @Test public void safeFileNames() {
        assertEquals("AC_DC_ Back In Black_", MainActivity.safeName("AC/DC: Back In Black?"));
        assertEquals("a_b_c_d_e_f", MainActivity.safeName("a\\b*c\"d<e|f"));
        assertEquals("x", MainActivity.safeName("  x  "));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) sb.append('n');
        assertEquals(90, MainActivity.safeName(sb.toString()).length());
    }

    @Test public void urlEncoding() {
        assertEquals("a+b%26c%3Dd", MainActivity.enc("a b&c=d"));
        assertEquals("%D8%B3%D9%84%D8%A7%D9%85", MainActivity.enc("سلام"));
    }

    @Test public void id3SizeFieldsRoundTrip() {
        for (int v : new int[]{0, 127, 128, 0x0FFFFFFF, 12345678}) {
            assertEquals(v, Id3Writer.syncsafe(Id3Writer.toSyncsafe(v), 0));
            assertEquals(v, Id3Writer.int32(Id3Writer.toInt32(v), 0));
        }
        assertArrayEquals(new byte[]{0, 0, 1, 0}, Id3Writer.toSyncsafe(128));
    }
}
