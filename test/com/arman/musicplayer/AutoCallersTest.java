package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v18.0: Auto browse caller allowlist (v18.5: PlayerService library session; was AutoService.onGetRoot). */
public class AutoCallersTest {
    static final String OWN = "com.arman.musicplayer";
    static final int OWN_UID = 10123, OTHER = 10200;

    @Test public void androidAutoAndAssistantAllowed() {
        assertTrue(AutoCallers.trusted("com.google.android.projection.gearhead", OTHER, OWN, OWN_UID, false));
        assertTrue(AutoCallers.trusted("com.google.android.googlequicksearchbox", OTHER, OWN, OWN_UID, false));
        assertTrue(AutoCallers.trusted("com.android.systemui", OTHER, OWN, OWN_UID, false));
    }

    @Test public void ownAndSystemCallersAllowed() {
        assertTrue(AutoCallers.trusted(OWN, OWN_UID, OWN, OWN_UID, false));
        assertTrue(AutoCallers.trusted("android", 1000, OWN, OWN_UID, false));
        assertTrue(AutoCallers.trusted("com.vendor.carlauncher", OTHER, OWN, OWN_UID, true));
    }

    @Test public void randomAppsRejected() {
        assertFalse(AutoCallers.trusted("com.example.snoop", OTHER, OWN, OWN_UID, false));
        assertFalse(AutoCallers.trusted(null, OTHER, OWN, OWN_UID, false));
        // our package name from a different uid is not us
        assertFalse(AutoCallers.trusted(OWN, OTHER, OWN, OWN_UID, false));
        assertFalse(AutoCallers.trusted("com.google.android.projection.gearhead.fake", OTHER, OWN, OWN_UID, false));
    }
}
