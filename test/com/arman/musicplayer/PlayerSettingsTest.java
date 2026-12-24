package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import org.junit.Test;

/** v19.2 the shared player settings holder. */
public class PlayerSettingsTest {
    @Test public void resetRestoresDefaults() {
        PlayerSettings.speed = 1.5f; PlayerSettings.abA = 100; PlayerSettings.sleepAt = 5; PlayerSettings.balance = -0.5f;
        PlayerSettings.crossfade = 6; PlayerSettings.sleepEndOfSong = true;
        PlayerSettings.reset();
        assertEquals(1f, PlayerSettings.speed, 0);
        assertEquals(1f, PlayerSettings.pitch, 0);
        assertEquals(0f, PlayerSettings.balance, 0);
        assertEquals(-1, PlayerSettings.abA);
        assertEquals(-1, PlayerSettings.abB);
        assertEquals(0, PlayerSettings.sleepAt);
        assertEquals(0, PlayerSettings.crossfade);
        assertFalse(PlayerSettings.sleepEndOfSong);
    }

    @Test public void everySettingIsVolatileAndNotOnTheService() throws Exception {
        for (Field f : PlayerSettings.class.getDeclaredFields()) {
            if (f.isSynthetic()) continue;
            int m = f.getModifiers();
            assertTrue(f.getName(), Modifier.isStatic(m) && Modifier.isVolatile(m));
            boolean onService = true;
            try { PlayerService.class.getDeclaredField(f.getName()); } catch (NoSuchFieldException e) { onService = false; }
            assertFalse("still on PlayerService: " + f.getName(), onService);
        }
    }
}
