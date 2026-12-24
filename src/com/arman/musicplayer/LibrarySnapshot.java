package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * v19.1 A read-only copy of the local library (MainActivity.allLocal) that background threads may read.
 * allLocal itself is a plain ArrayList the main thread clears and refills on every rescan, so iterating it from
 * bgPool/io could see it half-filled or throw ConcurrentModificationException. The main thread publishes a new
 * unmodifiable copy here whenever it replaces allLocal; readers get the whole old list or the whole new one.
 */
final class LibrarySnapshot {
    private volatile List<PlayerService.Track> songs = Collections.emptyList();

    /** Main thread: publish the library that was just loaded. */
    void publish(List<PlayerService.Track> list) {
        songs = Collections.unmodifiableList(new ArrayList<>(list == null ? Collections.<PlayerService.Track>emptyList() : list));
    }

    /** Any thread: the newest published library (unmodifiable; never changes after it is returned). */
    List<PlayerService.Track> get() { return songs; }

    int size() { return songs.size(); }
}
