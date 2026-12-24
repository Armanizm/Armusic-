package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v18.9 Volume safety: untagged boost cap, one ceiling for Volume boost + automatic gain, peak-aware limit, cache caps. */
public class VolumeSafetyTest {
    static final double E = 1e-6;

    static Rg.Tags tags(double tg, double tp) { Rg.Tags t = new Rg.Tags(); t.tg = tg; t.tp = tp; return t; }

    @Test public void untaggedSongIsBoostedAtMostTwoDb() {
        assertEquals(2, Rg.gainDb(new Rg.Tags(), false, 0, 6), E);       // measured "quiet" opening: was +6
        assertEquals(2, Rg.gainDb(new Rg.Tags(), false, 0, 3.5), E);
        assertEquals(1.5, Rg.gainDb(new Rg.Tags(), false, 0, 1.5), E);
        assertEquals(2, Rg.gainDb(new Rg.Tags(), false, 6, 0), E);       // pre-amp can't lift it past +2 either
        assertEquals(-6, Rg.gainDb(new Rg.Tags(), false, 0, -6), E);     // turning down stays free
        assertEquals(-3, Rg.gainDb(new Rg.Tags(), false, 3, -6), E);
    }

    @Test public void taggedSongKeepsItsPeakLimit() {
        assertEquals(-20 * Math.log10(0.8), Rg.gainDb(tags(4, 0.8), false, 0, Double.NaN), E);
        assertEquals(5, Rg.gainDb(tags(5, 0.5), false, 0, Double.NaN), E);   // a tagged +5 with room is kept
    }

    @Test public void measuredEstimateCapsUpAtTwoAndDownAtSix() {
        assertEquals(2, AudioFx.estimateDb(-40), E);
        assertEquals(-6, AudioFx.estimateDb(0), E);
        assertEquals((-17 + 19) * 0.7, AudioFx.estimateDb(-19), E);
        assertEquals(0, AudioFx.estimateDb(Double.NaN), E);
    }

    @Test public void boostAndAutoGainShareOneCeiling() {
        assertEquals(0, Rg.totalBoostMb(0, 0, Double.NaN));
        assertEquals(500, Rg.totalBoostMb(300, 200, Double.NaN));
        assertEquals(1000, Rg.totalBoostMb(900, 600, Double.NaN));    // was 1500
        assertEquals(1000, Rg.totalBoostMb(1000, 600, Double.NaN));
        assertEquals(1000, Rg.totalBoostMb(1500, 0, Double.NaN));      // the user's own value is clamped too
        assertEquals(200, Rg.totalBoostMb(-50, 200, Double.NaN));
        assertEquals(300, Rg.totalBoostMb(300, -400, Double.NaN));     // a negative auto part is not a boost
    }

    @Test public void autoPartStaysWithinThePeakHeadroom() {
        double pk = Math.pow(10, -3.0 / 20);   // peak at -3 dBFS: 300 mB of room
        assertEquals(300, Rg.totalBoostMb(0, 500, pk));
        assertEquals(300, Rg.totalBoostMb(200, 500, pk));               // auto only fills the room left
        assertEquals(600, Rg.totalBoostMb(600, 500, pk));               // the user's own boost is still honoured
        assertEquals(0, Rg.totalBoostMb(0, 300, 1.0));                  // full-scale peak: no automatic boost
        assertEquals(100, Rg.totalBoostMb(0, 100, pk));
    }

    @Test public void peakGoesWithTheChosenGain() {
        Rg.Tags t = tags(-3, 0.7); t.ag = -2; t.ap = 0.9;
        assertEquals(0.7, Rg.peakFor(t, false), E);
        assertEquals(0.9, Rg.peakFor(t, true), E);
        assertTrue(Double.isNaN(Rg.peakFor(new Rg.Tags(), false)));
        assertTrue(Double.isNaN(Rg.peakFor(null, true)));
    }

    @Test public void lruDropsTheLeastRecentlyUsed() {
        SongCache.Lru<String, Integer> m = new SongCache.Lru<>(3);
        m.put("a", 1); m.put("b", 2); m.put("c", 3);
        m.get("a");             // a is now the most recent
        m.put("d", 4);
        assertEquals(3, m.size());
        assertFalse(m.containsKey("b"));
        assertTrue(m.containsKey("a"));
    }

    @Test public void songCacheMemoryIsCapped() {
        SongCache.clearMem();
        for (int i = 0; i < SongCache.MEM_CAP * 3; i++) SongCache.put(null, SongCache.RG, "content://s/" + i, "x;x;x;x");
        assertEquals(SongCache.MEM_CAP, SongCache.memSize());
        assertEquals("x;x;x;x", SongCache.get(null, SongCache.RG, "content://s/" + (SongCache.MEM_CAP * 3 - 1)));
        SongCache.clearMem();
    }

    @Test public void songCacheKeepsBothSlots() {
        SongCache.clearMem();
        String u = "content://media/external/audio/media/7";
        assertNull(SongCache.get(null, SongCache.FX, u));
        SongCache.put(null, SongCache.FX, u, "1200,-21.5");
        SongCache.put(null, SongCache.RG, u, "-6.0;0.9;x;x");
        assertEquals("1200,-21.5", SongCache.get(null, SongCache.FX, u));
        assertTrue(SongCache.has(null, SongCache.RG, u));
        SongCache.clearMem();
    }
}
