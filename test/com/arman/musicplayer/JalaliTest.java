package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import org.junit.Test;

public class JalaliTest {
    @Test public void knownDates() {
        assertArrayEquals(new int[]{1405, 9, 20}, Jalali.fromGregorian(2026, 12, 11));
        assertArrayEquals(new int[]{1403, 1, 1}, Jalali.fromGregorian(2024, 3, 20));
        assertArrayEquals(new int[]{1405, 1, 1}, Jalali.fromGregorian(2026, 3, 21));
        assertArrayEquals(new int[]{1403, 12, 30}, Jalali.fromGregorian(2025, 3, 20));
        assertArrayEquals(new int[]{1378, 10, 11}, Jalali.fromGregorian(2000, 1, 1));
    }
}
