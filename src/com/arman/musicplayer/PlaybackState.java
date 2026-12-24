package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * v18.2 The single owner of the play queue, the current song index, the resume position, shuffle and repeat.
 * Replaces the old public static fields on PlayerService. The queue is a synchronized list, so a background
 * thread can take a safe copy with {@link #snapshot()}; changes to it are made on the main thread.
 * Saved-prefs keys (resQueue/resIndex/resPos) are unchanged; PlayerService still reads and writes them.
 */
final class PlaybackState {
    private static final PlaybackState S = new PlaybackState();
    static PlaybackState get() { return S; }

    private volatile List<PlayerService.Track> queue = wrap(new ArrayList<>());
    private volatile int index = -1;
    private volatile int resumePos = 0;
    private volatile boolean shuffle = false;
    private volatile int repeatMode = 0; // 0 = repeat all, 1 = repeat one

    PlaybackState() {}

    private static List<PlayerService.Track> wrap(List<PlayerService.Track> l) {
        return Collections.synchronizedList(l == null ? new ArrayList<>() : l);
    }

    /** The live queue (main thread). Background threads use {@link #snapshot()}. */
    List<PlayerService.Track> queue() { return queue; }
    /** Takes ownership of the given list (same as the old field assignment). */
    void setQueue(List<PlayerService.Track> q) { queue = wrap(q); }
    /** A copy that is safe to read on any thread. */
    List<PlayerService.Track> snapshot() { List<PlayerService.Track> q = queue; synchronized (q) { return new ArrayList<>(q); } }

    int index() { return index; }
    void setIndex(int i) { index = i; }
    int resumePos() { return resumePos; }
    void setResumePos(int p) { resumePos = p; }
    boolean shuffle() { return shuffle; }
    void setShuffle(boolean s) { shuffle = s; }
    int repeatMode() { return repeatMode; }
    void setRepeatMode(int m) { repeatMode = m; }

    /** The current song, or null when the index is outside the queue. */
    PlayerService.Track current() {
        List<PlayerService.Track> q = queue;
        synchronized (q) { int i = index; return i < 0 || i >= q.size() ? null : q.get(i); }
    }
    /** The next index in order, wrapping to the start (needs a non-empty queue). */
    int nextInOrder() { return (index + 1) % queue.size(); }
    /** The previous index, wrapping to the end (needs a non-empty queue). */
    int previous() { return (index - 1 + queue.size()) % queue.size(); }
}
