package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static org.robolectric.Shadows.shadowOf;

/** v17.8: the app as a whole on Robolectric: start-up in both languages, back order, Settings, tag-fix review, services. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)   // no Conscrypt native lib for linux-arm64 build boxes
@LooperMode(LooperMode.Mode.PAUSED)
public class AppRoboTest {

    ActivityController<MainActivity> ac;

    MainActivity start(String lang) {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lang", lang).putBoolean(FirstRun.DONE, true).commit();   // v20.0: no setup guide on top
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        return ac.get();
    }

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        Tr.on = false;
    }

    static boolean hasPersian(CharSequence s) {
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= 0x0600 && ch <= 0x06FF) return true; }
        return false;
    }

    @Test public void startsInEnglish() {
        MainActivity a = start("en");
        assertFalse(a.isFinishing());
        assertFalse(Tr.on);
        assertNotNull(a.rootFrame);
        assertEquals("Library", String.valueOf(a.headerTitle.getText()));
        assertEquals(0, a.currentTab);
    }

    @Test public void startsInPersian() {
        MainActivity a = start("fa");
        assertFalse(a.isFinishing());
        assertTrue(Tr.on);
        assertTrue("header should be Persian: " + a.headerTitle.getText(), hasPersian(a.headerTitle.getText()));
    }

    @Test public void backFromAnotherTabGoesToLibraryThenLeaves() {
        MainActivity a = start("en");
        a.showTab(2);
        assertTrue(a.handleBack());
        assertEquals(0, a.currentTab);
        assertFalse("back at the Library root leaves the app", a.handleBack());
    }

    @Test public void backClosesSettingsBeforeTabs() {
        MainActivity a = start("en");
        a.showTab(1);
        a.settingsScreen.openSettings();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(Motion.shown(a.settingsView));
        assertTrue(a.handleBack());                 // closes Settings
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(Motion.shown(a.settingsView));
        assertEquals(1, a.currentTab);               // the tab underneath is untouched
    }

    @Test public void backClosesNowPlayingFirst() {
        MainActivity a = start("en");
        a.showTab(2);
        a.nowPlaying.setVisibility(View.VISIBLE);
        assertTrue(a.handleBack());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, a.currentTab);              // Now Playing went first, the tab stays
    }

    @Test public void settingsOpensAndBuildsItsPages() {
        MainActivity a = start("en");
        a.settingsScreen.openSettings();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(a.settingsView);
        assertTrue(Motion.shown(a.settingsView));
        assertNotNull(a.setUi);
        for (int cat = 0; cat < SetUi.TITLES.length; cat++) {   // v20.3: all seven pages open without crashing
            a.settingsScreen.openSettings(cat);
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Motion.shown(a.settingsView));
        }
    }

    @Test public void settingsOpensInPersian() {
        MainActivity a = start("fa");
        a.settingsScreen.openSettings();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(Motion.shown(a.settingsView));
    }

    @Test public void tagFixReviewScreenBuilds() throws Exception {
        MainActivity a = start("en");
        List<TagFixPlan.Proposal> found = new ArrayList<>();
        found.add(TagFixPlan.fromAudd(null, "content://media/1", "Track 01", "", "", new JSONObject()
                .put("title", "Blinding Lights").put("artist", "The Weeknd").put("album", "After Hours").put("release_date", "2020-03-20")));
        found.add(TagFixPlan.fromAudd(null, "content://media/2", "AUD-1", "", "", new JSONObject()
                .put("title", "Song").put("artist", "Someone")));
        List<String> unknown = new ArrayList<>();
        unknown.add("Track 03");
        LinearLayout host = new LinearLayout(a);
        a.identifyScreen.showFixReview(host, found, unknown, null, false, 3, 3);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(host.getChildCount() >= 3);      // bar, rows, unrecognised fold, apply button
    }

    @Test public void tagFixReviewWithNothingToChangeShowsEmptyState() {
        MainActivity a = start("fa");
        LinearLayout host = new LinearLayout(a);
        List<String> unknown = new ArrayList<>();
        unknown.add("Track 03");
        a.identifyScreen.showFixReview(host, new ArrayList<>(), unknown, null, false, 1, 1);
        assertTrue(host.getChildCount() >= 1);
    }

    @Test public void playerServiceStartsWithMedia3Session() {
        org.robolectric.android.controller.ServiceController<PlayerService> sc = Robolectric.buildService(PlayerService.class).create();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(SessionHolder.session);
        assertNotNull(sc.get().session);             // platform token used by the notification
        assertTrue(SessionHolder.session.getPlayer() instanceof SessionPlayer);
        sc.destroy();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(PlayerService.inst);
        assertEquals(androidx.media3.common.Player.STATE_IDLE, SessionHolder.session.getPlayer().getPlaybackState());
    }

    @Test public void playerServiceIsTheAutoLibraryService() {   // v18.5: AutoService folded into PlayerService
        org.robolectric.android.controller.ServiceController<PlayerService> sc = Robolectric.buildService(PlayerService.class).create();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(sc.get() instanceof androidx.media3.session.MediaLibraryService);
        assertSame(SessionHolder.session, sc.get().onGetSession(null));
        sc.destroy();
        shadowOf(Looper.getMainLooper()).idle();
    }
}
