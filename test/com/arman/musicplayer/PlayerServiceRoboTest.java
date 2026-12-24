package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

/**
 * v18.3: PlayerService state machine with a fake player (no ExoPlayer, no audio). Covers the notification/start
 * actions (also while the service was dead), audio focus loss/duck/regain, crossfade start, the gapless
 * next-failed fallback, the sleep timer and podcast resume. Nothing here proves real audio on a device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class PlayerServiceRoboTest {

    /** Stands in for Xp: remembers what the service asked and plays nothing. */
    static class FakeXp extends Xp {
        String prepared; boolean playing, released; int pos, dur = 240_000, seekedTo = -1, starts, pauses;
        String next; float vol = 1f;
        FakeXp(Context c) { super(c); }
        @Override void prepare(String uri, String hint) { prepared = uri; }
        @Override void start() { playing = true; starts++; }
        @Override void pause() { playing = false; pauses++; }
        @Override void seekTo(int ms) { seekedTo = ms; pos = ms; }
        @Override void setVolume(float v) { vol = v; }
        @Override void setSpeedPitch(float s, float p) { }
        @Override void setAux(int id, float l) { }
        @Override boolean canQueueNext(String uri, String hint) { return true; }
        @Override void setNext(String uri) { next = uri; }
        @Override void clearNext() { next = null; }
        @Override boolean isPlaying() { return !released && playing; }
        @Override int getCurrentPosition() { return pos; }
        @Override int getDuration() { return dur; }
        @Override void release() { released = true; playing = false; }
    }

    static class TestService extends PlayerService {
        final List<FakeXp> made = new ArrayList<>();
        @Override Xp newPlayer() { FakeXp f = new FakeXp(this); made.add(f); return f; }
        FakeXp last() { return made.isEmpty() ? null : made.get(made.size() - 1); }
    }

    Context c;
    SharedPreferences ui;
    ServiceController<TestService> ctl;
    TestService s;

    static PlayerService.Track t(String title) {
        PlayerService.Track x = new PlayerService.Track(title, "Sub", "content://media/external/audio/media/" + Math.abs(title.hashCode()), false);
        x.artist = "A"; x.album = "Al";
        return x;
    }

    @Before public void setUp() {
        c = ApplicationProvider.getApplicationContext();
        ui = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
        ui.edit().clear().putBoolean("smoothPause", false).putBoolean("autoplay", false).putBoolean("gapless", true).commit();
        c.getSharedPreferences("podpos", Context.MODE_PRIVATE).edit().clear().commit();
        PlayerService.PS.setQueue(new ArrayList<>());
        PlayerService.PS.setIndex(-1);
        PlayerService.PS.setResumePos(0);
        PlayerSettings.sleepAt = 0; PlayerSettings.sleepEndOfSong = false; PlayerSettings.crossfade = 0;
        PlayerSettings.abA = -1; PlayerSettings.abB = -1;
        ctl = Robolectric.buildService(TestService.class);
        s = ctl.create().get();
    }

    @After public void tearDown() {
        try { ctl.destroy(); } catch (Throwable ignored) { }
        PlayerService.PS.setQueue(new ArrayList<>());
        PlayerService.PS.setIndex(-1);
        PlayerSettings.crossfade = 0; PlayerSettings.sleepAt = 0;
        idle();
    }

    void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    void queue(String... titles) {
        List<PlayerService.Track> q = new ArrayList<>();
        for (String x : titles) q.add(t(x));
        PlayerService.PS.setQueue(q);
        PlayerService.PS.setIndex(0);
    }

    void saveQueue(int index, String... titles) {
        List<PlayerService.Track> q = new ArrayList<>();
        for (String x : titles) q.add(t(x));
        ui.edit().putString("resQueue", PlayerService.tracksToJson(q).toString()).putInt("resIndex", index).putInt("resPos", 0).commit();
    }

    int start(String action) { return s.onStartCommand(PlayerService.control(c, action), 0, 1); }   // v19.0: with the token
    int startFromOtherApp(String action, String tok) {
        Intent i = new Intent(c, PlayerService.class).setAction(action);
        if (tok != null) i.putExtra(PlayerService.EXTRA_TOKEN, tok);
        return s.onStartCommand(i, 0, 1);
    }

    /** Plays the current song through the fake and reports it prepared (what ExoPlayer would do). */
    FakeXp playPrepared() { return playPrepared(240_000); }
    FakeXp playPrepared(int durMs) {
        s.playCurrent();
        FakeXp f = s.last();
        f.dur = durMs;
        s.onPrepared(f);
        return f;
    }

    // ---------- start actions ----------

    @Test public void actionsWhileDeadWithNothingSavedStopCleanly() {
        for (String a : new String[]{PlayerService.A_PLAY, PlayerService.A_TOGGLE, PlayerService.A_NEXT, PlayerService.A_PREV, PlayerService.A_STOP}) {
            assertEquals(android.app.Service.START_NOT_STICKY, start(a));
            assertNull(a, s.current());
            assertTrue(a, shadowOf(s).isStoppedBySelf());
        }
        assertTrue(s.made.isEmpty());
    }

    // ---------- v19.0 control token ----------

    @Test public void controlsFromOtherAppsAreIgnored() {
        queue("One", "Two", "Three");
        FakeXp f = playPrepared();
        assertTrue(s.isPlaying());
        startFromOtherApp(PlayerService.A_TOGGLE, null);              // no token
        assertTrue(s.isPlaying());
        startFromOtherApp(PlayerService.A_NEXT, "0123456789abcdef0123456789abcdef");   // wrong token
        assertEquals(0, PlayerService.PS.index());
        startFromOtherApp(PlayerService.A_STOP, "");
        assertEquals(0, PlayerService.PS.index());
        assertFalse(f.released);
        assertTrue(s.fg);                                             // still playing in the foreground
        start(PlayerService.A_NEXT);                                  // the app's own intent still works
        assertEquals(1, PlayerService.PS.index());
    }

    @Test public void untrustedPlayWhileDeadDoesNotStartPlayback() {
        saveQueue(1, "One", "Two", "Three");
        assertEquals(android.app.Service.START_NOT_STICKY, startFromOtherApp(PlayerService.A_PLAY, null));
        assertTrue(s.made.isEmpty());                                 // no player was made
        assertTrue(shadowOf(s).isStoppedBySelf());
    }

    @Test public void tokenIsStableAndRandom() {
        String a = PlayerService.token(c), b = PlayerService.token(c);
        assertEquals(a, b);
        assertEquals(32, a.length());
        assertTrue(PlayerService.tokenMatches(a, b));
        assertFalse(PlayerService.tokenMatches(null, a));
        assertFalse(PlayerService.tokenMatches(a.substring(1), a));
        assertEquals(a, PlayerService.control(c, PlayerService.A_PLAY).getStringExtra(PlayerService.EXTRA_TOKEN));
    }

    @Test public void playWhileDeadRestoresTheSavedSongAndPlaysIt() {
        saveQueue(1, "One", "Two", "Three");
        start(PlayerService.A_PLAY);
        assertEquals("Two", s.current().title);
        assertNotNull(s.last());
        assertEquals(s.current().uri, s.last().prepared);
        s.onPrepared(s.last());
        assertTrue(s.isPlaying());
        assertTrue(s.fg);
    }

    @Test public void toggleNextPrevStopActions() {
        queue("One", "Two", "Three");
        FakeXp f = playPrepared();
        assertTrue(s.isPlaying());
        start(PlayerService.A_TOGGLE);           // smoothPause off: pauses at once
        assertFalse(s.isPlaying());
        assertEquals(1, f.pauses);
        start(PlayerService.A_TOGGLE);
        assertTrue(s.isPlaying());
        start(PlayerService.A_NEXT);
        assertEquals(1, PlayerService.PS.index());
        assertTrue(f.released);
        assertEquals("Two", s.current().title);
        s.onPrepared(s.last());
        start(PlayerService.A_PREV);             // under 3 s in: previous song
        assertEquals(0, PlayerService.PS.index());
        FakeXp g = playPrepared();
        g.pos = 60_000;
        start(PlayerService.A_PREV);             // past 3 s: back to the start of the same song
        assertEquals(0, PlayerService.PS.index());
        assertEquals(0, g.seekedTo);
        start(PlayerService.A_STOP);             // the notification's close button
        assertEquals(-1, PlayerService.PS.index());
        assertTrue(s.last().released);
        assertFalse(s.fg);
        assertTrue(shadowOf(s).isStoppedBySelf());
    }

    @Test public void mediaButtonWhileDeadResumesSavedSongInForeground() {
        saveQueue(0, "One", "Two");
        Intent mb = new Intent(Intent.ACTION_MEDIA_BUTTON)
                .putExtra(Intent.EXTRA_KEY_EVENT, new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
        assertEquals(android.app.Service.START_NOT_STICKY, s.onStartCommand(mb, 0, 1));
        assertEquals("One", s.current().title);
        assertTrue(s.fg);
    }

    // ---------- audio focus ----------

    @Test public void transientLossPausesAndGainResumes() {
        queue("One", "Two");
        FakeXp f = playPrepared();
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);   // a phone call
        assertFalse(s.isPlaying());
        assertTrue(s.focusPaused);
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(s.isPlaying());
        assertFalse(s.focusPaused);
        assertEquals(1f, f.vol, 0.001f);
    }

    @Test public void duckLowersAndGainRestoresVolume() {
        queue("One");
        FakeXp f = playPrepared();
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertTrue(s.isPlaying());
        assertTrue(f.vol < 0.5f);
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(1f, f.vol, 0.001f);
    }

    @Test public void permanentLossPausesAndGainDoesNotResume() {
        queue("One");
        playPrepared();
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);   // another music app
        assertFalse(s.isPlaying());
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(s.isPlaying());
    }

    @Test public void userPauseDuringTransientLossIsNotUndoneByGain() {
        queue("One");
        playPrepared();
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        s.toggle(); s.toggle();                  // user presses play then pause while the call is on
        s.focusListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(s.isPlaying());
    }

    // ---------- crossfade ----------

    @Test public void crossfadeStartsNearTheEndAndHandsOverToTheNextSong() {
        PlayerSettings.crossfade = 4;
        queue("One", "Two");
        FakeXp f = playPrepared();
        f.dur = 200_000; f.pos = 100_000;
        s.crossfadeTick();
        assertNull("not yet: far from the end", s.fadeOut);
        f.pos = 199_000;
        s.crossfadeTick();
        assertSame(f, s.fadeOut);
        assertEquals(1, PlayerService.PS.index());
        assertNotSame(f, s.mp);
        assertEquals(s.current().uri, s.last().prepared);
        s.onPrepared(s.last());
        assertEquals("new song starts silent and fades in", 0f, s.last().vol, 0.001f);
    }

    @Test public void noCrossfadeOnLastSongWhenQueueHasOneSong() {
        PlayerSettings.crossfade = 4;
        queue("Only");
        FakeXp f = playPrepared();
        f.dur = 200_000; f.pos = 199_000;
        s.crossfadeTick();
        assertNull(s.fadeOut);
        assertSame(f, s.mp);
    }

    // ---------- gapless fallback ----------

    @Test public void gaplessNextFailedMovesOnAndSkipsIfItFailsAgain() {
        queue("One", "Bad", "Three");
        FakeXp f = playPrepared();
        s.prepareGaplessNext();
        assertNotNull(f.next);
        assertEquals(1, s.nextIndex);
        s.onNextFailed(f);
        assertEquals(1, PlayerService.PS.index());
        assertNotSame(f, s.mp);
        PlayerService.Track bad = s.current();
        assertSame(bad, s.skipIfBroken);
        s.onError(s.last(), null);               // its normal try fails too
        idle();
        assertEquals("skipped past the broken song", 2, PlayerService.PS.index());
    }

    @Test public void gaplessNextFailedWithStopAfterThisSongStops() {
        queue("One", "Two");
        FakeXp f = playPrepared();
        s.prepareGaplessNext();
        PlayerSettings.sleepEndOfSong = true;
        s.onNextFailed(f);
        assertFalse(PlayerSettings.sleepEndOfSong);
        assertNull(s.mp);
        assertFalse(s.isPlaying());
    }

    // ---------- sleep timer ----------

    @Test public void sleepTimerDucksThenStops() {
        queue("One");
        FakeXp f = playPrepared();
        PlayerSettings.sleepAt = System.currentTimeMillis() + 10_000;   // within the 20 s fade
        s.abLoop.run();
        assertTrue(s.sleepDucked);
        assertTrue(f.vol < 1f);
        PlayerSettings.sleepAt = System.currentTimeMillis() - 1;
        s.abLoop.run();
        assertEquals(0, PlayerSettings.sleepAt);
        assertFalse(s.isPlaying());
        assertEquals(1f, f.vol, 0.001f);
    }

    // ---------- podcast resume ----------

    @Test public void podcastResumesAtSavedSpotAndSavesWhereItStopped() {
        PlayerService.Track ep = t("Episode 7");
        ep.source = "Podcast"; ep.album = "Show";
        List<PlayerService.Track> q = new ArrayList<>();
        q.add(ep); q.add(t("Other"));
        PlayerService.PS.setQueue(q); PlayerService.PS.setIndex(0);
        c.getSharedPreferences("podpos", Context.MODE_PRIVATE).edit().putInt(ep.uri, 754_000).commit();
        FakeXp f = playPrepared(3_600_000);
        assertEquals(754_000, f.seekedTo);
        f.pos = 1_200_000;
        s.next(true);                            // leaving the episode saves the spot
        assertEquals(1_200_000, c.getSharedPreferences("podpos", Context.MODE_PRIVATE).getInt(ep.uri, 0));
    }

    @Test public void podcastNearTheEndIsForgotten() {
        PlayerService.Track ep = t("Episode 8");
        ep.source = "Podcast";
        List<PlayerService.Track> q = new ArrayList<>();
        q.add(ep); q.add(t("Other"));
        PlayerService.PS.setQueue(q); PlayerService.PS.setIndex(0);
        c.getSharedPreferences("podpos", Context.MODE_PRIVATE).edit().putInt(ep.uri, 500_000).commit();
        FakeXp f = playPrepared();
        f.pos = f.dur - 10_000;
        s.next(true);
        assertFalse(c.getSharedPreferences("podpos", Context.MODE_PRIVATE).contains(ep.uri));
    }
}
