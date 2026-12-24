package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * v20.1 screen-level tests on the real activity with a fake 50-song library (5 albums in scrambled track order,
 * a compilation, Persian titles with Arabic letters): album order, Persian search, multi-select, named queues,
 * a smart playlist, and the first-run guide staying out of the way.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class LibraryScreensRoboTest {
    ActivityController<MainActivity> ac;
    static final String[] FA_TITLES = {"علي جان", "كوچه باغ", "یار دبستانی", "مرغ سحر", "سلام", "خانۀ ما", "۱۳۵۷", "ای ایران", "بهار", "گل‌ پامچال"};

    static List<PlayerService.Track> fakeLibrary() {
        List<PlayerService.Track> l = new ArrayList<>();
        int[] order = {7, 2, 9, 1, 5, 10, 3, 8, 4, 6};   // scan order is not track order
        for (int a = 0; a < 5; a++) for (int k = 0; k < 10; k++) {
            int n = a * 10 + k;
            String title = a == 4 ? FA_TITLES[k] : "Track " + (char) ('A' + (9 - k)) + a;   // titles sort opposite to track numbers
            PlayerService.Track t = new PlayerService.Track(title, "", "content://media/external/audio/media/" + (500 + n), false);
            t.album = a == 3 ? "Golden Hits" : "Album " + a;
            t.artist = a == 3 ? new String[]{"Ebi", "Dariush", "Googoosh"}[k % 3] : a == 4 ? "شجريان" : "Artist " + a;
            t.albumId = 100 + a; t.track = order[k]; t.disc = 1; t.year = 1990 + a; t.genre = a % 2 == 0 ? "Pop" : "Rock";
            t.folder = "/sdcard/Music/Folder " + a; t.path = t.folder + "/" + n + ".mp3";
            t.duration = 200_000; t.dateAdded = 1_700_000_000L + n;
            t.subtitle = t.artist;
            l.add(t);
        }
        return l;
    }

    MainActivity start() {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lang", "en").putBoolean(FirstRun.DONE, true).commit();
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        idle();
        MainActivity ma = ac.get();
        List<PlayerService.Track> lib = fakeLibrary();
        AlbumModel.Lib g = AlbumModel.group(lib, false);
        ma.lib.allLocal.clear(); ma.lib.allLocal.addAll(lib); ma.lib.localSnap.publish(lib);
        ma.lib.albums.clear(); ma.lib.albums.addAll(g.albums);
        ma.lib.artists.clear(); ma.lib.artists.addAll(g.artists);
        ma.lib.folders.clear(); ma.lib.folders.addAll(g.folders);
        ma.libraryScreen.filterLibrary();
        idle();
        return ma;
    }

    void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); }

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        Tr.on = false;
    }

    static MainActivity.Album named(List<MainActivity.Album> l, String n) { for (MainActivity.Album a : l) if (n.equals(a.name)) return a; return null; }

    @Test public void openAnAlbumPlaysInTrackOrder() {
        MainActivity ma = start();
        assertEquals(50, ma.shownSongs.size());
        assertEquals(5, ma.lib.albums.size());
        ma.libraryScreen.setLibTab(3);
        ma.albumsGrid.performItemClick(null, ma.shownAlbums.indexOf(named(ma.shownAlbums, "Album 0")), 0);
        idle();
        assertEquals(10, ma.detailTracks.size());
        for (int i = 0; i < 10; i++) assertEquals(i + 1, ma.detailTracks.get(i).track);
        MainActivity.Album comp = named(ma.lib.albums, "Golden Hits");
        assertEquals(AlbumModel.VARIOUS, comp.artist);
        assertEquals(1993, comp.year);
    }

    @Test public void persianSearchFindsArabicSpellingsAndRanks() {
        MainActivity ma = start();
        ma.librarySearch.setText("علی");           // the tag says علي
        idle();
        assertEquals(1, ma.shownSongs.size());
        assertEquals("علي جان", ma.shownSongs.get(0).title);
        ma.librarySearch.setText("کوچه");           // the tag says كوچه
        idle();
        assertEquals(1, ma.shownSongs.size());
        ma.librarySearch.setText("1357");           // Latin digits find ۱۳۵۷
        idle();
        assertEquals(1, ma.shownSongs.size());
        ma.librarySearch.setText("شجریان");         // artist with ی finds all ten (ي in the tag) and the artist group
        idle();
        assertEquals(10, ma.shownSongs.size());
        assertEquals(1, ma.shownArtists.size());
        assertEquals(View.VISIBLE, ma.libraryScreen.topHs.getVisibility());
        ma.librarySearch.setText("track a0");       // two words, AND
        idle();
        assertEquals(1, ma.shownSongs.size());
        ma.librarySearch.setText("");
        idle();
        assertEquals(50, ma.shownSongs.size());
        assertEquals(View.GONE, ma.libraryScreen.topHs.getVisibility());
    }

    @Test public void multiSelectAddsToAPlaylistAndBackLeaves() {
        MainActivity ma = start();
        ma.songsList.getOnItemLongClickListener().onItemLongClick(ma.songsList, new View(ma), 0, 0);
        assertTrue(ma.multiSelect.active());
        assertEquals(View.VISIBLE, ma.multiSelect.bar.getVisibility());
        ma.songsList.performItemClick(null, 1, 1);
        ma.songsList.performItemClick(null, 2, 2);
        assertEquals(3, ma.multiSelect.selected().size());
        assertNull(PlayerService.current());           // taps ticked songs instead of playing them
        MainActivity.Album p = ma.playlistOps.createPlaylist("Picks");
        ma.multiSelect.addTo(p, ma.multiSelect.selected());
        assertEquals(3, p.tracks.size());
        assertFalse(ma.multiSelect.active());
        ma.songsList.getOnItemLongClickListener().onItemLongClick(ma.songsList, new View(ma), 4, 4);
        assertTrue(ma.handleBack());                    // back ends select mode first
        assertFalse(ma.multiSelect.active());
        assertEquals(View.GONE, ma.multiSelect.bar.getVisibility());
        ma.songsList.getOnItemLongClickListener().onItemLongClick(ma.songsList, new View(ma), 4, 4);
        ma.libraryScreen.setLibTab(3);                  // changing tab ends it too
        assertFalse(ma.multiSelect.active());
    }

    @Test public void namedQueueSurvivesAReload() {
        MainActivity ma = start();
        List<SavedQueues.Q> l = SavedQueues.load(ma);
        SavedQueues.save(l, "Evening", new ArrayList<>(ma.shownSongs.subList(0, 12)), 4, System.currentTimeMillis());
        SavedQueues.store(ma, l);
        List<SavedQueues.Q> back = SavedQueues.load(ma);
        assertEquals(1, back.size());
        assertEquals("Evening", back.get(0).name);
        assertEquals(12, back.get(0).tracks.size());
        assertEquals(4, back.get(0).index);
    }

    @Test public void smartPlaylistOpensAsAList() throws Exception {
        MainActivity ma = start();
        SmartRules.Rule r = new SmartRules.Rule(); r.name = "Rock of 91"; r.sort = "album";
        r.add(SmartRules.GENRE, SmartRules.IS, "rock").add(SmartRules.YEAR, SmartRules.EQ, "1991");
        ma.smartLists.open(r);
        for (int i = 0; i < 40 && !SmartLists.isRuleList(ma.currentDetail); i++) { Thread.sleep(50); idle(); }
        assertTrue(SmartLists.isRuleList(ma.currentDetail));
        assertEquals(10, ma.detailTracks.size());
        for (int i = 0; i < 10; i++) assertEquals(i + 1, ma.detailTracks.get(i).track);   // album order sort
    }
}
