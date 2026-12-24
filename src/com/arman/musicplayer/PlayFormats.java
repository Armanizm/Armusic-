package com.arman.musicplayer;

import androidx.media3.common.PlaybackException;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * v16.5: which engine plays a song. ExoPlayer (Media3) plays almost everything, but a few formats only the
 * platform android.media.MediaPlayer can play (MIDI family, ringtone formats). Pure Java, so it is unit-tested.
 *
 * Rules:
 *  - Local files (content:, file:, plain path) with a MediaPlayer-only extension go straight to MediaPlayer.
 *  - Any other local file that ExoPlayer fails to read or decode is retried once with MediaPlayer.
 *  - Network streams never fall back (only the existing HLS retry in Xp applies).
 */
final class PlayFormats {
    private PlayFormats() { }

    /** Formats Android plays only through MediaPlayer (Sonivox MIDI and the ringtone formats it reads). */
    static final Set<String> MEDIAPLAYER_ONLY = new HashSet<>(Arrays.asList(
            "mid", "midi", "kar", "rmi", "smf", "xmf", "mxmf", "rtttl", "rtx", "ota", "imy"));

    /** ExoPlayer errors that mean "could not read or decode this file", worth one try with MediaPlayer. */
    static final Set<Integer> RETRY_CODES = new HashSet<>(Arrays.asList(
            PlaybackException.ERROR_CODE_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED));

    static boolean isLocal(String uri) {
        return uri != null && (uri.startsWith("content:") || uri.startsWith("file:") || uri.startsWith("/"));
    }

    /** Lower-case extension of the last path segment of a path or uri ("" when there is none). */
    static String ext(String s) {
        if (s == null || s.isEmpty()) return "";
        int cut = s.length();
        int q = s.indexOf('?'); if (q >= 0) cut = Math.min(cut, q);
        int h = s.indexOf('#'); if (h >= 0) cut = Math.min(cut, h);
        String p = s.substring(0, cut);
        int slash = p.lastIndexOf('/');
        String name = slash >= 0 ? p.substring(slash + 1) : p;
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        String e = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (e.length() > 5) return "";
        for (int i = 0; i < e.length(); i++) if (!Character.isLetterOrDigit(e.charAt(i))) return "";
        return e;
    }

    /** Decide up front: play this local file with MediaPlayer. [nameHint] = file path/name when the uri has none (content://). */
    static boolean mediaPlayerOnly(String uri, String nameHint) {
        if (!isLocal(uri)) return false;
        return MEDIAPLAYER_ONLY.contains(ext(uri)) || MEDIAPLAYER_ONLY.contains(ext(nameHint));
    }

    /** After an ExoPlayer error: try this source once more with MediaPlayer? */
    static boolean retryWithMediaPlayer(String uri, int errorCode) {
        return isLocal(uri) && RETRY_CODES.contains(errorCode);
    }

    /** Gapless: may this song be queued inside ExoPlayer behind the current one? */
    /** v22.9: online songs worth pre-loading: full streams, not radio, not podcasts/audiobooks (long, resume-at-spot),
     *  not Deezer previews (their link is fetched only when they start) and not HLS playlists. */
    static boolean canPreloadOnline(String uri, String source, boolean live) {
        if (live || uri == null || !(uri.startsWith("https://") || uri.startsWith("http://"))) return false;
        if ("Podcast".equals(source) || "Audiobook".equals(source)) return false;
        return !uri.toLowerCase(java.util.Locale.ROOT).contains(".m3u8");
    }

    static boolean canQueueGapless(String uri, String nameHint) {
        return isLocal(uri) && !mediaPlayerOnly(uri, nameHint);
    }
}
