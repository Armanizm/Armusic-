package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * v20.2 "Structure": the library state that used to sit as loose fields on MainActivity.
 * <ul>
 *   <li>{@link #allLocal}, {@link #albums}, {@link #artists}, {@link #folders}, {@link #playlists}, {@link #favs}:
 *   main-thread lists, the same objects as before (MainActivity no longer declares them).</li>
 *   <li>{@link #localSnap}: the read-only copy background threads use (v19.1).</li>
 * </ul>
 * {@link #setLocal} replaces the song list and publishes the background copy in one call, so the two can no longer
 * drift apart when a future change forgets one of them. Main thread only, except {@link #snapshot()}.
 */
final class LibraryState {
    final List<PlayerService.Track> allLocal = new ArrayList<>();
    /** v19.1: the same library as a read-only copy for background threads (allLocal is main-thread only). */
    final LibrarySnapshot localSnap = new LibrarySnapshot();
    final List<MainActivity.Album> albums = new ArrayList<>();
    final List<MainActivity.Album> artists = new ArrayList<>();
    final List<MainActivity.Album> folders = new ArrayList<>();
    final List<MainActivity.Album> playlists = new ArrayList<>();
    final List<PlayerService.Track> favs = new ArrayList<>();

    /** Main thread: the scan finished; replace the song list and publish the background copy. */
    void setLocal(List<PlayerService.Track> list) {
        allLocal.clear();
        if (list != null) allLocal.addAll(list);
        localSnap.publish(allLocal);
    }

    /** Main thread: a full scan finished; songs + background copy + album/artist/folder groups together. */
    void setScan(List<PlayerService.Track> list, AlbumModel.Lib grouped) {
        setLocal(list);
        replace(albums, grouped == null ? null : grouped.albums);
        replace(artists, grouped == null ? null : grouped.artists);
        replace(folders, grouped == null ? null : grouped.folders);
    }

    private static <T> void replace(List<T> into, List<? extends T> from) {
        into.clear();
        if (from != null) into.addAll(from);
    }

    /** Any thread: the newest published library (unmodifiable). */
    List<PlayerService.Track> snapshot() { return localSnap.get(); }
}
