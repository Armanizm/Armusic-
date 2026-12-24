package com.arman.musicplayer;

import org.junit.Test;
import static org.junit.Assert.*;

public class CleanTagsTest {
    @Test public void telegramSourcesGo() {
        assertEquals("Ali Darabifar", CleanTags.name("Ali Darabifar (@Emotional_Collapse)"));
        assertEquals("Better Than Drugs", CleanTags.name("Better Than Drugs | @Pen_Musix"));
        assertEquals("خیالت", CleanTags.name("خیالت (کانال تلگرام @musicfa)"));
        assertEquals("Song", CleanTags.name("Song - t.me/somechannel"));
        assertEquals("Song", CleanTags.name("Song [www.example.com]"));
        assertEquals("Song", CleanTags.name("Song.mp3"));
    }

    @Test public void artistThatIsOnlyAChannelBecomesUnknownThenSplitsTitle() {
        String[] r = CleanTags.song("Shadmehr - Taghdir", "Telegram: @Pen_Musix");
        assertEquals("Taghdir", r[0]);
        assertEquals("Shadmehr", r[1]);
        r = CleanTags.song("Better Than Drugs", "Telegram: @Pen_Musix");
        assertEquals("Better Than Drugs", r[0]);
        assertEquals(CleanTags.UNKNOWN_ARTIST, r[1]);
    }

    @Test public void unknownArtistSplit() {
        String[] r = CleanTags.song("pwmbeats - Persian Wave Music - lumira", "<unknown>");
        assertEquals("pwmbeats", r[1]);
        assertEquals("Persian Wave Music - lumira", r[0]);
        r = CleanTags.song("01 - Intro", "Unknown artist");   // a track number is not an artist
        assertEquals("01 - Intro", r[0]);
    }

    @Test public void realNamesStay() {
        assertEquals("Cornfield Chase (Piano & Rain Sounds)", CleanTags.name("Cornfield Chase (Piano & Rain Sounds)"));
        assertEquals("Good Vibes Tribe 11:11", CleanTags.name("Good Vibes Tribe 11:11"));
        assertEquals("AC/DC", CleanTags.name("AC/DC"));
        assertEquals("محمدرضا شجریان", CleanTags.name("محمدرضا شجریان"));
        assertEquals("SYBERIA TDW/LSO - SERCE (Cyberpunk)", CleanTags.name("SYBERIA TDW/LSO - SERCE (Cyberpunk)"));
        String[] r = CleanTags.song("Root Chakra I Am Safe", "Good Vibes Tribe 11:11");
        assertEquals("Good Vibes Tribe 11:11", r[1]);
        assertEquals("Root Chakra I Am Safe", r[0]);
    }

    @Test public void neverEmpties() {
        assertEquals("@onlyahandle", CleanTags.name("@onlyahandle"));
        assertEquals("Telegram", CleanTags.name("Telegram"));
        assertEquals("", CleanTags.name(""));
        assertNull(CleanTags.name(null));
    }
}
