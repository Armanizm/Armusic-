package com.arman.musicplayer;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v18.2 The one place background threads come from.
 * io(): a bounded pool (4 threads, normal priority, idle threads time out) for short one-shot jobs
 * (art decode, a download, a catalogue page, a recognition). Jobs run in the order they were sent.
 * newThread(): a dedicated named thread for long loops and work that is joined or tuned (sound generator,
 * stream-title polling, audio scans); it keeps the old new Thread(...) semantics (creator's priority and
 * daemon flag) so behaviour is unchanged. main(): the main-thread handler.
 * bg(): the v11.0 UI work pool (6 threads, just below normal priority), formerly AppExecutors.bg().
 * newScreenPool(): the v10.0 per-screen pool (6 threads) MainActivity shuts down in onDestroy, formerly newNet().
 * v20.2: all three pools are created here; their sizes, priorities and drop rules are unchanged.
 */
final class AppExecutors {
    private AppExecutors() {}

    static final int IO_THREADS = 4;
    private static final AtomicInteger ioN = new AtomicInteger();
    private static volatile ThreadPoolExecutor io;
    private static volatile Handler main;

    static ThreadPoolExecutor io() {
        ThreadPoolExecutor e = io;
        if (e == null) synchronized (AppExecutors.class) {
            if (io == null) {
                ThreadPoolExecutor x = new ThreadPoolExecutor(IO_THREADS, IO_THREADS, 30, TimeUnit.SECONDS,
                        new LinkedBlockingQueue<Runnable>(), r -> {
                            Thread t = new Thread(r, "armusic-io-" + ioN.incrementAndGet());
                            t.setPriority(Thread.NORM_PRIORITY);
                            t.setDaemon(false);
                            return t;
                        }) {
                    @Override protected void afterExecute(Runnable r, Throwable t) { if (t != null) AppLog.w("io task", t); }
                };
                x.allowCoreThreadTimeOut(true);
                io = x;
            }
            e = io;
        }
        return e;
    }

    static Handler main() {
        Handler h = main;
        if (h == null) synchronized (AppExecutors.class) { if (main == null) main = new Handler(Looper.getMainLooper()); h = main; }
        return h;
    }

    /** A dedicated, named, not-yet-started thread (same priority/daemon rules as new Thread). */
    static Thread newThread(Runnable r, String name) { return new Thread(r, name); }

    private static final AtomicInteger bgN = new AtomicInteger();
    private static volatile ThreadPoolExecutor bg;

    /** v11.0 (was AppExecutors.bg()): shared UI work pool, lives as long as the app; failures are logged. */
    static ThreadPoolExecutor bg() {
        ThreadPoolExecutor e = bg;
        if (e == null) synchronized (AppExecutors.class) {
            if (bg == null) {
                ThreadPoolExecutor x = new ThreadPoolExecutor(6, 6, 30, TimeUnit.SECONDS,
                        new LinkedBlockingQueue<Runnable>(), r -> {
                            Thread t = new Thread(r, "armusic-bg-" + bgN.incrementAndGet());
                            t.setPriority(Thread.NORM_PRIORITY - 1);
                            return t;
                        }) {
                    @Override protected void afterExecute(Runnable r, Throwable t) { if (t != null) AppLog.w("background task", t); }
                };
                x.allowCoreThreadTimeOut(true);
                bg = x;
            }
            e = bg;
        }
        return e;
    }

    /** v10.0 (was MainActivity.newNet): a pool owned by one screen; work sent after shutdown() is dropped. */
    static ThreadPoolExecutor newScreenPool() {
        ThreadPoolExecutor e = new ThreadPoolExecutor(10, 10, 30, TimeUnit.SECONDS,   // v22.9: 6 -> 10, search runs 9 sources side by side
                new LinkedBlockingQueue<Runnable>(), new ThreadPoolExecutor.DiscardPolicy());
        e.allowCoreThreadTimeOut(true);
        return e;
    }
}
