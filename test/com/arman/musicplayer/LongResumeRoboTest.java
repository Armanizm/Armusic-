package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v23.4: the 5-second save of a long piece keeps "Continue listening" right with less work. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class LongResumeRoboTest {
    static PlayerService.Track t(String n) { return new PlayerService.Track(n, "Sub", "content://media/" + n, false); }

    @Test public void savesListsAndForgets() {
        Context c = ApplicationProvider.getApplicationContext();
        LongResume.topUri = null;
        int dur = 40 * 60000;
        PlayerService.Track a = t("a"), b = t("b");
        LongResume.saveLongPos(c, a, 5 * 60000, dur);
        LongResume.saveLongPos(c, a, 6 * 60000, dur);   // second tick: list unchanged
        LongResume.saveLongPos(c, b, 7 * 60000, dur);
        assertEquals(2, LongResume.unfinished(c).size());
        assertEquals(b.uri, LongResume.unfinished(c).get(0).uri);
        assertEquals(6 * 60000, LongResume.longPos(c, a, dur));
        LongResume.saveLongPos(c, a, 8 * 60000, dur);   // a back on top
        assertEquals(a.uri, LongResume.unfinished(c).get(0).uri);
        LongResume.saveLongPos(c, a, dur - 1000, dur);  // finished: removed
        assertEquals(1, LongResume.unfinished(c).size());
        assertEquals(0, LongResume.longPos(c, a, dur));
        LongResume.saveLongPos(c, t("c"), 1000, dur);   // first seconds of a new piece: nothing written
        assertFalse(c.getSharedPreferences("longpos", Context.MODE_PRIVATE).contains("content://media/c"));
    }
}
