package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** v23.3: dead stations are hidden a day, capped, and a working network gives a station fewer tries. */
public class DeadStationsTest {
    @Test public void expiredEntriesDropped() {
        Map<String, Long> m = new HashMap<>();
        m.put("old", 0L);
        DeadStations.put(m, "new", DeadStations.HIDE_MS + 1);
        assertFalse(m.containsKey("old"));
        assertTrue(m.containsKey("new"));
    }

    @Test public void capKeepsNewest() {
        Map<String, Long> m = new HashMap<>();
        for (int i = 0; i <= DeadStations.CAP; i++) DeadStations.put(m, "s" + i, 1000L + i);
        assertEquals(DeadStations.CAP, m.size());
        assertFalse(m.containsKey("s0"));
        assertTrue(m.containsKey("s" + DeadStations.CAP));
    }

    @Test public void onlineStationGivesUpSooner() {
        assertTrue(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://x", true, 2, true));
        assertFalse(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://x", true, 3, true));
        assertTrue(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://x", true, 3, false));   // offline: keep waiting
        assertTrue(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://x", false, 3, true));   // songs unchanged
    }

    @Test public void goneOnlyWhenOnlineAndLive() {
        assertTrue(NetRecover.stationGone(NetRecover.IO_FILE_NOT_FOUND, true, true));
        assertFalse(NetRecover.stationGone(NetRecover.IO_FILE_NOT_FOUND, true, false));
        assertFalse(NetRecover.stationGone(NetRecover.IO_FILE_NOT_FOUND, false, true));
        assertFalse(NetRecover.stationGone(NetRecover.IO_CONN_FAILED, true, true));
    }
}
