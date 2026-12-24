package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** v16.6: shuffle, A-B repeat, crossfade timing, sleep timer steps, queue save/restore. */
public class QueueAndTimerLogicTest {

    @After public void reset() { PlaybackState.get().setQueue(new ArrayList<>()); PlaybackState.get().setIndex(-1); }

    static PlayerService.Track tr(String uri, String artist) {
        PlayerService.Track t = new PlayerService.Track("T " + uri, artist, uri, false);
        t.artist = artist;
        return t;
    }

    /** A Random that returns a fixed sequence of picks, then repeats the last one. */
    static Random seq(int... picks) {
        return new Random() {
            int i = 0;
            @Override public int nextInt(int bound) { int v = picks[Math.min(i, picks.length - 1)]; i++; return v % bound; }
        };
    }

    // ---- shuffle

    @Test public void shuffleNeverRepeatsTheCurrentSong() {
        List<PlayerService.Track> q = new ArrayList<>();
        for (int i = 0; i < 7; i++) q.add(tr("u" + i, "Artist " + (i % 3)));
        for (int seed = 0; seed < 200; seed++) {
            int cur = seed % q.size();
            assertNotEquals(cur, PlayerService.pickShuffle(q, cur, new ArrayDeque<>(), new Random(seed)));
        }
    }

    @Test public void shuffleAvoidsTheSameArtist() {
        List<PlayerService.Track> q = Arrays.asList(tr("u0", "Queen"), tr("u1", "queen"), tr("u2", "Queen"), tr("u3", "Abba"));
        assertEquals(3, PlayerService.pickShuffle(q, 0, new ArrayDeque<>(), seq(1, 2, 0, 3)));
    }

    @Test public void shuffleAvoidsRecentlyPlayed() {
        List<PlayerService.Track> q = new ArrayList<>();
        for (int i = 0; i < 8; i++) q.add(tr("u" + i, "A" + i));
        ArrayDeque<String> recent = new ArrayDeque<>(Arrays.asList("u1", "u2"));
        assertEquals(4, PlayerService.pickShuffle(q, 0, recent, seq(1, 2, 4)));
        assertTrue(recent.contains("u0"));   // the current song is remembered
    }

    @Test public void shuffleSameArtistIsOkForUnknownArtist() {
        List<PlayerService.Track> q = Arrays.asList(tr("u0", "Unknown artist"), tr("u1", "Unknown artist"), tr("u2", "x"));
        assertEquals(1, PlayerService.pickShuffle(q, 0, new ArrayDeque<>(), seq(1)));
    }

    @Test public void shuffleWithOnlyOneOtherSongPicksIt() {
        List<PlayerService.Track> q = Arrays.asList(tr("u0", "Same"), tr("u1", "Same"));
        assertEquals(1, PlayerService.pickShuffle(q, 0, new ArrayDeque<>(), new Random(1)));
        assertEquals(0, PlayerService.pickShuffle(q, 1, new ArrayDeque<>(), new Random(1)));
    }

    @Test public void shuffleRecentListIsCapped() {
        List<PlayerService.Track> q = new ArrayList<>();
        for (int i = 0; i < 100; i++) q.add(tr("u" + i, "A" + i));
        ArrayDeque<String> recent = new ArrayDeque<>();
        for (int i = 50; i < 80; i++) recent.add("u" + i);
        PlayerService.pickShuffle(q, 0, recent, new Random(3));
        assertEquals(20, recent.size());
        assertEquals("u0", recent.peekLast());
    }

    // ---- A-B repeat

    @Test public void abCycleSetsALoopsAndClears() {
        assertArrayEquals(new int[]{10_000, -1, 1, -1}, PlayerService.abStep(-1, -1, 10_000));
        assertArrayEquals(new int[]{10_000, 25_000, 2, 10_000}, PlayerService.abStep(10_000, -1, 25_000));
        assertArrayEquals(new int[]{-1, -1, 0, -1}, PlayerService.abStep(10_000, 25_000, 12_000));
    }

    @Test public void abTooShortLoopIsDropped() {
        assertArrayEquals(new int[]{-1, -1, 0, -1}, PlayerService.abStep(10_000, -1, 10_500));
        assertArrayEquals(new int[]{-1, -1, 0, -1}, PlayerService.abStep(10_000, -1, 9_000));   // B before A
        assertEquals(2, PlayerService.abStep(10_000, -1, 10_501)[2]);
    }

