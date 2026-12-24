package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** v20.0 Persian-aware library search: normalization, AND matching and ranking. */
public class SearchNormTest {
    static PlayerService.Track t(String title, String artist, String album) {
        PlayerService.Track x = new PlayerService.Track(title, "", "u:" + title + artist, false);
        x.artist = artist; x.album = album;
        return x;
    }

    static MainActivity.Album g(String name, String sub) {
        MainActivity.Album a = new MainActivity.Album(); a.name = name; a.artist = sub; a.key = name; return a;
    }

    @Test public void arabicLettersMatchPersian() {
        assertEquals(SearchNorm.norm("علی"), SearchNorm.norm("علي"));
        assertEquals(SearchNorm.norm("کوچه"), SearchNorm.norm("كوچة"));
        assertEquals(SearchNorm.norm("ایران"), SearchNorm.norm("إيران"));
        assertEquals(SearchNorm.norm("آسمان"), SearchNorm.norm("اسمان"));
        assertEquals(SearchNorm.norm("خانه‌ی"), SearchNorm.norm("خانۀ"));
        assertEquals(SearchNorm.norm("خانه‌ی"), SearchNorm.norm("خانهٔ"));
    }

    @Test public void diacriticsTatweelAndCase() {
        assertEquals("محمد", SearchNorm.norm("مُحَمَّد"));
        assertEquals("سلام", SearchNorm.norm("ســـلام"));
        assertEquals("beyonce", SearchNorm.norm("Beyoncé"));
        assertEquals("abc", SearchNorm.norm("ABC"));
    }

    @Test public void zwnjSpaceAndPunctuation() {
        assertEquals("می خواهم", SearchNorm.norm("می‌خواهم"));
        assertEquals("می خواهم", SearchNorm.norm("  می   خواهم "));
        assertEquals("rock n roll", SearchNorm.norm("Rock 'n' Roll!"));
        assertTrue(SearchNorm.matches(SearchNorm.words("میخواهم"), SearchNorm.norm("می‌خواهم")));   // typed with no ZWNJ
        assertTrue(SearchNorm.matches(SearchNorm.words("می خواهم"), SearchNorm.norm("میخواهم")));    // typed with a space
    }

    @Test public void digitsAreOneDigit() {
        assertEquals("1399", SearchNorm.norm("۱۳۹۹"));
        assertEquals("1399", SearchNorm.norm("١٣٩٩"));
        assertTrue(SearchNorm.matches(SearchNorm.words("۲۰۲۰"), SearchNorm.norm("Hits 2020")));
    }

    @Test public void everyWordMustMatchInAnyField() {
        PlayerService.Track a = t("Gole Sangam", "Googoosh", "Best of");
        assertTrue(SearchNorm.score(SearchNorm.words("googoosh sangam"), a) > 0);
        assertTrue(SearchNorm.score(SearchNorm.words("sangam googoosh"), a) > 0);
        assertEquals(0, SearchNorm.score(SearchNorm.words("googoosh ebi"), a));
        assertTrue(SearchNorm.score(SearchNorm.words(""), a) > 0);
    }

    @Test public void rankingTitleBeforeArtistBeforeInside() {
        List<PlayerService.Track> l = new ArrayList<>(Arrays.asList(
                t("Love Song", "X", "A"),          // word start in title
                t("Glove", "Y", "B"),              // inside a word
                t("Other", "Love Band", "C"),      // artist starts
                t("Love", "Z", "D")));             // exact title
        List<PlayerService.Track> r = SearchNorm.rankTracks(l, "love");
        assertEquals(4, r.size());
        assertEquals("Love", r.get(0).title);
        assertEquals("Love Song", r.get(1).title);
        assertEquals("Glove", r.get(3).title);
    }

    @Test public void persianQueryRanksAndFilters() {
        List<PlayerService.Track> l = new ArrayList<>(Arrays.asList(
                t("خانه", "داریوش", "آلبوم"), t("کوچه‌ی علی", "ابی", "یاد"), t("سلام", "علي‌رضا", "تازه")));
        List<PlayerService.Track> r = SearchNorm.rankTracks(l, "علي");
        assertEquals(2, r.size());
        assertEquals("سلام", r.get(0).title);   // an artist that starts with it beats a later word in the title
        assertEquals(1, SearchNorm.rankTracks(l, "كوچه علی").size());
    }

    @Test public void tiesKeepTheUsersSortOrder() {
        List<PlayerService.Track> l = Arrays.asList(t("b x", "", ""), t("a x", "", ""));
        assertEquals("b x", SearchNorm.rankTracks(l, "x").get(0).title);
    }

    @Test public void groupsRankAndTopMatchesMixKinds() {
        List<MainActivity.Album> albums = Arrays.asList(g("Golden Hits", "Various Artists"), g("Night", "Ebi"));
        List<MainActivity.Album> artists = Arrays.asList(g("Ebi", null), g("Googoosh", null));
        List<MainActivity.Album> folders = Arrays.asList(g("Ebi collection", "/sdcard/Music/Ebi collection"));
        List<MainActivity.Album> pls = Arrays.asList(g("Road trip", null));
        assertEquals("Ebi", SearchNorm.rankGroups(artists, "ebi", false).get(0).name);
        assertEquals(1, SearchNorm.rankGroups(albums, "ebi", true).size());   // album found by its artist
        List<Object[]> top = LibraryScreen.topMatches("ebi", albums, artists, folders, pls, 6);
        assertEquals(3, top.size());
        assertEquals("Ebi", ((MainActivity.Album) top.get(0)[2]).name);        // exact artist first
        assertEquals(1, (int) (Integer) top.get(0)[1]);
        assertTrue(LibraryScreen.topMatches("", albums, artists, folders, pls, 6).isEmpty());
    }

    @Test public void cachedKeyCoversAlbumArtistAndGenre() {
        PlayerService.Track a = t("x", "y", "z");
        a.albumArtist = "Band"; a.genre = "Pop";
        assertTrue(SearchNorm.score(SearchNorm.words("pop band"), a) > 0);
    }
}
