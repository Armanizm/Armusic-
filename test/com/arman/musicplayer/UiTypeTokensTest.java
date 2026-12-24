package com.arman.musicplayer;

import static org.junit.Assert.*;
import org.junit.Test;

/** v17.3: type scale, spacing grid and icon tokens. */
public class UiTypeTokensTest {
    @Test public void textStepsAscendAndMatchDesign() {
        float[] s = Ui.TEXT_STEPS;
        assertEquals(7, s.length);
        for (int i = 1; i < s.length; i++) assertTrue(s[i - 1] < s[i]);
        assertEquals(11f, Ui.TEXT_CAPTION, 0f);
        assertEquals(14f, Ui.TEXT_BODY, 0f);
        assertEquals(26f, Ui.TEXT_DISPLAY, 0f);
    }
    @Test public void nearestTextStepNeverShrinksOnATie() {
        assertEquals(12.5f, Ui.textStep(12f), 0f);
        assertEquals(12.5f, Ui.textStep(13f), 0f);
        assertEquals(15f, Ui.textStep(15f), 0f);
        assertEquals(17f, Ui.textStep(16f), 0f);
        assertEquals(17f, Ui.textStep(18f), 0f);
        assertEquals(21f, Ui.textStep(20f), 0f);
        assertEquals(21f, Ui.textStep(22f), 0f);
        assertEquals(26f, Ui.textStep(24f), 0f);
        // every literal the app used moves by at most 2 sp
        for (float v : new float[]{10.5f, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 22, 24, 26})
            assertTrue(v + " moved too far", Math.abs(Ui.textStep(v) - v) <= 2f);
    }
    @Test public void spacingGridIsFourDp() {
        int[] t = {Ui.XS, Ui.S, Ui.M, Ui.L, Ui.XL};
        int[] want = {4, 8, 12, 16, 24};
        assertArrayEquals(want, t);
        for (int v : t) assertEquals(0, v % 4);
        assertEquals(0, Ui.grid(0));
        assertEquals(4, Ui.grid(1));
        assertEquals(8, Ui.grid(7));
        assertEquals(8, Ui.grid(9));
        assertEquals(12, Ui.grid(11));
        assertEquals(16, Ui.grid(15));
        assertEquals(20, Ui.grid(18));
        assertEquals(24, Ui.grid(22));
        assertEquals(Ui.S, Ui.ROW_PAD_V);
    }
    @Test public void iconsAndWeights() {
        assertTrue(Ui.ICON_S < Ui.ICON_M && Ui.ICON_M < Ui.ICON_L);
        assertEquals(24, Ui.ICON_M);
        assertTrue(Ui.W_REGULAR < Ui.W_MEDIUM && Ui.W_MEDIUM < Ui.W_BOLD);
        assertEquals("vazir", Fonts.VAZIR);
        assertEquals("fontChoice", Fonts.PREF);
    }
}
