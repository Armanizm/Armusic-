package com.arman.musicplayer;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * v27.7: how covers behaved this session, for App health. Counts only, no pictures or names.
 * instant = from memory, late = after the placeholder, slow = later than half a second, stale = loaded for a row
 * that had moved on, kept = a rebind that kept the picture instead of blinking.
 */
final class CoverStats {
    private CoverStats() {}
    static final long SLOW_MS = 500;
    static final AtomicInteger asked = new AtomicInteger(), instant = new AtomicInteger(), late = new AtomicInteger(),
            slow = new AtomicInteger(), stale = new AtomicInteger(), kept = new AtomicInteger();
    static final AtomicLong worstMs = new AtomicLong(), lateMsTotal = new AtomicLong();

    static void asked() { asked.incrementAndGet(); }
    static void instant() { instant.incrementAndGet(); }
    static void stale() { stale.incrementAndGet(); }
    static void keptOnRebind() { kept.incrementAndGet(); }
    static void late(long ms) {
        late.incrementAndGet(); lateMsTotal.addAndGet(Math.max(0, ms));
        if (ms > SLOW_MS) slow.incrementAndGet();
        long w; do { w = worstMs.get(); } while (ms > w && !worstMs.compareAndSet(w, ms));
    }

    /** Share shown straight from memory, 0..100; -1 before any cover was asked. Pure. */
    static int instantPct(int asked, int instant) { return asked <= 0 ? -1 : Math.min(100, Math.round(instant * 100f / asked)); }
    /** Average wait of the late ones in ms, 0 when none. Pure. */
    static long avgLate(long totalMs, int lateCount) { return lateCount <= 0 ? 0 : totalMs / lateCount; }

    static void reset() {
        for (AtomicInteger a : new AtomicInteger[]{asked, instant, late, slow, stale, kept}) a.set(0);
        worstMs.set(0); lateMsTotal.set(0);
    }
}
