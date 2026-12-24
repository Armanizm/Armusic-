package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

/** v19.1 the background-safe library copy. */
public class LibrarySnapshotTest {
    static List<PlayerService.Track> lib(int n) {
        List<PlayerService.Track> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(new PlayerService.Track("s" + i, "", "content://m/" + i, false));
        return l;
    }

    @Test public void emptyUntilPublishedThenACopy() {
        LibrarySnapshot s = new LibrarySnapshot();
        assertEquals(0, s.size());
        List<PlayerService.Track> src = lib(3);
        s.publish(src);
        src.clear();                                  // the main thread refilling its own list doesn't touch it
        assertEquals(3, s.get().size());
        s.publish(null);
        assertEquals(0, s.size());
    }

    @Test public void readOnly() {
        LibrarySnapshot s = new LibrarySnapshot();
        s.publish(lib(2));
        try { s.get().add(null); fail(); } catch (UnsupportedOperationException expected) { }
    }

    @Test public void readersSeeWholeListsWhileItIsReplaced() throws Exception {
        final LibrarySnapshot s = new LibrarySnapshot();
        s.publish(lib(500));
        final AtomicReference<Throwable> err = new AtomicReference<>();
        Thread r = new Thread(() -> {
            try {
                for (int k = 0; k < 2000; k++) {
                    int n = 0;
                    List<PlayerService.Track> l = s.get();
                    for (PlayerService.Track t : l) if (t != null) n++;
                    if (n != 500 && n != 1000) throw new AssertionError("half list: " + n);
                }
            } catch (Throwable t) { err.set(t); }
        });
        r.start();
        for (int k = 0; k < 200; k++) s.publish(lib(k % 2 == 0 ? 1000 : 500));
        r.join(20000);
        assertTrue(String.valueOf(err.get()), err.get() == null);
    }
}
