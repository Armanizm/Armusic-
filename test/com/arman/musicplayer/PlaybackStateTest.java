package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/** v18.2: the single owner of queue, index, position, shuffle and repeat. */
public class PlaybackStateTest {
    final PlaybackState s = PlaybackState.get();

    @After public void reset() {
        s.setQueue(new ArrayList<>()); s.setIndex(-1); s.setResumePos(0); s.setShuffle(false); s.setRepeatMode(0);
    }

    static PlayerService.Track tr(String u) { return new PlayerService.Track("T" + u, "", u, false); }
    static List<PlayerService.Track> q(String... u) { List<PlayerService.Track> l = new ArrayList<>(); for (String x : u) l.add(tr(x)); return l; }

    @Test public void defaultsMatchOldStaticFields() {
        PlaybackState f = new PlaybackState();
        assertTrue(f.queue().isEmpty()); assertEquals(-1, f.index()); assertEquals(0, f.resumePos());
        assertFalse(f.shuffle()); assertEquals(0, f.repeatMode()); assertNull(f.current());
    }

    @Test public void currentIsNullOutsideTheQueue() {
        s.setQueue(q("a", "b"));
        s.setIndex(-1); assertNull(s.current());
        s.setIndex(2); assertNull(s.current());
        s.setIndex(1); assertEquals("b", s.current().uri);
    }

    @Test public void nextAndPreviousWrap() {
        s.setQueue(q("a", "b", "c"));
        s.setIndex(2); assertEquals(0, s.nextInOrder());
        s.setIndex(0); assertEquals(2, s.previous()); assertEquals(1, s.nextInOrder());
        s.setQueue(q("solo")); s.setIndex(0); assertEquals(0, s.nextInOrder()); assertEquals(0, s.previous());
    }

    @Test public void shuffleAndRepeatToggleLikeTheButtons() {
        s.setShuffle(!s.shuffle()); assertTrue(s.shuffle());
        s.setShuffle(!s.shuffle()); assertFalse(s.shuffle());
        s.setRepeatMode(1 - s.repeatMode()); assertEquals(1, s.repeatMode());
        s.setRepeatMode(1 - s.repeatMode()); assertEquals(0, s.repeatMode());
    }

    @Test public void setQueueKeepsAliasingAndInPlaceEdits() {
        List<PlayerService.Track> l = q("a", "b");
        s.setQueue(l);
        s.queue().add(tr("c"));               // add-to-queue / play-next edit the live list in place
        assertEquals(3, l.size());            // same as the old field, which held the given list itself
        s.queue().add(1, tr("x"));
        assertEquals(Arrays.asList("a", "x", "b", "c"), uris(s.queue()));
    }

    @Test public void snapshotIsACopy() {
        s.setQueue(q("a", "b"));
        List<PlayerService.Track> snap = s.snapshot();
        s.queue().remove(0);
        assertEquals(2, snap.size()); assertEquals(1, s.queue().size());
    }

    @Test public void snapshotIsSafeWhileAnotherThreadEdits() throws Exception {
        s.setQueue(q());
        AtomicReference<Throwable> err = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Thread reader = new Thread(() -> {
            try { for (int i = 0; i < 2000; i++) for (PlayerService.Track t : s.snapshot()) assertNotNull(t); }
            catch (Throwable t) { err.set(t); } finally { done.countDown(); }
        });
        reader.start();
        for (int i = 0; i < 2000; i++) { s.queue().add(tr("" + i)); if (i % 3 == 0) s.queue().remove(0); }
        done.await();
        assertNull(err.get());
    }

    static List<String> uris(List<PlayerService.Track> l) { List<String> o = new ArrayList<>(); for (PlayerService.Track t : l) o.add(t.uri); return o; }
}
