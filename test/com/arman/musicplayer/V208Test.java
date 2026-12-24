package com.arman.musicplayer;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

/** v20.8: radio-browser mirrors, waveform progress. */
public class V208Test {
    @Test public void radioTriesMainThenMirrors() {
        List<String> t = Net.radioTries("https://de1.api.radio-browser.info/json/stats", null);
        assertEquals(3, t.size());
        assertEquals("https://de1.api.radio-browser.info/json/stats", t.get(0));
        assertEquals("https://de2.api.radio-browser.info/json/stats", t.get(1));
        assertEquals("https://fi1.api.radio-browser.info/json/stats", t.get(2));
    }

    @Test public void radioTriesLastGoodFirstNoDuplicates() {
        List<String> t = Net.radioTries("https://de1.api.radio-browser.info/json/stations/bytag/jazz", "https://fi1.api.radio-browser.info");
        assertEquals(3, t.size());
        assertEquals("https://fi1.api.radio-browser.info/json/stations/bytag/jazz", t.get(0));
        assertEquals("https://de1.api.radio-browser.info/json/stations/bytag/jazz", t.get(1));
        assertTrue(Net.isRadioBrowser("https://de1.api.radio-browser.info/json/stats"));
        assertFalse(Net.isRadioBrowser("https://api.audius.co/v1/tracks"));
    }

    @Test public void waveformPlayedBars() {
        assertFalse(WaveSeekBar.played(0, 56, 0f));
        assertTrue(WaveSeekBar.played(0, 56, 0.01f));
        assertTrue(WaveSeekBar.played(27, 56, 0.5f));
        assertFalse(WaveSeekBar.played(28, 56, 0.5f));
        assertTrue(WaveSeekBar.played(55, 56, 1f));
        assertFalse(WaveSeekBar.played(0, 0, 1f));
    }
}
