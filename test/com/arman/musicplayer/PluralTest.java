package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

/** v18.3: count words, "1 song" / "5 songs" in English; Persian uses the one noun form. */
public class PluralTest {
    @After public void off() { Tr.on = false; }

    @Test public void englishOneAndOther() {
        Tr.on = false;
        assertEquals("1 song", Tr.count(1, "song", "songs"));
        assertEquals("0 songs", Tr.count(0, "song", "songs"));
        assertEquals("12 songs", Tr.count(12, "song", "songs"));
    }

    @Test public void persianUsesSingularNoun() {
        Tr.on = true;
        assertEquals("۱ آهنگ", Tr.count(1, "song", "songs"));
        assertEquals("۱۲ آهنگ", Tr.count(12, "song", "songs"));
        assertEquals("unknown words stay as given (digits still Persian)", "۳ widgets", Tr.count(3, "widget", "widgets"));
    }
}
