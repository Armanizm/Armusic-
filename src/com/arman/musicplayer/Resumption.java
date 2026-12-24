package com.arman.musicplayer;

import android.content.SharedPreferences;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import java.util.List;

/**
 * v18.1: what a Bluetooth/car "play" (or the system's resume card) restarts after the app was killed: the last
 * queue, song and position PlayerService.saveState() wrote to the "ui" prefs. Same rules as PlayerService.restore():
 * nothing when "resume" is off or the save is broken, position 0 for live radio. Pure (prefs in, value out).
 */
final class Resumption {
    private Resumption() {}

    /** Media id the session hands back to SessionPlayer: "restore the saved queue", not a library id. */
    static final String RESUME_ID = "armusic:resume";

    static final class Saved {
        final List<PlayerService.Track> queue; final int index; final int positionMs;
        Saved(List<PlayerService.Track> q, int i, int pos) { queue = q; index = i; positionMs = pos; }
        PlayerService.Track track() { return queue.get(index); }
    }

    @Nullable static Saved load(SharedPreferences p) { return load(p, null); }

    /** v23.2: pos is the small "respos" file with the latest tick; null reads "ui" alone. */
    @Nullable static Saved load(SharedPreferences p, @Nullable SharedPreferences pos) {
        if (p == null || !p.getBoolean("resume", true)) return null;
        List<PlayerService.Track> q = PlayerService.tracksFromJson(p.getString("resQueue", "[]"));
        int i = p.getInt("resIndex", -1);
        if (q.isEmpty() || i < 0 || i >= q.size()) return null;
        PlayerService.Track t = q.get(i);
        if (t == null || t.uri == null) return null;
        return new Saved(q, i, t.live ? 0 : ResumePos.read(p, pos, t.uri));
    }

    /** One MediaItem for MediaSession.Callback.onPlaybackResumption: the saved song's title/artist under RESUME_ID. */
    static MediaItem item(Saved s) {
        PlayerService.Track t = s.track();
        String artist = (t.artist == null || t.artist.isEmpty()) ? t.subtitle : t.artist;
        return new MediaItem.Builder().setMediaId(RESUME_ID)
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(t.title).setArtist(artist)
                        .setAlbumTitle(t.album).setIsPlayable(true).setIsBrowsable(false).build())
                .build();
    }
}
