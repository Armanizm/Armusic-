package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** v18.2: the shared background layer. */
public class AppExecutorsTest {
    @Test public void ioIsOneBoundedNamedPool() throws Exception {
        assertSame(AppExecutors.io(), AppExecutors.io());
        assertEquals(AppExecutors.IO_THREADS, AppExecutors.io().getMaximumPoolSize());
        AtomicReference<Thread> ran = new AtomicReference<>();
        CountDownLatch l = new CountDownLatch(1);
        AppExecutors.io().execute(() -> { ran.set(Thread.currentThread()); l.countDown(); });
        assertTrue(l.await(5, TimeUnit.SECONDS));
        assertTrue(ran.get().getName().startsWith("armusic-io-"));
        assertEquals(Thread.NORM_PRIORITY, ran.get().getPriority());
        assertFalse(ran.get().isDaemon());
    }

    @Test public void newThreadKeepsOldSemantics() {
        Thread t = AppExecutors.newThread(() -> {}, "x");
        assertEquals("x", t.getName());
        assertEquals(Thread.currentThread().getPriority(), t.getPriority());
        assertEquals(Thread.currentThread().isDaemon(), t.isDaemon());
        assertEquals(Thread.State.NEW, t.getState());
    }
}
