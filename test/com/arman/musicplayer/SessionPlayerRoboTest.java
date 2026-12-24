package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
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

import static org.robolectric.Shadows.shadowOf;

/**
 * v17.8: the Media3 session in front of PlayerService, driven by a real Media3 MediaController (what the
 * notification, lock screen, Bluetooth and Auto end up calling). A fake Target stands in for PlayerService:
 * no audio is played.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)   // no Conscrypt native lib for linux-arm64 build boxes
public class SessionPlayerRoboTest {

    static class Fake implements SessionPlayer.Target {
        PlayerService.Track track; boolean alive = true, playing, preparing; long pos = 12_000, dur = 200_000;
        final List<String> calls = new ArrayList<>();
        @Override public PlayerService.Track track() { return track; }
        @Override public boolean alive() { return alive; }
        @Override public boolean playing() { return playing; }
        @Override public boolean preparing() { return preparing; }
        @Override public long positionMs() { return pos; }
        @Override public long durationMs() { return dur; }
        @Override public float speed() { return 1f; }
        @Override public String nowOnAir(PlayerService.Track t) { return null; }
        @Override public byte[] art(PlayerService.Track t) { return null; }
        @Override public void play() { calls.add("play"); }
        @Override public void pause() { calls.add("pause"); }
        @Override public void next() { calls.add("next"); }
        @Override public void prev() { calls.add("prev"); }
        @Override public void stop() { calls.add("stop"); }
        @Override public void seek(long ms) { calls.add("seek:" + ms); }
        @Override public void playFromId(String id) { calls.add("id:" + id); }
        @Override public void playFromSearch(String q) { calls.add("search:" + q); }
    }

    Fake fake;
    SessionPlayer player;
    MediaSession session;
    MediaController controller;

    static PlayerService.Track song(String title, boolean live) {
        PlayerService.Track t = new PlayerService.Track(title, "Sub", "content://media/" + title.hashCode(), live);
        t.artist = "Artist"; t.album = "Album";
        return t;
    }

    @Before public void setUp() throws Exception {
        Context c = ApplicationProvider.getApplicationContext();
        fake = new Fake();
        fake.track = song("Song A", false);
        player = new SessionPlayer(Looper.getMainLooper(), fake);
        session = new MediaSession.Builder(c, player).setId("test-" + System.nanoTime())
                .setCallback(new MediaSession.Callback() {
                    @Override public ListenableFuture<List<MediaItem>> onAddMediaItems(MediaSession s, MediaSession.ControllerInfo ci, List<MediaItem> items) {
                        return com.google.common.util.concurrent.Futures.immediateFuture(items);
                    }
                }).build();
        ListenableFuture<MediaController> f = new MediaController.Builder(c, session.getToken()).buildAsync();
        for (int i = 0; i < 50 && !f.isDone(); i++) shadowOf(Looper.getMainLooper()).idle();
        controller = f.get(1, TimeUnit.SECONDS);
    }

    @After public void tearDown() {
        if (controller != null) controller.release();
        if (session != null) session.release();
        player.release();
        idle();
    }

    void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void reflectsPausedSongWithMetadata() {
        idle();
        assertEquals(Player.STATE_READY, controller.getPlaybackState());
        assertFalse(controller.getPlayWhenReady());
        assertEquals("Song A", String.valueOf(controller.getMediaMetadata().title));
        assertEquals("Artist", String.valueOf(controller.getMediaMetadata().artist));
        assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT));
        assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS));
        assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM));
        assertNotNull(session.getPlatformToken());
    }

    @Test public void playingStateFollowsServiceAfterRefresh() {
        fake.playing = true; player.refresh(); idle();
        assertTrue(controller.isPlaying());
        fake.playing = false; fake.alive = false; player.refresh(); idle();
        assertEquals(Player.STATE_IDLE, controller.getPlaybackState());
    }

    @Test public void playWhenPausedCallsPlay() {
        controller.play(); idle();
        assertEquals(List.of("play"), fake.calls);
    }

    @Test public void playWhilePlayingDoesNotToggleOff() {
        fake.playing = true; player.refresh(); idle();
        controller.play(); idle();
        assertFalse(fake.calls.contains("play"));
    }

    @Test public void pauseNextPrevAndSeekReachTheService() {
        fake.playing = true; player.refresh(); idle();
        controller.pause(); idle();
        controller.seekToNext(); idle();
        controller.seekToPrevious(); idle();
        controller.seekTo(42_000); idle();
        assertEquals(List.of("pause", "next", "prev", "seek:42000"), fake.calls);
    }

    @Test public void liveRadioCannotSeek() {
        fake.track = song("Radio", true); player.refresh(); idle();
        assertFalse(controller.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM));
        assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT));
    }

    @Test public void playFromMediaIdDoesNotToggleTheNewSongOff() {
        controller.setMediaItem(new MediaItem.Builder().setMediaId("album:7").build());
        controller.prepare();
        controller.play();
        idle();
        assertEquals(List.of("id:album:7"), fake.calls);   // the follow-up play is swallowed by the guard
    }

    @Test public void voiceSearchGoesToSearch() {
        controller.setMediaItem(new MediaItem.Builder().setRequestMetadata(
                new MediaItem.RequestMetadata.Builder().setSearchQuery("shajarian").build()).build());
        idle();
        assertEquals(List.of("search:shajarian"), fake.calls);
    }

    @Test public void stopReachesTheService() {
        controller.stop(); idle();
        assertEquals(List.of("stop"), fake.calls);
    }
}
