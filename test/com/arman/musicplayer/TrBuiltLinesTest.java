package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Test;

/** v27.5: lines put together in code (round counter, station search, pitch, breathing) come out fully Persian. */
public class TrBuiltLinesTest {
    @After public void off() { Tr.on = false; }

    static void noEnglishWords(String s, String... banned) {
        for (String b : banned) assertFalse(s + " still has \"" + b + "\"", s.contains(b));
    }

    @Test public void roundCounter() {
        Tr.on = true;
        String s = Tr.t("Round 2 of 4");
        assertEquals("دور ۲ از ۴", s);
    }

    @Test public void stationSearch() {
        Tr.on = true;
        String a = Tr.t("Finding Jazz stations…");
        noEnglishWords(a, "Finding", "stations");
        assertEquals("در حال پیدا کردن ایستگاه‌های جاز…", a);
        String b = Tr.t("12 stations • Jazz");
        noEnglishWords(b, "stations");
        assertTrue(b, b.startsWith("۱۲ "));
    }

    @Test public void pitchAndBreaths() {
        Tr.on = true;
        noEnglishWords(Tr.t("Pitch  +3 semitones"), "Pitch", "semitones");
        assertTrue(Tr.t("Pitch  -2 semitones").contains("-۲"));
        assertEquals("آفرین. ۸ نفس", Tr.t("Nice. 8 breaths"));
    }

    @Test public void wholeLineTemplateBeatsPrefix() {
        Tr.on = true;
        String s = Tr.t("Live Ambient radio • full songs");
        noEnglishWords(s, "radio", "full songs", "Live");
    }

    @Test public void englishUntouched() {
        Tr.on = false;
        assertEquals("Round 2 of 4", Tr.t("Round 2 of 4"));
    }
}
