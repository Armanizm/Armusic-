package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v17.4: contrast of every theme's palette, the Wallpaper (Material You) mapping, and the contrast helpers. */
public class ThemeContrastTest {
    private static int c(Object[] t, int k) { return (int) t[k] | 0xFF000000; }

    @Test public void allThemesReadable() {
        for (Object[] t : MainActivity.THEMES) {
            int acc = c(t, 1), bg = c(t, 3), card = c(t, 4), card2 = c(t, 5), txt = c(t, 6), sub = c(t, 7), on = c(t, 8);
            assertTrue(t[0] + " text", Palette.minContrast(txt, bg, card, card2) >= Palette.BODY);
            assertTrue(t[0] + " sub", Palette.minContrast(sub, bg, card, card2) >= Palette.SECONDARY);
            assertTrue(t[0] + " accent", Palette.minContrast(acc, bg, card) >= Palette.SECONDARY);
            if (Palette.isLight(bg)) {
                assertTrue(t[0] + " light sub body", Palette.minContrast(sub, bg, card) >= Palette.BODY);
                assertTrue(t[0] + " light on-accent", Feel.contrast(on, acc) >= Palette.BODY);
                assertTrue(t[0] + " light accent2", Feel.contrast(c(t, 2), bg) >= Palette.SECONDARY);
            }
        }
    }

    @Test public void onlyLightIsLightAndDefaultUnchanged() {
        for (Object[] t : MainActivity.THEMES) assertEquals(t[0].toString(), "Light".equals(t[0]), Palette.isLight(c(t, 3)));
        assertEquals("Coral Night", MainActivity.THEMES[0][0]);
        assertEquals(MaterialYou.NAME, MainActivity.THEMES[MainActivity.WALLPAPER][0]);
    }

    @Test public void ensureLeavesPassingColoursAlone() {
        assertEquals(0xFFFFFFFF, Palette.ensure(0xFFFFFFFF, 4.5, 0xFF000000));
        int fixed = Palette.ensure(0xFF999999, 4.5, 0xFFF4F4F7);
        assertTrue(Feel.contrast(fixed, 0xFFF4F4F7) >= 4.5);
        int up = Palette.ensure(0xFF333333, 4.5, 0xFF101010);
        assertTrue(Feel.contrast(up, 0xFF101010) >= 4.5);
        assertEquals(0x80, Palette.ensure(0x80999999, 4.5, 0xFFFFFFFF) >>> 24);
    }

    /** A rough tonal ramp (13 tones, T0 white .. T1000 black) of one hue, like the system palettes. */
    private static int[] ramp(float hue, float sat) {
        float[] tone = {100, 99, 95, 90, 80, 70, 60, 50, 40, 30, 20, 10, 0};
        int[] out = new int[13];
        for (int i = 0; i < 13; i++) out[i] = hsl(hue, sat, tone[i] / 100f);
        return out;
    }
    private static int hsl(float h, float s, float l) {
        float q = l < 0.5f ? l * (1 + s) : l + s - l * s, p = 2 * l - q;
        int r = Math.round(255 * hue(p, q, h / 360f + 1f / 3)), g = Math.round(255 * hue(p, q, h / 360f)), b = Math.round(255 * hue(p, q, h / 360f - 1f / 3));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    private static float hue(float p, float q, float t) {
        if (t < 0) t += 1; if (t > 1) t -= 1;
        if (t < 1f / 6) return p + (q - p) * 6 * t;
        if (t < 0.5f) return q;
        if (t < 2f / 3) return p + (q - p) * (2f / 3 - t) * 6;
        return p;
    }

    @Test public void wallpaperMappingMeetsFloorsDarkAndLight() {
        for (int h = 0; h < 360; h += 30) for (boolean dark : new boolean[]{true, false}) {
            Object[] t = MaterialYou.map(ramp(h, 0.8f), ramp(h + 60, 0.6f), ramp(h, 0.06f), ramp(h, 0.12f), dark);
            assertEquals(9, t.length);
            int acc = c(t, 1), bg = c(t, 3), card = c(t, 4), card2 = c(t, 5), txt = c(t, 6), sub = c(t, 7), on = c(t, 8);
            String n = "hue " + h + (dark ? " dark" : " light");
            assertEquals(n, !dark, Palette.isLight(bg));
            assertTrue(n, Palette.minContrast(txt, bg, card, card2) >= Palette.BODY);
            assertTrue(n, Palette.minContrast(sub, bg, card) >= Palette.BODY);
            assertTrue(n, Feel.contrast(sub, card2) >= Palette.SECONDARY);
            assertTrue(n, Palette.minContrast(acc, bg, card) >= Palette.SECONDARY);
            assertTrue(n, Feel.contrast(on, acc) >= Palette.BODY);
            int icon = EmptyKit.iconTint(acc, bg);
            assertTrue(n + " icon", Feel.contrast(Feel.blend(icon | 0xFF000000, icon >>> 24, bg), bg) >= Palette.SECONDARY);
            assertEquals(MaterialYou.stamp(t), MaterialYou.stamp(MaterialYou.map(ramp(h, 0.8f), ramp(h + 60, 0.6f), ramp(h, 0.06f), ramp(h, 0.12f), dark)));
        }
    }

    @Test public void dangerKeepsContrastOnLight() {
        assertTrue(Palette.minContrast(0xFFC62A30, 0xFFFFFFFF, 0xFFF4F4F7) >= Palette.BODY);
        assertTrue(Feel.contrast(0xFFFFFFFF, 0xFFC62A30) >= Palette.BODY);
    }
}
