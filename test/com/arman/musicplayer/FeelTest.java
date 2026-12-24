package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/** v16.9 touch feel: animation level, durations, morph frames, ripple colours on every theme, backup of the two settings. */
public class FeelTest {

    @Test public void levelFollowsSettingAndSystemScale() {
        assertEquals(Feel.OFF, Feel.effective(Feel.OFF, 1f));
        assertEquals(Feel.SUBTLE, Feel.effective(Feel.SUBTLE, 1f));
        assertEquals(Feel.LIVELY, Feel.effective(Feel.LIVELY, 0.5f));
        // the phone's "Remove animations" wins over any setting
        assertEquals(Feel.OFF, Feel.effective(Feel.LIVELY, 0f));
        assertEquals(Feel.OFF, Feel.effective(Feel.SUBTLE, 0f));
        // unknown values fall back to the default (Subtle)
        assertEquals(Feel.SUBTLE, Feel.effective(7, 1f));
        assertEquals(Feel.SUBTLE, Feel.effective(-1, 1f));
        assertEquals(Feel.SUBTLE, Feel.DEFAULT_LEVEL);
    }

    @Test public void durationsPerLevel() {
        assertEquals(0, Feel.pressDownMs(Feel.OFF));
        assertEquals(0, Feel.pressUpMs(Feel.OFF));
        assertFalse(Feel.pressIn(Feel.OFF));
        assertTrue(Feel.pressIn(Feel.SUBTLE));
        // Subtle: quick, ~150-200 ms, no overshoot
        assertTrue(Feel.pressUpMs(Feel.SUBTLE) >= 150 && Feel.pressUpMs(Feel.SUBTLE) <= 200);
        assertEquals(0f, Feel.pressOvershoot(Feel.SUBTLE), 0f);
        assertTrue(Feel.morphMs(Feel.SUBTLE) >= 150 && Feel.morphMs(Feel.SUBTLE) <= 200);
        assertTrue(Feel.popMs(Feel.SUBTLE) >= 150 && Feel.popMs(Feel.SUBTLE) <= 200);
        // Lively keeps the old press spring (120 / 260 ms, overshoot 2.5) and the old play-button bounce
        assertEquals(120, Feel.pressDownMs(Feel.LIVELY));
        assertEquals(260, Feel.pressUpMs(Feel.LIVELY));
        assertEquals(2.5f, Feel.pressOvershoot(Feel.LIVELY), 0f);
        assertTrue(Feel.playBounce(Feel.LIVELY));
        assertFalse(Feel.playBounce(Feel.SUBTLE));
        assertFalse(Feel.playBounce(Feel.OFF));
        assertEquals(0, Feel.morphMs(Feel.OFF));
        assertEquals(0, Feel.popMs(Feel.OFF));
    }

    @Test public void morphStartsOnOldIconAndEndsOnNew() {
        for (int lvl : new int[]{Feel.SUBTLE, Feel.LIVELY}) {
            float[] a = Feel.morphFrame(0f, lvl), z = Feel.morphFrame(1f, lvl);
            assertArrayEquals(new float[]{1f, 1f, 0f}, new float[]{a[0], a[1], a[2]}, 1e-5f);   // old icon, untouched
            assertEquals(0f, a[3], 1e-5f);                                                      // new icon hidden
            assertEquals(0f, z[0], 1e-5f);                                                      // old icon gone
            assertArrayEquals(new float[]{1f, 1f, 0f}, new float[]{z[3], z[4], z[5]}, 1e-5f);   // new icon, upright, full size
            // out of range progress is clamped
            assertArrayEquals(z, Feel.morphFrame(1.4f, lvl), 1e-5f);
            assertArrayEquals(a, Feel.morphFrame(-0.2f, lvl), 1e-5f);
            // mid-way both show a little (cross-fade)
            float[] m = Feel.morphFrame(0.45f, lvl);
            assertTrue(m[0] > 0f && m[3] > 0f);
        }
        assertTrue(Feel.morphAngle(Feel.SUBTLE) < Feel.morphAngle(Feel.LIVELY));
    }

