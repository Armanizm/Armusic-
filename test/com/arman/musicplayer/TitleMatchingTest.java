package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v16.6: title/artist clean-up used for lyrics search, dedupe, Identify and the lyrics cache key. */
public class TitleMatchingTest {

    static PlayerService.Track tr(String artist, String title) {
        PlayerService.Track t = new PlayerService.Track(title, artist, "u:" + title, false);
        t.artist = artist;
        return t;
    }

    @Test public void cleanTitleDropsVideoTagsAndTrackNumbers() {
        assertEquals("Song Name", MainActivity.cleanTitle("01 - Song Name (Official Video)"));
        assertEquals("Song", MainActivity.cleanTitle("Song [Lyrics]"));
        assertEquals("Song", MainActivity.cleanTitle("Song (Remastered 2011)"));
        assertEquals("Song", MainActivity.cleanTitle("12. Song"));
        assertEquals("my song name", MainActivity.cleanTitle("my_song_name"));
    }

    @Test public void cleanTitleKeepsMeaningfulParts() {
        assertEquals("Song (feat. Someone)", MainActivity.cleanTitle("Song (feat. Someone)"));
        assertEquals("Live Forever", MainActivity.cleanTitle("Live Forever"));
        assertEquals("", MainActivity.cleanTitle(null));
    }

    @Test public void normTitleIsLooseComparableText() {
        assertEquals("songname", MainActivity.normTitle("Song Name (Official Video) [HD]"));
        assertEquals("song", MainActivity.normTitle("Song - Official Audio"));
        assertEquals("song", MainActivity.normTitle("SONG 320kbps"));
        assertEquals("سلامدنیا", MainActivity.normTitle("سلام، دنیا!"));
        assertEquals("", MainActivity.normTitle(null));
    }

    @Test public void looseKeyAndLyricsKey() {
        assertEquals("thebeatles", LibraryLoader.looseKey("The Beatles (Remastered)"));
        assertEquals("", LibraryLoader.looseKey(null));
        assertEquals("queen|bohemianrhapsody", MainActivity.lyrKey(tr("Queen", "Bohemian Rhapsody [Live]")));
        assertEquals(MainActivity.lyrKey(tr("queen", "bohemian rhapsody")), MainActivity.lyrKey(tr("QUEEN", "Bohemian-Rhapsody")));
    }

    @Test public void songIdIgnoresVersionsAndFeatures() {
        assertEquals("daftpunk|getlucky", Taste.songId("Daft Punk feat. Pharrell Williams", "Get Lucky (Radio Edit)"));
        assertEquals(Taste.songId("A", "Song"), Taste.songId("A", "Song (Remastered 2009)"));
        assertEquals(Taste.songId("A", "Song"), Taste.songId("A", "Song - Live at Wembley"));
        assertEquals("|", Taste.songId(null, null));
    }

    @Test public void firstArtist() {
        assertEquals("A", Taste.firstArtist("A & B"));
        assertEquals("A", Taste.firstArtist("A, B"));
        assertEquals("A", Taste.firstArtist("A ft. B"));
        assertEquals("Lil Nas X", Taste.firstArtist("Lil Nas X"));
    }

    @Test public void closeAndSameTitles() {
        assertTrue(Taste.close("Hello", "hello!"));
        assertTrue(Taste.close("Hello", "Hello World"));
        assertFalse(Taste.close("abc", "abcd"));      // too short for a partial match
        assertFalse(Taste.close("", "x"));
        assertTrue(Identify.same("Song (Official Video)", "song"));
        assertTrue(Identify.same("Hello", "Hello World"));
        assertFalse(Identify.same("Hi", "Hit"));
        assertFalse(Identify.same("", ""));
    }

    @Test public void icyArtistTitleSplit() {
        assertArrayEquals(new String[]{"Artist", "Title"}, Icy.split("Artist - Title"));
        assertArrayEquals(new String[]{"A", "B - C"}, Icy.split("A - B - C"));
        assertArrayEquals(new String[]{"", "NoDash"}, Icy.split(" NoDash "));
        assertArrayEquals(new String[]{"", ""}, Icy.split(null));
    }
}
