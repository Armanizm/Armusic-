package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * v27.5 smoke tests: every screen that had no test of its own opens on the real activity, with the fake
 * 50-song library, in English and in Persian, portrait and landscape, and back closes it, without a crash.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class ScreensSmokeRoboTest {
    ActivityController<MainActivity> ac;

    MainActivity start(String lang) {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lang", lang).putBoolean(FirstRun.DONE, true).commit();
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        idle();
        MainActivity ma = ac.get();
        List<PlayerService.Track> lib = LibraryScreensRoboTest.fakeLibrary();
        AlbumModel.Lib g = AlbumModel.group(lib, false);
        ma.lib.allLocal.clear(); ma.lib.allLocal.addAll(lib); ma.lib.localSnap.publish(lib);
        ma.lib.albums.clear(); ma.lib.albums.addAll(g.albums);
        ma.lib.artists.clear(); ma.lib.artists.addAll(g.artists);
        ma.lib.folders.clear(); ma.lib.folders.addAll(g.folders);
        ma.libraryScreen.filterLibrary();
        idle();
        return ma;
    }

    void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300)); }

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        try { Generator.stop(); } catch (Throwable ignored) { }
        try { Pomodoro.running = false; } catch (Throwable ignored) { }
        Tr.on = false;
    }

    static Map<String, Runnable> screens(MainActivity ma) {
        Map<String, Runnable> m = new LinkedHashMap<>();
        m.put("identify", () -> ma.identifyScreen.openIdentify());
        m.put("pomodoro", () -> ma.focusScreen.openPomodoro());
        m.put("breathe", () -> ma.focusScreen.openBreathe());
        m.put("focus", () -> ma.focusScreen.buildFocus());
        m.put("tasteProfile", () -> ma.tasteProfileScreen.openTasteProfile());
        m.put("playlistMatch", () -> ma.tasteProfileScreen.openPlaylistMatch());
        m.put("eq10", () -> Eq10Screen.open(ma));
        m.put("online", () -> ma.onlineScreen.buildOnline());
        m.put("smartRecent", () -> ma.smartMixes.openSmart(1));
        m.put("smartMost", () -> ma.smartMixes.openSmart(2));
        m.put("stats", () -> ma.smartMixes.openSmart(0));
        m.put("genres", () -> ma.smartMixes.openSmart(8));
        m.put("decades", () -> ma.smartMixes.openSmart(9));
        m.put("artistLocal", () -> ma.artistPages.openArtistByName("Ebi", null));
        m.put("artistPersian", () -> ma.artistPages.openArtistByName("شجريان", null));
        return m;
    }

    List<String> runAll(MainActivity ma) {
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, Runnable> e : screens(ma).entrySet()) {
            try {
                e.getValue().run();
                idle();
                ma.handleBack();   // closes the page; never finishes the activity at the root
                idle();
            } catch (Throwable t) {
                bad.add(e.getKey() + ": " + t);
            }
        }
        return bad;
    }

    @Test public void everyScreenOpensInEnglish() {
        List<String> bad = runAll(start("en"));
        assertTrue(bad.toString(), bad.isEmpty());
    }

    @Test public void everyScreenOpensInPersian() {
        MainActivity ma = start("fa");
        assertTrue("Persian is on", Tr.on);
        List<String> bad = runAll(ma);
        assertTrue(bad.toString(), bad.isEmpty());
    }

    @Test @Config(qualifiers = "land") public void everyScreenOpensInLandscape() {
        List<String> bad = runAll(start("en"));
        assertTrue(bad.toString(), bad.isEmpty());
    }

    /** Not even a caught-and-logged problem: AppLog.w records every swallowed exception by place. */
    @Test public void noSwallowedProblemsInPersian() {
        MainActivity ma = start("fa");
        java.util.Set<String> before;
        synchronized (AppLog.lastW) { before = new java.util.HashSet<>(AppLog.lastW.keySet()); }
        runAll(ma);
        idle();
        java.util.Set<String> after;
        synchronized (AppLog.lastW) { after = new java.util.TreeSet<>(AppLog.lastW.keySet()); }
        after.removeAll(before);
        assertTrue("swallowed problems while opening screens: " + after, after.isEmpty());
    }

    /** Tr.text translates a built line at once, but never a song title on a view marked raw. */
    @Test public void textHelperRespectsRaw() {
        Tr.on = true;
        android.widget.TextView a = new android.widget.TextView(ApplicationProvider.getApplicationContext());
        android.widget.TextView b = Tr.raw(new android.widget.TextView(ApplicationProvider.getApplicationContext()));
        Tr.text(a, "Nothing playing");
        Tr.text(b, "Nothing playing");
        assertEquals("چیزی پخش نمی‌شود", a.getText().toString());
        assertEquals("Nothing playing", b.getText().toString());
        Tr.text(null, "x");   // no crash
    }

    /** v27.7: the same cover asked again for a view that already shows it keeps the picture (no placeholder blink). */
    @Test public void rebindKeepsCover() {
        Context c = ApplicationProvider.getApplicationContext();
        android.widget.ImageView v = new android.widget.ImageView(c);
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888);
        String src = "content://media/external/audio/media/999";
        ImageLoader.cache.put(src + 96, bmp);
        ImageLoader.load(c, src, v, android.R.drawable.ic_media_play, 96);
        assertSame(bmp, ((android.graphics.drawable.BitmapDrawable) v.getDrawable()).getBitmap());
        ImageLoader.cache.evictAll();
        CoverStats.reset();
        ImageLoader.load(c, src, v, android.R.drawable.ic_media_play, 300);   // another size, not in memory
        assertSame("still shows the picture", bmp, ((android.graphics.drawable.BitmapDrawable) v.getDrawable()).getBitmap());
        assertEquals(1, CoverStats.kept.get());
        ImageLoader.load(c, "content://media/external/audio/media/1000", v, android.R.drawable.ic_media_play, 96);
        android.graphics.drawable.Drawable d = v.getDrawable();
        assertFalse("another song shows the placeholder", d instanceof android.graphics.drawable.BitmapDrawable
                && ((android.graphics.drawable.BitmapDrawable) d).getBitmap() == bmp);
        ImageLoader.missing.clear();
    }

    @Test public void appHealthOpensWithNewSections() {
        MainActivity ma = start("fa");
        AppHealth.open(ma);
        idle();
        ma.handleBack();
        idle();
        assertEquals("Library", ma.placeName());
    }

    /** v27.8: the layout and the tickers moved out of MainActivity still build and run. */
    @Test public void layoutAndTickersAfterMove() {
        MainActivity ma = start("en");
        assertNotNull(ma.appHeader); assertNotNull(ma.headerGear); assertNotNull(ma.content);
        assertEquals(3, ma.content.getChildCount());
        assertTrue(ma.ticker instanceof UiTicker);
        ma.ticker.run(); ma.focusHubTick.run(); ma.karaokeFrame.run();
        idle();
        ma.headerGear.performClick();
        idle();
        assertTrue(ma.handleBack());
    }

    @Test public void stillAliveAfterwards() {
        MainActivity ma = start("en");
        runAll(ma);
        assertFalse(ma.isFinishing());
        assertNotNull(ma.getWindow().getDecorView());
    }
}
