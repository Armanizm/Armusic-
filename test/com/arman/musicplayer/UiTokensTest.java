package com.arman.musicplayer;

import static org.junit.Assert.*;
import org.junit.Test;

public class UiTokensTest {
    @Test public void scaleIsOrdered() {
        assertEquals(8f, Ui.SMALL, 0f);
        assertEquals(14f, Ui.MEDIUM, 0f);
        assertEquals(24f, Ui.LARGE, 0f);
        assertTrue(Ui.SMALL < Ui.MEDIUM && Ui.MEDIUM < Ui.LARGE && Ui.LARGE < Ui.PILL);
    }
    @Test public void rowArtAndCircle() {
        assertEquals(52, Ui.ROW_ART);
        assertEquals(Ui.MEDIUM, Ui.GRID_ART, 0f);
        assertEquals(26f, Ui.circle(Ui.ROW_ART), 0f);
        assertTrue(Ui.PILL >= Ui.circle(400));
    }
}
