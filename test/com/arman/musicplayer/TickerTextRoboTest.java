package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v23.5: the ticker leaves a TextView alone when its time text hasn't changed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class TickerTextRoboTest {
    @Test public void onlyChangedTextIsSet() {
        TextView v = new TextView(ApplicationProvider.getApplicationContext());
        MainActivity.setIfChanged(v, "1:05");
        CharSequence first = v.getText();
        MainActivity.setIfChanged(v, "1:05");
        assertSame(first, v.getText());
        MainActivity.setIfChanged(v, "1:06");
        assertEquals("1:06", v.getText().toString());
        MainActivity.setIfChanged(null, "x");   // no crash
    }
}
