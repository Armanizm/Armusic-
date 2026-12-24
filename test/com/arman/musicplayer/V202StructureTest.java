package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * v20.2 "Structure": the view kit and library state holders, the merged executors, short-name report scrubbing
 * (review N7), the memory-only gain lookup on the main thread (N5 residue) and the widget refresh after an update.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class V202StructureTest {
    Context c;

    @Before public void setUp() { c = ApplicationProvider.getApplicationContext(); SongCache.clearMem(); }
    @After public void tearDown() { SongCache.clearMem(); }

    static List<PlayerService.Track> songs(int n) {
        List<PlayerService.Track> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(new PlayerService.Track("s" + i, "", "content://m/" + i, false));
        return l;
    }

    @Test public void helpersShareTheActivityHolders() {
        MainActivity ma = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(ma.kit);
        assertNotNull(ma.lib);
        assertSame(ma.kit.ui, ma.ui);                       // one Handler: removeCallbacks keeps its meaning
        assertSame(ma.kit, ma.libraryScreen.kit);
        assertSame(ma.kit, ma.pageKit.kit);
        assertSame(ma.lib, ma.libraryLoader.lib);
        assertSame(ma.lib, ma.libraryScreen.lib);
        assertEquals(ma.dp(12), ma.kit.dp(12));
        float density = ma.getResources().getDisplayMetrics().density;
        assertEquals((int) (12 * density + 0.5f), ma.kit.dp(12));
    }

    @Test public void kitBuildsTheSameViews() {
        MainActivity ma = Robolectric.buildActivity(MainActivity.class).setup().get();
        TextView p = ma.kit.pill("Songs", true);
        assertEquals(MainActivity.ON_ACC, p.getCurrentTextColor());
        ma.kit.setPill(p, false);
        assertEquals(MainActivity.SUB, p.getCurrentTextColor());
        assertNotNull(ma.kit.icon(R.drawable.ic_play, 44, MainActivity.TXT).getLayoutParams());
        assertEquals(ma.kit.dp(44), ma.kit.icon(R.drawable.ic_play, 44, MainActivity.TXT).getLayoutParams().width);
        assertTrue(ma.kit.input("Search").isSingleLine() || ma.kit.input("Search").getMaxLines() == 1);
    }

    @Test public void libraryStateKeepsSongsAndBackgroundCopyTogether() {
        LibraryState s = new LibraryState();
        List<PlayerService.Track> l = songs(4);
        AlbumModel.Lib g = AlbumModel.group(l, false);
        s.setScan(l, g);
        assertEquals(4, s.allLocal.size());
        assertEquals(4, s.snapshot().size());
        assertEquals(g.albums.size(), s.albums.size());
        assertEquals(g.folders.size(), s.folders.size());
        l.clear();                                          // the caller's list is copied, not kept
        assertEquals(4, s.allLocal.size());
        s.setLocal(songs(2));
        assertEquals(2, s.allLocal.size());
        assertEquals(2, s.snapshot().size());
        s.setScan(null, null);
        assertEquals(0, s.allLocal.size());
        assertEquals(0, s.snapshot().size());
        assertEquals(0, s.albums.size());
    }

    @Test public void executorsLiveInOnePlace() throws Exception {
        ThreadPoolExecutor bg = AppExecutors.bg();
        assertSame(bg, AppExecutors.bg());
        assertEquals(6, bg.getCorePoolSize());
        final int[] prio = {0};
        bg.submit(() -> { prio[0] = Thread.currentThread().getPriority(); }).get();
        assertEquals(Thread.NORM_PRIORITY - 1, prio[0]);
        ThreadPoolExecutor screen = AppExecutors.newScreenPool();
        assertNotSame(screen, AppExecutors.newScreenPool());
        screen.shutdown();
        screen.execute(() -> { });                          // dropped after shutdown, no exception (v10.0 rule)
    }

    @Test public void shortNamesAreScrubbedButCodeWordsAreNot() {
        assertTrue(ProblemReport.scrubbable("شب"));          // short Persian title
        assertTrue(ProblemReport.scrubbable("Sia"));
        assertFalse(ProblemReport.scrubbable("Run"));        // a code word
        assertFalse(ProblemReport.scrubbable("at"));
        assertFalse(ProblemReport.scrubbable("Ab"));         // 2-letter Latin
        assertFalse(ProblemReport.scrubbable("x"));
        assertFalse(ProblemReport.scrubbable("12"));
        assertTrue(ProblemReport.scrubbable("Bahar Bahar"));
        assertFalse(ProblemReport.scrubbable("Music"));      // common word, as before

        List<PlayerService.Track> lib = new ArrayList<>();
        PlayerService.Track t = new PlayerService.Track("شب", "", "content://m/1", false);
        t.artist = "Sia"; t.album = "Run"; t.folder = "/storage/emulated/0/Music/دل\u200Cتنگ";
        lib.add(t);
        Map<String, String> names = ProblemReport.namesOf(lib);
        String out = ProblemReport.scrubNames("Couldn't play شب by Sia in دل تنگ and دلتنگ\n\tat a.b.Run.run(Run.java:3)", names);
        assertTrue(out, out.contains("play <song> by <artist> in <folder> and <folder>"));
        assertTrue(out, out.contains("at a.b.Run.run(Run.java:3)"));   // the album "Run" never touches a trace
    }

    @Test public void mainThreadGainAsksMemoryOnly() {
        PlayerService.Track t = new PlayerService.Track("x", "", "content://media/external/audio/media/7", false);
        assertFalse(SongCache.inMem(t.uri));
        Rg.Result r = Rg.gainFor(c, t, false);
        assertFalse(r.known);
        assertFalse(SongCache.inMem(t.uri));                // no database round trip left a row in memory
        Rg.Tags tags = new Rg.Tags();
        tags.tg = -6; tags.tp = 0.5;
        SongCache.put(c, SongCache.RG, t.uri, tags.encode());
        assertTrue(SongCache.inMem(t.uri));
        Rg.Result after = Rg.gainFor(c, t, false);
        assertTrue(after.known);
    }

    @Test public void widgetRefreshAfterUpdateIsQuiet() {
        new PlayerWidget().onReceive(c, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        SongCache.warm(c);                                   // no database in this JVM: returns quietly
    }
}
