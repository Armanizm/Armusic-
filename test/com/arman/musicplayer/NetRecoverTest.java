package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v22.8: which playback errors come back by themselves, and how long we wait between tries. */
public class NetRecoverTest {
    @Test public void networkErrorsOnOnlineItemsAreRetried() {
        assertTrue(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://radio.example/stream", true, 0));
        assertTrue(NetRecover.retryable(NetRecover.IO_CONN_TIMEOUT, "http://x/a.mp3", false, 3));
        assertTrue(NetRecover.retryable(NetRecover.TIMEOUT, "https://x/a.mp3", false, 0));
    }

    @Test public void localFilesAndGivingUp() {
        assertFalse(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "content://media/external/audio/1", false, 0));
        assertFalse(NetRecover.retryable(NetRecover.IO_CONN_FAILED, null, true, 0));
        assertFalse(NetRecover.retryable(NetRecover.IO_CONN_FAILED, "https://x", true, NetRecover.MAX_TRIES));
    }

    @Test public void badHttpOnlyForRadio() {
        assertTrue(NetRecover.retryable(NetRecover.IO_BAD_HTTP, "https://radio", true, 0));
        assertFalse(NetRecover.retryable(NetRecover.IO_BAD_HTTP, "https://song.mp3", false, 0));
        assertFalse(NetRecover.retryable(4001, "https://radio", true, 0));   // decoder error: a retry won't help
    }

    @Test public void gapsGrowAndCap() {
        assertEquals(2000, NetRecover.delayMs(0));
        assertEquals(4000, NetRecover.delayMs(1));
        assertEquals(16000, NetRecover.delayMs(3));
        assertEquals(30000, NetRecover.delayMs(4));
        assertEquals(30000, NetRecover.delayMs(9));
    }

    @Test public void codesMatchMedia3() {
        assertEquals(androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, NetRecover.IO_CONN_FAILED);
        assertEquals(androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, NetRecover.IO_CONN_TIMEOUT);
        assertEquals(androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, NetRecover.IO_BAD_HTTP);
        assertEquals(androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED, NetRecover.IO_UNSPECIFIED);
        assertEquals(androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT, NetRecover.TIMEOUT);
    }
}