    @Test public void abJumpsBackOnlyAtB() {
        assertFalse(PlayerService.abLoopDue(-1, -1, 50_000));
        assertFalse(PlayerService.abLoopDue(10_000, -1, 50_000));
        assertFalse(PlayerService.abLoopDue(10_000, 20_000, 19_999));
        assertTrue(PlayerService.abLoopDue(10_000, 20_000, 20_000));
    }

    // ---- crossfade

    @Test public void crossfadeStartsInTheLastFadeLength() {
        assertFalse(PlayerService.xfadeDue(200_000, 190_000, 6_000));
        assertTrue(PlayerService.xfadeDue(200_000, 194_000, 6_000));
        assertTrue(PlayerService.xfadeDue(200_000, 199_000, 6_000));
        assertFalse(PlayerService.xfadeDue(12_000, 11_000, 6_000));   // too short a song to crossfade
    }

    @Test public void smartFadeLengthFollowsEnergy() {
        assertEquals(6_000, AudioFx.fadeCurve(10_000, 1.0, 0.0));   // loud, driving: 0.6x
        assertEquals(15_000, AudioFx.fadeCurve(10_000, 0.0, 1.0));  // soft, calm: 1.5x
        assertEquals(10_500, AudioFx.fadeCurve(10_000, 0.5, 0.5));
        int prev = Integer.MAX_VALUE;
        for (double e = 0; e <= 1.0001; e += 0.05) { int v = AudioFx.fadeCurve(8_000, e, 0.5); assertTrue(v <= prev); prev = v; }
    }

    // ---- sleep timer

    @Test public void sleepButtonSteps() {
        assertEquals(15, NowPlayingUi.nextSleepMinutes(0));
        assertEquals(30, NowPlayingUi.nextSleepMinutes(14 * 60_000L));
        assertEquals(15, NowPlayingUi.nextSleepMinutes(13 * 60_000L));
        assertEquals(60, NowPlayingUi.nextSleepMinutes(29 * 60_000L + 30_000));
        assertEquals(-1, NowPlayingUi.nextSleepMinutes(59 * 60_000L + 30_000));   // then "stop after this song"
        assertEquals(-1, NowPlayingUi.nextSleepMinutes(90 * 60_000L));
    }

    // ---- queue helpers

    @Test public void queueSaveRestoreKeepsTrackFields() {
        PlayerService.Track t = tr("https://x/1.mp3", "Artist");
        t.subtitle = "Artist • 3:00"; t.art = "https://x/a.jpg"; t.album = "Album"; t.duration = 180_000;
        t.source = "Audius"; t.downloadUrl = "https://x/dl";
        PlayerService.Track live = new PlayerService.Track("Radio", "LIVE", "https://r/s", true);
        String json = PlayerService.tracksToJson(Arrays.asList(t, live)).toString();
        List<PlayerService.Track> back = PlayerService.tracksFromJson(json);
        assertEquals(2, back.size());
        PlayerService.Track r = back.get(0);
        assertEquals(t.title, r.title); assertEquals(t.subtitle, r.subtitle); assertEquals(t.uri, r.uri);
        assertEquals(t.art, r.art); assertEquals("Artist", r.artist); assertEquals("Album", r.album);
        assertEquals(180_000, r.duration); assertEquals("Audius", r.source); assertEquals("https://x/dl", r.downloadUrl);
        assertFalse(r.live);
        assertTrue(back.get(1).live);
        assertNull(back.get(1).art);
        assertNull(back.get(1).downloadUrl);
    }

    @Test public void brokenSavedQueueGivesEmptyList() {
        assertTrue(PlayerService.tracksFromJson("not json").isEmpty());
        assertTrue(PlayerService.tracksFromJson("[]").isEmpty());
    }

    @Test public void sameListComparesUris() {
        List<PlayerService.Track> x = Arrays.asList(tr("a", ""), tr("b", ""));
        assertTrue(PlayerService.sameList(x, Arrays.asList(tr("a", "z"), tr("b", "z"))));
        assertFalse(PlayerService.sameList(x, Arrays.asList(tr("b", ""), tr("a", ""))));
        assertFalse(PlayerService.sameList(x, Arrays.asList(tr("a", ""))));
    }

    @Test public void queueNameFromAlbumArtistOrMix() {
        PlayerService.Track a = tr("1", "Art"), b = tr("2", "Art");
        a.album = "LP"; b.album = "LP";
        assertEquals("LP", PlayerService.queueName(Arrays.asList(a, b)));
        b.album = "Other";
        assertEquals("Art", PlayerService.queueName(Arrays.asList(a, b)));
        b.artist = "Else";
        assertEquals("Mix with T 1", PlayerService.queueName(Arrays.asList(a, b)));
    }
}
