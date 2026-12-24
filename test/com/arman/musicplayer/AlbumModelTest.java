package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** v20.0 album correctness: disc → track order, album artist, compilations, year, file-name fallback. */
public class AlbumModelTest {
    static int ids = 0;

    static PlayerService.Track t(String title, String artist, String album, long albumId, int disc, int track) {
        PlayerService.Track x = new PlayerService.Track(title, "", "content://media/external/audio/media/" + (++ids), false);
        x.artist = artist; x.album = album; x.albumId = albumId; x.disc = disc; x.track = track;
        x.folder = "/sdcard/Music/" + album; x.path = x.folder + "/" + title + ".mp3";
        return x;
    }

    static List<String> titles(List<PlayerService.Track> l) {
        List<String> o = new ArrayList<>();
        for (PlayerService.Track x : l) o.add(x.title);
        return o;
    }

    @Test public void mediaStoreTrackSplitsDiscAndTrack() {
        assertEquals(2, AlbumModel.discOf(2007));
        assertEquals(7, AlbumModel.trackOf(2007));
        assertEquals(0, AlbumModel.discOf(7));
        assertEquals(7, AlbumModel.trackOf(7));
        assertEquals(0, AlbumModel.trackOf(0));
        assertEquals(3, AlbumModel.num("3/12"));
        assertEquals(3, AlbumModel.num(" 03"));
        assertEquals(12, AlbumModel.num("۱۲"));
        assertEquals(0, AlbumModel.num("A3"));
        assertEquals(0, AlbumModel.num(null));
    }

    @Test public void yearAcceptsGregorianAndSolarHijri() {
        assertEquals(1999, AlbumModel.year("1999-05-01"));
        assertEquals(1398, AlbumModel.year("۱۳۹۸"));
        assertEquals(0, AlbumModel.year("0"));
        assertEquals(0, AlbumModel.year("12"));
        assertEquals(0, AlbumModel.year(""));
    }

    @Test public void fileNameFallback() {
        assertArrayEquals(new int[]{0, 3}, AlbumModel.fromFileName("/m/03 - Song.mp3"));
        assertArrayEquals(new int[]{0, 7}, AlbumModel.fromFileName("/m/07. Song.flac"));
        assertArrayEquals(new int[]{1, 4}, AlbumModel.fromFileName("/m/1-04 Song.flac"));
        assertArrayEquals(new int[]{0, 0}, AlbumModel.fromFileName("/m/Song 2.mp3"));
        assertArrayEquals(new int[]{0, 0}, AlbumModel.fromFileName("/m/2020 Mix.mp3"));
        assertArrayEquals(new int[]{0, 0}, AlbumModel.fromFileName(null));
    }

    @Test public void albumFieldsFromScanRow() {
        PlayerService.Track x = t("Song", "A", "Al", 1, 0, 0);
        LibraryLoader.albumFields(x, "2005", null, "2001", "  Big Band ", "Jazz");
        assertEquals(2, x.disc); assertEquals(5, x.track); assertEquals(2001, x.year);
        assertEquals("Big Band", x.albumArtist); assertEquals("Jazz", x.genre);
        PlayerService.Track y = t("Song", "A", "Al", 1, 0, 0);
        y.path = "/m/Al/09 - Song.mp3";
        LibraryLoader.albumFields(y, null, "2/2", null, "<unknown>", null);
        assertEquals(2, y.disc); assertEquals(9, y.track); assertEquals(0, y.year);
        assertEquals("", y.albumArtist); assertEquals("", y.genre);
    }

    @Test public void albumPlaysDiscThenTrackThenTitle() {
        List<PlayerService.Track> l = new ArrayList<>(Arrays.asList(
                t("Zeta", "A", "Live", 5, 2, 1), t("Alpha", "A", "Live", 5, 1, 2), t("Mid", "A", "Live", 5, 1, 1),
                t("Bonus b", "A", "Live", 5, 2, 0), t("Bonus a", "A", "Live", 5, 2, 0), t("Last", "A", "Live", 5, 1, 10)));
        AlbumModel.Lib lib = AlbumModel.group(l, false);
        assertEquals(1, lib.albums.size());
        assertEquals(Arrays.asList("Mid", "Alpha", "Last", "Zeta", "Bonus a", "Bonus b"), titles(lib.albums.get(0).tracks));
    }

    @Test public void compilationGroupsUnderVariousArtists() {
        List<PlayerService.Track> l = Arrays.asList(
                t("One", "Googoosh", "Golden Hits", 9, 0, 1), t("Two", "Ebi", "Golden Hits", 9, 0, 2),
                t("Three", "Dariush", "Golden Hits", 9, 0, 3), t("Four", "Googoosh", "Golden Hits", 9, 0, 4));
        for (PlayerService.Track x : l) x.folder = "/sdcard/Music/Compilations";
        AlbumModel.Lib lib = AlbumModel.group(l, false);
        assertEquals(1, lib.albums.size());
        assertEquals(AlbumModel.VARIOUS, lib.albums.get(0).artist);
        assertEquals("هنرمندان مختلف", AlbumModel.group(l, true).albums.get(0).artist);
        // the Artists list keeps each singer
        assertEquals(3, lib.artists.size());
    }

    @Test public void albumNamedLikeItsFolderStaysTogetherWhenTaggedWithAnAlbumArtist() {
        List<PlayerService.Track> l = Arrays.asList(t("One", "Ebi", "Hits", 9, 0, 1), t("Two", "Dariush", "Hits", 9, 0, 2));
        assertEquals(2, AlbumModel.group(l, false).albums.size());   // folder-named album without tags: split by artist, as before
        for (PlayerService.Track x : l) x.albumArtist = "Various Artists";
        AlbumModel.Lib lib = AlbumModel.group(l, false);
        assertEquals(1, lib.albums.size());
        assertEquals(AlbumModel.VARIOUS, lib.albums.get(0).artist);
    }