    @Test public void heartPopSubtleNoOvershoot() {
        assertTrue(Feel.popPeak(Feel.SUBTLE) > 1f && Feel.popPeak(Feel.SUBTLE) < 1.25f);
        assertEquals(1f, Feel.popPeak(Feel.OFF), 0f);
    }

    @Test public void colourMaths() {
        assertEquals(0.0, Feel.luminance(0xFF000000), 1e-9);
        assertEquals(1.0, Feel.luminance(0xFFFFFFFF), 1e-9);
        assertEquals(21.0, Feel.contrast(0xFF000000, 0xFFFFFFFF), 1e-6);
        assertEquals(0xFFFFFFFF, Feel.blend(0xFFFFFFFF, 255, 0xFF000000));
        assertEquals(0xFF000000, Feel.blend(0xFFFFFFFF, 0, 0xFF000000));
        assertEquals(0xFF808080, Feel.blend(0xFFFFFFFF, 128, 0xFF000000));
    }

    /** Every one of the 9 themes: the pressed ripple stands out on the page, the cards and the second card colour. */
    @Test public void rippleVisibleOnAllThemes() {
        assertEquals(10, MainActivity.THEMES.length);   // v17.4: + Wallpaper (its placeholder row; real colours are checked in ThemeContrastTest)
        for (Object[] t : MainActivity.THEMES) {
            int accent = (int) t[1], bg = (int) t[3], card = (int) t[4], card2 = (int) t[5], txt = (int) t[6], onAcc = (int) t[8];
            for (int surface : new int[]{bg, card, card2}) {
                int rc = Feel.rippleColor(accent, surface, txt);
                int alpha = rc >>> 24;
                assertTrue(t[0] + " alpha " + alpha, alpha >= 0x33 && alpha <= 0x80);
                double c = Feel.contrast(Feel.blend(rc | 0xFF000000, alpha, surface | 0xFF000000), surface | 0xFF000000);
                assertTrue(t[0] + " on " + Integer.toHexString(surface) + " contrast " + c, c >= Feel.MIN_PRESSED_CONTRAST);
            }
            // accent-filled buttons (play, active chips) ripple in the on-accent colour
            int ra = Feel.rippleColor(onAcc, accent, onAcc);
            double ca = Feel.contrast(Feel.blend(ra | 0xFF000000, ra >>> 24, accent | 0xFF000000), accent | 0xFF000000);
            assertTrue(t[0] + " on accent " + ca, ca >= Feel.MIN_PRESSED_CONTRAST);
        }
    }

    @Test public void lightThemeUsesTheAccentColour() {
        Object[] light = null;
        for (Object[] t : MainActivity.THEMES) if ("Light".equals(t[0])) light = t;
        int rc = Feel.rippleColor((int) light[1], (int) light[4], (int) light[6]);
        assertEquals(((int) light[1]) & 0x00FFFFFF, rc & 0x00FFFFFF);
        // AMOLED's white accent on black stays white (it stands out)
        assertEquals(0xFFFFFF, Feel.rippleColor(0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF) & 0x00FFFFFF);
        // an accent that does not stand out from the surface falls back to the text colour
        assertEquals(0x111114, Feel.rippleColor(0xFFF0F0F0, 0xFFFFFFFF, 0xFF111114) & 0x00FFFFFF);
    }

    @Test public void newSettingsSurviveBackup() throws Exception {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put(Feel.PREF_HAPTIC, false);
        p.put(Feel.PREF_ANIM, Feel.LIVELY);
        Map<String, Object> back = SettingsBackupTest.roundTrip(p);
        assertEquals(false, back.get(Feel.PREF_HAPTIC));
        assertEquals(Feel.LIVELY, back.get(Feel.PREF_ANIM));
        assertTrue(new JSONObject(BackupIo.prefsJson(p).toString()).has(Feel.PREF_ANIM));
    }
}
