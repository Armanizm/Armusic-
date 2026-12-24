package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** v20.0 the first-run guide flag on a real (Robolectric) app start. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class FirstRunRoboTest {
    ActivityController<MainActivity> ac;

    MainActivity start(boolean done) {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lang", "en").putBoolean(FirstRun.DONE, done).remove(FirstRun.STEP).commit();
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        return ac.get();
    }

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        Tr.on = false;
    }

    @Test public void freshInstallShowsTheGuideOnceAndBackSkipsIt() {
        MainActivity a = start(false);
        assertTrue(a.firstRun.isOpen());
        assertTrue(a.handleBack());                  // back on step 1 leaves the guide
        assertFalse(a.firstRun.isOpen());
        assertTrue(a.prefs.getBoolean(FirstRun.DONE, false));
        assertEquals(-1, a.prefs.getInt(FirstRun.STEP, -1));
    }

    @Test public void notShownWhenAlreadyDoneButReachableFromSettings() {
        MainActivity a = start(true);
        assertFalse(a.firstRun.isOpen());
        a.firstRun.openFromSettings();
        assertTrue(a.firstRun.isOpen());
        a.firstRun.back();
        assertFalse(a.firstRun.isOpen());
    }
}
