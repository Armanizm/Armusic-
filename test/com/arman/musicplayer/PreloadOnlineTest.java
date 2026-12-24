package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v22.9: which online songs are pre-loaded so the next one starts with no wait. */
public class PreloadOnlineTest {
    @Test public void fullOnlineSongsArePreloaded() {
        assertTrue(PlayFormats.canPreloadOnline("https://api.audius.co/v1/tracks/x/stream", "Audius", false));
        assertTrue(PlayFormats.canPreloadOnline("https://prod-1.storage.jamendo.com/?trackid=1", "Jamendo", false));
        assertTrue(PlayFormats.canPreloadOnline("http://archive.org/download/a/b.mp3", "Archive", false));
    }

    @Test public void notRadioPodcastsPreviewsOrHls() {
        assertFalse(PlayFormats.canPreloadOnline("https://radio.example/live", "Radio", true));
        assertFalse(PlayFormats.canPreloadOnline("https://feed/ep.mp3", "Podcast", false));
        assertFalse(PlayFormats.canPreloadOnline("https://a/ch1.mp3", "Audiobook", false));
        assertFalse(PlayFormats.canPreloadOnline("deezer:12345", "Deezer", false));
        assertFalse(PlayFormats.canPreloadOnline("https://x/master.M3U8", "Audius", false));
        assertFalse(PlayFormats.canPreloadOnline("content://media/1", null, false));
        assertFalse(PlayFormats.canPreloadOnline(null, null, false));
    }
}
