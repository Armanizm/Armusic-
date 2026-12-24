package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.session.MediaController;
import androidx.media3.session.MediaSession;
import androidx.test.core.app.ApplicationProvider;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v18.1: Bluetooth/car "play" after the app was killed resumes the last saved song at the saved position. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class ResumptionRoboTest {
    Context c;
    SharedPreferences p;
    SessionPlayer player;
    MediaSession session;
    MediaController controller;
    SessionPlayerRoboTest.Fake fake;

    static PlayerService.Track t(String title, boolean live) {
        PlayerService.Track x = new PlayerService.Track(title, "Sub " + title, "content://media/" + title.hashCode(), live);
        x.artist = "Artist " + title; x.album = "Album";
        return x;
    }

    void save(List<PlayerService.Track> q, int index, int pos) {
        p.edit().putString("resQueue", PlayerService.tracksToJson(q).toString()).putInt("resIndex", index).putInt("resPos", pos).commit();
    }

    @Before public void setUp() {
        c = ApplicationProvider.getApplicationContext();
        p = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
        p.edit().clear().commit();
    }

    @After public void tearDown() {
        if (controller != null) controller.release();
        if (session != null) session.release();
        if (player != null) player.release();
        idle();
    }

    void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void loadsLastSongAndPosition() {
        List<PlayerService.Track> q = new ArrayList<>(List.of(t("One", false), t("Two", false), t("Three", false)));
        save(q, 1, 83_000);
        Resumption.Saved r = Resumption.load(p);
        assertNotNull(r);
        assertEquals(3, r.queue.size());
        assertEquals("Two", r.track().title);
        assertEquals(83_000, r.positionMs);
        MediaItem it = Resumption.item(r);
        assertEquals(Resumption.RESUME_ID, it.mediaId);
        assertEquals("Two", String.valueOf(it.mediaMetadata.title));
        assertEquals("Artist Two", String.valueOf(it.mediaMetadata.artist));
    }

    @Test public void radioResumesFromZeroAndBrokenOrDisabledSavesGiveNothing() {
        save(new ArrayList<>(List.of(t("Radio", true))), 0, 50_000);
        assertEquals(0, Resumption.load(p).positionMs);
        save(new ArrayList<>(List.of(t("One", false))), 3, 1000);
        assertNull(Resumption.load(p));
        save(new ArrayList<>(List.of(t("One", false))), 0, 1000);
        p.edit().putBoolean("resume", false).commit();
        assertNull(Resumption.load(p));
        p.edit().clear().commit();
        assertNull(Resumption.load(p));
    }

    void connect() throws Exception {
        fake = new SessionPlayerRoboTest.Fake();
        fake.track = null; fake.alive = false;   // app was killed: nothing loaded
        player = new SessionPlayer(Looper.getMainLooper(), fake);
        session = new MediaSession.Builder(c, player).setId("resume-" + System.nanoTime())
                .setCallback(new SessionHolder.Callback(c)).build();
        ListenableFuture<MediaController> f = new MediaController.Builder(c, session.getToken()).buildAsync();
        for (int i = 0; i < 50 && !f.isDone(); i++) idle();
        controller = f.get(1, TimeUnit.SECONDS);
        idle();
    }

    @Test public void playWithNothingLoadedResumesTheSavedSong() throws Exception {
        save(new ArrayList<>(List.of(t("One", false), t("Two", false))), 1, 61_000);
        connect();
        assertNull(session.getPlayer().getCurrentMediaItem());   // nothing loaded: Media3 asks for resumption
        controller.play(); idle();
        assertEquals(List.of("play"), fake.calls);   // RESUME_ID -> Target.play() (restore + toggle), once
        assertTrue("came through onPlaybackResumption -> setMediaItems", player.startedAt >= 0);
    }

    @Test public void playWithNothingSavedFallsBackToPlainPlay() throws Exception {
        connect();
        long before = player.startedAt;
        controller.play(); idle();
        // no saved song: Media3 falls back to a plain play (ServiceTarget then shuffles the library, as before)
        assertEquals(List.of("play"), fake.calls);
        assertEquals(before, player.startedAt);
    }
}
