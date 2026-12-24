package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v26.3: Stats (listening history) had no test of its own. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class StatsRoboTest {
    private final Context c = ApplicationProvider.getApplicationContext();

    @Test public void playsAreCountedAndKeptForTheWeek() {
        PlayerService.Track t = new PlayerService.Track("Bahar Bahar", "Sima Bina", "content://m/stats1", false);
        int before = ((Integer) Stats.week(c)[4]).intValue();   // stores can carry over between tests
        Stats.countPlay(c, t);
        Stats.countPlay(c, t);
        assertEquals(2, Stats.obj(c, "counts").optInt(t.uri));
        assertTrue(Stats.obj(c, "last").optLong(t.uri) > 0);
        assertEquals(before + 2, ((Integer) Stats.week(c)[4]).intValue());
    }

    @Test public void liveRadioIsNotAnArtist() {
        PlayerService.Track r = new PlayerService.Track("Radio Javan", "Live", "http://radio.example/stream", true);
        Stats.countPlay(c, r);
        assertEquals(1, Stats.obj(c, "counts").optInt(r.uri));
        assertFalse(Stats.obj(c, "artists").has(r.artist == null ? "" : r.artist));
    }

    @Test public void nothingHappensWithoutASong() {
        String before = Stats.raw(c, "counts");
        Stats.countPlay(c, null);
        assertEquals(before, Stats.raw(c, "counts"));
    }

    @Test public void dayAndBucket() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(2026, java.util.Calendar.DECEMBER, 15, 19, 30, 0);
        assertEquals("20261215", Stats.day(k.getTimeInMillis()));
        assertEquals(3, Stats.bucket(k.getTimeInMillis()));   // evening
        k.set(java.util.Calendar.HOUR_OF_DAY, 7);
        assertEquals(1, Stats.bucket(k.getTimeInMillis()));   // morning
    }

    @Test public void outOfMemoryIsSpottedThroughCauses() {
        assertTrue(AppLog.isOom(new OutOfMemoryError()));
        assertTrue(AppLog.isOom(new RuntimeException(new IllegalStateException(new OutOfMemoryError()))));
        assertFalse(AppLog.isOom(new RuntimeException("x")));
        assertFalse(AppLog.isOom(null));
    }
}
