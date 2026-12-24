package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v22.9: search threads use one short round; the flag never leaks to the next job on that thread. */
public class NetFastTest {
    @Test public void flagOnlyInsideTheJob() {
        final boolean[] seen = {false};
        assertFalse(Net.fastNow());
        Net.fast(() -> seen[0] = Net.fastNow()).run();
        assertTrue(seen[0]);
        assertFalse(Net.fastNow());
    }

    @Test public void flagClearedEvenWhenTheJobThrows() {
        try { Net.fast(() -> { throw new RuntimeException("x"); }).run(); fail(); } catch (RuntimeException expected) { }
        assertFalse(Net.fastNow());
    }

    @Test public void shortTimeouts() {
        assertTrue(Net.FAST_CONNECT_MS <= 6000);
        assertTrue(Net.FAST_READ_MS <= 10000);
    }
}
