package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** v2.9: version.json parsing for the GitHub updater (real org.json on the test classpath). */
public class UpdaterTest {
    @Test public void parsesFields() throws Exception {
        Updater.Info i = Updater.parse("{\"versionCode\":234,\"versionName\":\"2.9\",\"apk\":\"https://x/a.apk\",\"sha256\":\"ABC\",\"notes\":\"n\"}");
        assertEquals(234L, i.code); assertEquals("2.9", i.name); assertEquals("https://x/a.apk", i.apk);
        assertEquals("abc", i.sha256); assertEquals("n", i.notes);
    }
}
