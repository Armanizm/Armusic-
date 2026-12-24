package com.arman.musicplayer;

import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.SimpleBasePlayer;
import androidx.media3.common.util.UnstableApi;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.ArrayList;
import java.util.List;

/**
 * v17.8: the Media3 {@link Player} the media session talks to. It does not play audio itself: it mirrors
 * PlayerService (its own queue, crossfade, gapless, MediaPlayer fallback stay exactly as they were) and turns
 * session commands (notification, lock screen, Bluetooth/headset buttons, Android Auto, voice search) into the
 * same PlayerService calls the old platform MediaSession callback made.
 *
 * The session sees a 3-slot playlist (previous, current, next) so "next"/"previous" are always offered; the real
 * queue stays in PlayerService and is not published (no COMMAND_GET_TIMELINE), as before.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)   // Media3 session + SimpleBasePlayer are marked unstable
public class SessionPlayer extends SimpleBasePlayer {

    /** What the session needs from the real player. PlayerService in the app, a fake in tests. */
    public interface Target {
        /** Current song or null. */
        @Nullable PlayerService.Track track();
        boolean alive();        // PlayerService running
        boolean playing();
        boolean preparing();    // a song is loading
        long positionMs();
        long durationMs();
        float speed();
        @Nullable String nowOnAir(PlayerService.Track t);   // radio song title (ICY) or null
        @Nullable byte[] art(PlayerService.Track t);        // JPEG/PNG bytes of the current cover or null
        void play();            // play / resume / restore / random song, like the old onPlay
        void pause();
        void next();
        void prev();
        void stop();
        void seek(long ms);
        void playFromId(String mediaId);
        void playFromSearch(String query);
    }

    static final Object UID_PREV = "armusic:prev", UID_NEXT = "armusic:next";
    static final long PLAY_REQUEST_GUARD_MS = 2000;

    final Target t;
    /** uptime of the last play-from-id/search: the session's follow-up "play" must not toggle the new song off. */
    long startedAt = -PLAY_REQUEST_GUARD_MS * 10;

    public SessionPlayer(Looper looper, Target target) {
        super(looper);
        t = target;
    }

    /** Re-read PlayerService. Must run on the main thread (SessionHolder.invalidate posts there). */
    public void refresh() { invalidateState(); }

    @Override protected State getState() {
        PlayerService.Track tr = t.track();
        boolean live = tr != null && tr.live;
        boolean alive = t.alive() && tr != null;
        boolean playing = alive && t.playing();
        boolean preparing = alive && !playing && t.preparing();

        Commands.Builder cmds = new Commands.Builder().addAll(
                COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP,
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SET_MEDIA_ITEM, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_METADATA);
        if (alive && !live) cmds.add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM);

        // v18.1: nothing loaded = empty playlist, so a "play" from Bluetooth/car/system UI makes Media3 ask
        // MediaSession.Callback.onPlaybackResumption (SessionHolder) for the saved song instead of doing nothing.
        if (tr == null) {
            return new State.Builder()
                    .setAvailableCommands(cmds.build())
                    .setPlaylist(new ArrayList<>())
                    .setPlaybackState(STATE_IDLE)
                    .setPlayWhenReady(false, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    .build();
        }
        List<MediaItemData> list = new ArrayList<>(3);
        list.add(new MediaItemData.Builder(UID_PREV).setMediaItem(new MediaItem.Builder().setMediaId("prev").build()).build());
        list.add(current(tr, live, alive));
        list.add(new MediaItemData.Builder(UID_NEXT).setMediaItem(new MediaItem.Builder().setMediaId("next").build()).build());

        return new State.Builder()
                .setAvailableCommands(cmds.build())
                .setPlaylist(list)
                .setCurrentMediaItemIndex(1)
                .setPlaybackState(!alive ? STATE_IDLE : preparing ? STATE_BUFFERING : STATE_READY)
                .setPlayWhenReady(playing || preparing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackParameters(new PlaybackParameters(Math.max(0.1f, t.speed())))
                .setContentPositionMs(() -> (alive && !live) ? Math.max(0, t.positionMs()) : 0)
                .build();
    }

    MediaItemData current(@Nullable PlayerService.Track tr, boolean live, boolean alive) {
        if (tr == null) {
            return new MediaItemData.Builder("armusic:none")
                    .setMediaItem(new MediaItem.Builder().setMediaId("none").build())
                    .setMediaMetadata(new MediaMetadata.Builder().setTitle("Armusic").build()).build();
        }
        String icy = live ? t.nowOnAir(tr) : null;
        String artist = icy != null ? icy : (tr.artist == null || tr.artist.isEmpty()) ? tr.subtitle : tr.artist;
        MediaMetadata.Builder m = new MediaMetadata.Builder()
                .setTitle(tr.title)
                .setArtist(artist)
                .setAlbumTitle(icy != null ? tr.title : tr.album == null ? "" : tr.album)
                .setIsPlayable(true).setIsBrowsable(false);
        if (icy != null) m.setSubtitle(icy);
        byte[] art = t.art(tr);
        if (art != null) m.setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER);
        long dur = alive && !live ? t.durationMs() : 0;
        String id = tr.uri == null ? "" : tr.uri;
        return new MediaItemData.Builder("armusic:" + id)
                .setMediaItem(new MediaItem.Builder().setMediaId(id).build())
                .setMediaMetadata(m.build())
                .setIsSeekable(alive && !live)
                .setIsDynamic(live)
                .setDurationUs(dur > 0 ? dur * 1000 : C.TIME_UNSET)
                .build();
    }

    @Override protected ListenableFuture<?> handleSetPlayWhenReady(boolean play) {
        if (play) {
            boolean busy = t.alive() && (t.playing() || t.preparing());
            boolean justStarted = SystemClock.uptimeMillis() - startedAt < PLAY_REQUEST_GUARD_MS;
            if (!busy && !justStarted) t.play();
        } else if (t.alive()) {
            t.pause();
        }
        return Futures.immediateVoidFuture();
    }

    @Override protected ListenableFuture<?> handlePrepare() { return Futures.immediateVoidFuture(); }

    @Override protected ListenableFuture<?> handleStop() {
        if (t.alive()) t.stop();
        return Futures.immediateVoidFuture();
    }

    @Override protected ListenableFuture<?> handleRelease() { return Futures.immediateVoidFuture(); }

    @Override protected ListenableFuture<?> handleSeek(int mediaItemIndex, long positionMs, int seekCommand) {
        switch (seekCommand) {
            case COMMAND_SEEK_TO_NEXT: case COMMAND_SEEK_TO_NEXT_MEDIA_ITEM: t.next(); break;
            case COMMAND_SEEK_TO_PREVIOUS: case COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM: t.prev(); break;   // PlayerService decides restart vs previous
            default:
                if (mediaItemIndex > 1) t.next();
                else if (mediaItemIndex == 0) t.prev();
                else if (positionMs != C.TIME_UNSET && t.alive()) t.seek(positionMs);
        }
        return Futures.immediateVoidFuture();
    }

    /** Android Auto / voice: play-from-media-id and play-from-search arrive here as one MediaItem. */
    @Override protected ListenableFuture<?> handleSetMediaItems(List<MediaItem> items, int startIndex, long startPositionMs) {
        if (items.isEmpty()) return Futures.immediateVoidFuture();
        MediaItem it = items.get(0);
        String query = it.requestMetadata.searchQuery;
        String id = it.mediaId;
        startedAt = SystemClock.uptimeMillis();
        if (Resumption.RESUME_ID.equals(id)) { t.play(); return Futures.immediateVoidFuture(); }   // v18.1 playback resumption
        if (query != null) t.playFromSearch(query);
        else if (id != null && !id.isEmpty()) t.playFromId(id);
        else t.playFromSearch("");
        return Futures.immediateVoidFuture();
    }
}
