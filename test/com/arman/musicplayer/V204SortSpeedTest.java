package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

/** v20.4 «سریع و فارسیِ درست»: Persian alphabetical order, one-spelling artists, scan generations, smart cache, 10k speed. */
public class V204SortSpeedTest {
    static PlayerService.Track t(String title, String artist, String album) {
        PlayerService.Track x = new PlayerService.Track(title, "", "content://media/external/audio/media/" + title.hashCode(), false);
        x.artist = artist; x.album = album; x.folder = "/sdcard/Music"; x.albumId = Math.abs(album.hashCode());
        return x;
    }

    static List<String> titles(List<PlayerService.Track> l) { List<String> o = new ArrayList<>(); for (PlayerService.Track x : l) o.add(x.title); return o; }

    @Test public void persianAlphabetOrder() {
        List<String> words = new ArrayList<>(Arrays.asList("یار", "وطن", "گل", "پرواز", "کوچه", "ژاله", "چشم", "آب", "باران", "زمین", "هوا"));
        Collections.shuffle(words, new java.util.Random(4));
        Collections.sort(words, SortKey::compare);
        assertEquals(Arrays.asList("آب", "باران", "پرواز", "چشم", "زمین", "ژاله", "کوچه", "گل", "وطن", "هوا", "یار"), words);
    }

    @Test public void arabicSpellingsSortWithPersianOnes() {
        // «علي» (Arabic ي) sorts exactly like «علی»; «كوچه» (Arabic ك) with «کوچه», before «گل»
        assertEquals(SortKey.of("علی"), SortKey.of("علي"));
        assertEquals(SortKey.of("کوچه"), SortKey.of("كوچه"));
        assertTrue(SortKey.compare("كوچه", "گل") < 0);
        assertTrue(SortKey.compare("گل‌پامچال", "گل یخ") > 0 || SortKey.compare("گل‌پامچال", "گل یخ") < 0);   // ZWNJ = space, no crash
        assertTrue(SortKey.compare("گل پامچال", "گلها") < 0);                                               // word end before longer word
    }

    @Test public void scriptsAndDigits() {
        List<String> l = new ArrayList<>(Arrays.asList("Zebra", "آهنگ", "۱۳۵۷", "apple", "Ebi", "یار"));
        Collections.sort(l, SortKey::compare);
        assertEquals(Arrays.asList("۱۳۵۷", "آهنگ", "یار", "apple", "Ebi", "Zebra"), l);   // digits, Persian, Latin (case-free)
    }

    @Test public void songsAlbumsAndSmartListsUseIt() {
        List<PlayerService.Track> songs = new ArrayList<>(Arrays.asList(t("یار", "B", "X"), t("پرواز", "B", "X"), t("وطن", "B", "X")));
        Collections.sort(songs, SortKey.TITLE_ORDER);
        assertEquals(Arrays.asList("پرواز", "وطن", "یار"), titles(songs));
        AlbumModel.Lib lib = AlbumModel.group(Arrays.asList(t("1", "a", "یلدا"), t("2", "a", "پاییز"), t("3", "a", "وداع")), false);
        assertEquals("پاییز", lib.albums.get(0).name);
        assertEquals("یلدا", lib.albums.get(2).name);
        SmartRules.Rule r = new SmartRules.Rule(); r.sort = "title";
        SmartRules.Ctx x = SmartRules.Ctx.of(Arrays.asList(t("یار", "B", "X"), t("پرواز", "B", "X"), t("وطن", "B", "X")), new JSONObject(), new JSONObject(), new ArrayList<>(), 1L);
        assertEquals(Arrays.asList("پرواز", "وطن", "یار"), titles(SmartRules.eval(r, x)));
    }

    @Test public void oneArtistPerSpelling() {
        List<PlayerService.Track> l = Arrays.asList(t("a", "Shajarian", "A1"), t("b", "shajarian", "A2"), t("c", "Shajarian", "A3"),
                t("d", "شجريان", "B1"), t("e", "شجریان", "B2"), t("f", "شجریان", "B3"));
        AlbumModel.Lib lib = AlbumModel.group(l, false);
        assertEquals(2, lib.artists.size());
        List<String> names = new ArrayList<>();
        for (MainActivity.Album a : lib.artists) names.add(a.name);
        assertTrue(names.contains("Shajarian"));   // the most common spelling is shown
        assertTrue(names.contains("شجریان"));
        assertEquals(AlbumModel.artistKey(l.get(3)), AlbumModel.artistKey(l.get(4)));
    }

    @Test public void olderScanIsDropped() {
        int a = LibraryLoader.scanGen.incrementAndGet();
        int b = LibraryLoader.scanGen.incrementAndGet();
        assertFalse(LibraryLoader.current(a));
        assertTrue(LibraryLoader.current(b));
    }

