package com.arman.musicplayer;

import static org.junit.Assert.*;
import org.junit.After;
import org.junit.Test;

/** v24.1: the Persian dictionary now loads from fa.tsv; everything that was in code must still be there. */
public class TrTsvTest {
    @After public void off() { Tr.on = false; }
    @Test public void everythingLoaded() {
        assertTrue(Tr.fa().size() >= 1306);
        assertTrue(Tr.PRE.size() >= 47);
        assertTrue(Tr.TPL.size() >= 38);
        assertEquals("اکولایزر ۱۰ باند", Tr.fa().get("10-band equalizer"));
        assertEquals("ظاهر", Tr.fa().get("Appearance"));
        assertEquals("آهنگ", Tr.fa().get("songs"));
    }
    @Test public void translatesExactPrefixAndTemplate() {
        Tr.on = true;
        assertEquals("درباره", Tr.t("About"));
        assertEquals("آلبوم: X", Tr.t("Album: X"));
        assertEquals("میکس با Hayedeh", Tr.t("Mix with Hayedeh"));
        assertEquals("Unknown words stay", Tr.t("Unknown words stay"));
    }
    @Test public void escapes() {
        assertEquals("a\tb\nc\\d", Tr.un("a\\tb\\nc\\\\d"));
        assertEquals("plain", Tr.un("plain"));
    }
}