    @Test public void guestsDoNotMakeACompilation() {
        List<PlayerService.Track> l = Arrays.asList(
                t("One", "Shadmehr", "Album", 3, 0, 1), t("Two", "Shadmehr feat. Ebi", "Album", 3, 0, 2),
                t("Three", "Shadmehr", "Album", 3, 0, 3), t("Four", "Shadmehr & Friend", "Album", 3, 0, 4));
        assertEquals("Shadmehr", AlbumModel.group(l, false).albums.get(0).artist);
    }

    @Test public void taggedAlbumArtistWinsAndGroupsTheArtist() {
        PlayerService.Track a = t("One", "Band", "Record", 4, 0, 1), b = t("Two", "Band feat. Guest", "Record", 4, 0, 2);
        a.albumArtist = "Band"; b.albumArtist = "Band";
        AlbumModel.Lib lib = AlbumModel.group(Arrays.asList(a, b), false);
        assertEquals("Band", lib.albums.get(0).artist);
        assertEquals(1, lib.artists.size());                       // "Band feat. Guest" no longer splits off
        assertEquals("Band", lib.artists.get(0).name);
        PlayerService.Track c = t("x", "S1", "Comp", 8, 0, 1), d = t("y", "S2", "Comp", 8, 0, 2);
        c.albumArtist = "Various Artists"; d.albumArtist = "VA";
        AlbumModel.Lib lib2 = AlbumModel.group(Arrays.asList(c, d), false);
        assertEquals(AlbumModel.VARIOUS, lib2.albums.get(0).artist);
        assertEquals(2, lib2.artists.size());                     // a "Various" tag never becomes an artist
    }

    @Test public void yearAndGenreReachTheAlbum() {
        PlayerService.Track a = t("a", "X", "R", 2, 0, 1), b = t("b", "X", "R", 2, 0, 2), c = t("c", "X", "R", 2, 0, 3);
        a.year = 2001; b.year = 2001; c.year = 2002; a.genre = "Pop"; b.genre = "Pop"; c.genre = "Rock";
        MainActivity.Album al = AlbumModel.group(Arrays.asList(a, b, c), false).albums.get(0);
        assertEquals(2001, al.year);
        assertEquals("Pop", al.genre);
    }

    @Test public void artistPageOldestAlbumFirstInTrackOrder() {
        PlayerService.Track n2 = t("New 2", "X", "New", 2, 0, 2), n1 = t("New 1", "X", "New", 2, 0, 1), o1 = t("Old 1", "X", "Old", 1, 0, 1);
        n2.year = 2020; n1.year = 2020; o1.year = 1999;
        MainActivity.Album r = AlbumModel.group(Arrays.asList(n2, n1, o1), false).artists.get(0);
        assertEquals(Arrays.asList("Old 1", "New 1", "New 2"), titles(r.tracks));
    }

    @Test public void folderOrder() {
        // one album in the folder: album order; mixed folder: title order as before
        PlayerService.Track a = t("B song", "X", "Alb", 1, 0, 1), b = t("A song", "X", "Alb", 1, 0, 2);
        a.folder = b.folder = "/sdcard/Music/Alb";
        assertEquals(Arrays.asList("B song", "A song"), titles(AlbumModel.group(Arrays.asList(b, a), false).folders.get(0).tracks));
        PlayerService.Track c = t("Zed", "Y", "Other", 7, 0, 1), d = t("Abe", "Z", "More", 8, 0, 9);
        c.folder = d.folder = "/sdcard/Download";
        assertEquals(Arrays.asList("Abe", "Zed"), titles(AlbumModel.group(Arrays.asList(c, d), false).folders.get(0).tracks));
    }

    @Test public void albumOrderKeepsReplayGainAlbumContext() {
        List<PlayerService.Track> l = Arrays.asList(t("c", "A", "Live", 5, 0, 3), t("a", "A", "Live", 5, 0, 1), t("b", "A", "Live", 5, 0, 2));
        List<PlayerService.Track> q = AlbumModel.group(l, false).albums.get(0).tracks;
        for (int i = 0; i < q.size(); i++) assertTrue(Rg.albumContext(q, i, false));
        assertFalse(Rg.albumContext(q, 0, true));   // shuffle: track gain
    }

    @Test public void jsonKeepsTheNewFields() {
        PlayerService.Track a = t("a", "X", "R", 2, 2, 3);
        a.year = 1999; a.albumArtist = "X"; a.genre = "Pop";
        PlayerService.Track b = PlayerService.tracksFromJson(PlayerService.tracksToJson(Arrays.asList(a)).toString()).get(0);
        assertEquals(2, b.disc); assertEquals(3, b.track); assertEquals(1999, b.year);
        assertEquals("X", b.albumArtist); assertEquals("Pop", b.genre);
        PlayerService.Track old = PlayerService.tracksFromJson("[{\"title\":\"t\",\"uri\":\"u\"}]").get(0);   // pre-20.0 data
        assertEquals(0, old.track); assertEquals("", old.albumArtist);
    }

    @Test public void artistGroupForQueueCopies() {
        PlayerService.Track a = t("a", "Solo", "R", 2, 0, 1);
        assertEquals("Solo", AlbumModel.artistGroup(a));
        a.albumArtist = "Various Artists";
        assertEquals("Solo", AlbumModel.artistGroup(a));
        a.albumArtist = "Band";
        assertEquals("Band", AlbumModel.artistGroup(a));
    }
}