    @Test public void smartCacheKeyChangesWithInputs() {
        List<PlayerService.Track> s = new ArrayList<>(Arrays.asList(t("a", "b", "c")));
        String k = AutoCatalog.smartKey(s, "[]", "{}", "{}", "[]", 1000L);
        assertEquals(k, AutoCatalog.smartKey(s, "[]", "{}", "{}", "[]", 2000L));
        assertNotEquals(k, AutoCatalog.smartKey(s, "[]", "{\"x\":1}", "{}", "[]", 1000L));
        assertNotEquals(k, AutoCatalog.smartKey(s, "[1]", "{}", "{}", "[]", 1000L));
        assertNotEquals(k, AutoCatalog.smartKey(s, "[]", "{}", "{}", "[]", 1000L + 3_600_000L));
        assertNotEquals(k, AutoCatalog.smartKey(new ArrayList<>(s), "[]", "{}", "{}", "[]", 1000L));
    }

    @Test public void ruleValueNormalizedOnce() {
        SmartRules.Cond c = new SmartRules.Cond(SmartRules.GENRE, SmartRules.IS, "پاپ سنتي");
        assertEquals("پاپ سنتی", c.nv());
        c.value = "Rock";
        assertEquals("rock", c.nv());   // edited value is picked up
    }

    /** Synthetic 10k-song library: warm once, then each keystroke, the groups and the smart lists stay fast. */
    @Test public void tenThousandSongs() {
        String[] fa = {"علی", "یار", "پرواز", "گل", "کوچه", "ژاله", "شب", "بهار", "ایران", "سلام"};
        String[] ar = {"شجریان", "Ebi", "Googoosh", "Hayedeh", "Moein", "داریوش", "Shadmehr", "Homayoun", "Sattar", "Viguen"};
        List<PlayerService.Track> lib = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            PlayerService.Track x = t(fa[i % 10] + " " + i, ar[(i / 7) % 10] + (i % 50 == 0 ? " feat. Guest" : ""), "Album " + (i / 12));
            x.uri = "content://media/external/audio/media/" + i; x.albumId = i / 12; x.track = i % 12 + 1; x.genre = i % 3 == 0 ? "Pop" : "سنتی";
            x.folder = "/sdcard/Music/F" + (i % 40); x.year = 1970 + i % 50; x.duration = 200_000;
            lib.add(x);
        }
        long t0 = System.nanoTime();
        SortKey.warm(lib);
        AlbumModel.Lib g = AlbumModel.group(lib, false);
        List<PlayerService.Track> sorted = new ArrayList<>(lib);
        Collections.sort(sorted, SortKey.TITLE_ORDER);
        long scanMs = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(g.albums.size() > 800);
        assertTrue(g.artists.size() >= 10);
        // first rank primes the group caches like the scan does
        SearchNorm.rankGroups(g.albums, "x", true); SearchNorm.rankGroups(g.folders, "x", true); SearchNorm.rankGroups(g.artists, "x", false);
        String[] typed = {"ش", "شج", "شجر", "شجریان", "شجریان ع", "شجریان علی"};
        long worst = 0;
        int found = 0;
        for (String q : typed) {
            long s = System.nanoTime();
            List<PlayerService.Track> r = SearchNorm.rankTracks(sorted, q);
            SearchNorm.rankGroups(g.albums, q, true); SearchNorm.rankGroups(g.artists, q, false); SearchNorm.rankGroups(g.folders, q, true);
            LibraryScreen.topMatches(q, g.albums, g.artists, g.folders, new ArrayList<>(), 6);
            worst = Math.max(worst, (System.nanoTime() - s) / 1_000_000);
            found = r.size();
        }
        assertTrue("found " + found, found > 0 && found < 10_000);
        long s = System.nanoTime();
        SmartRules.Ctx cx = SmartRules.Ctx.of(lib, new JSONObject(), new JSONObject(), new ArrayList<>(), 1_765_000_000_000L);
        for (SmartRules.Rule r : SmartRules.builtins(1_765_000_000_000L)) SmartRules.eval(r, cx);
        SmartRules.Rule own = new SmartRules.Rule(); own.add(SmartRules.GENRE, SmartRules.HAS, "سنتي").add(SmartRules.ARTIST, SmartRules.HAS, "شجريان");
        assertFalse(SmartRules.eval(own, cx).isEmpty());
        long smartMs = (System.nanoTime() - s) / 1_000_000;
        System.out.println("10k: scan keys+group+sort " + scanMs + " ms, worst keystroke " + worst + " ms, smart lists " + smartMs + " ms");
        // generous ceilings for a shared CI machine; a phone is slower, but this runs off the main thread there
        assertTrue("keystroke " + worst + " ms", worst < 1500);
        assertTrue("scan " + scanMs + " ms", scanMs < 15000);
        assertTrue("smart " + smartMs + " ms", smartMs < 5000);
    }
}
