package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.PlaybackException;

import org.junit.Test;

/** v16.5: which engine plays a song (ExoPlayer, or the MediaPlayer fallback). */
public class PlayFormatsTest {

    @Test public void extensionOfPathsAndUris() {
        assertEquals("mid", PlayFormats.ext("/storage/emulated/0/Music/song.MID"));
        assertEquals("mp3", PlayFormats.ext("file:///sdcard/a.b/song.mp3"));
        assertEquals("ogg", PlayFormats.ext("https://x.org/a/b.ogg?token=1.2#t=3"));
        assertEquals("", PlayFormats.ext("content://media/external/audio/media/123"));
        assertEquals("", PlayFormats.ext("/sdcard/Music.dir/noext"));
        assertEquals("", PlayFormats.ext("/sdcard/.hidden"));
        assertEquals("", PlayFormats.ext("/sdcard/song."));
        assertEquals("", PlayFormats.ext(null));
        assertEquals("", PlayFormats.ext("/sdcard/a.verylongext"));
    }

    @Test public void midiFamilyGoesToMediaPlayerUpFront() {
        for (String e : new String[]{"mid", "midi", "xmf", "mxmf", "rtttl", "rtx", "ota", "imy", "kar", "rmi", "smf"}) {
            assertTrue(e, PlayFormats.mediaPlayerOnly("/sdcard/Music/x." + e, null));
            assertTrue(e, PlayFormats.mediaPlayerOnly("file:///sdcard/Music/x." + e.toUpperCase(), null));
        }
        // content:// uris have no extension: the file path (MediaStore DATA) decides
        assertTrue(PlayFormats.mediaPlayerOnly("content://media/external/audio/media/9", "/sdcard/Ringtones/tone.mid"));
        assertFalse(PlayFormats.mediaPlayerOnly("content://media/external/audio/media/9", "/sdcard/Music/song.mp3"));
        assertFalse(PlayFormats.mediaPlayerOnly("content://media/external/audio/media/9", null));
    }

    @Test public void ordinaryFormatsStayOnExoPlayer() {
        for (String e : new String[]{"mp3", "m4a", "flac", "ogg", "opus", "wav", "aac", "amr", "3gp", "mka", "wma"})
            assertFalse(e, PlayFormats.mediaPlayerOnly("/sdcard/Music/x." + e, null));
    }

    @Test public void networkNeverFallsBack() {
        assertFalse(PlayFormats.mediaPlayerOnly("https://example.com/song.mid", null));
        assertFalse(PlayFormats.mediaPlayerOnly("http://example.com/x", "/a.mid"));
        assertFalse(PlayFormats.retryWithMediaPlayer("https://example.com/song.mp3",
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED));
        assertFalse(PlayFormats.retryWithMediaPlayer("http://radio/stream", PlaybackException.ERROR_CODE_DECODING_FAILED));
        assertFalse(PlayFormats.retryWithMediaPlayer(null, PlaybackException.ERROR_CODE_DECODING_FAILED));
    }

    @Test public void localReadOrDecodeErrorsRetryWithMediaPlayer() {
        String[] local = {"content://media/external/audio/media/5", "file:///sdcard/a.amr", "/sdcard/a.xyz"};
        int[] retry = {
                PlaybackException.ERROR_CODE_UNSPECIFIED,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED};
        for (String u : local) for (int c : retry) assertTrue(u + " " + c, PlayFormats.retryWithMediaPlayer(u, c));
    }

    @Test public void missingFileOrPermissionIsNotRetried() {
        int[] noRetry = {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED};
        for (int c : noRetry) assertFalse(String.valueOf(c), PlayFormats.retryWithMediaPlayer("/sdcard/a.mp3", c));
    }

    @Test public void gaplessQueueSkipsFallbackFormatsAndStreams() {
        assertTrue(PlayFormats.canQueueGapless("/sdcard/a.flac", null));
        assertTrue(PlayFormats.canQueueGapless("content://media/external/audio/media/1", "/sdcard/a.mp3"));
        assertFalse(PlayFormats.canQueueGapless("/sdcard/a.mid", null));
        assertFalse(PlayFormats.canQueueGapless("content://media/external/audio/media/1", "/sdcard/a.imy"));
        assertFalse(PlayFormats.canQueueGapless("https://x.org/a.mp3", null));
    }
}
