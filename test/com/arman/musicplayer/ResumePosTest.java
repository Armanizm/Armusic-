package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v23.2: the small tick file wins only for the same song. */
public class ResumePosTest {
    @Test public void sameSongUsesTick() { assertEquals(91000, ResumePos.pick("a", 40000, "a", 91000, true)); }
    @Test public void otherSongUsesUi() { assertEquals(40000, ResumePos.pick("a", 40000, "b", 91000, true)); }
    @Test public void noTickUsesUi() { assertEquals(40000, ResumePos.pick("a", 40000, null, 0, false)); }
    @Test public void neverNegative() { assertEquals(0, ResumePos.pick("a", -5, "a", -9, true)); }
}
