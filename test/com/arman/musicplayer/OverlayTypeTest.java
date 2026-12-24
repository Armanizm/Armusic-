package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;

import android.view.WindowManager;
import org.junit.Test;

/** v17.5: overlay windows must not use TYPE_APPLICATION_OVERLAY below API 26 (Android 7.x rejects it). */
public class OverlayTypeTest {
    @Test public void oldApiUsesTypePhone() {
        // JVM android.jar stubs report SDK_INT 0, i.e. "older than 26"
        if (android.os.Build.VERSION.SDK_INT < 26)
            assertEquals(WindowManager.LayoutParams.TYPE_PHONE, FloatService.overlayType());
        else
            assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, FloatService.overlayType());
    }
}
