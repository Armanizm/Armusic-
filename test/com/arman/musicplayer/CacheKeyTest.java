package com.arman.musicplayer;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class CacheKeyTest {
    @Test public void classicCollisionGetsTwoNames() {
        // "Aa" and "BB" share String.hashCode() and length: the old names collided
        assertEquals("Aa".hashCode(), "BB".hashCode());
        assertNotEquals(CacheKey.name("Aa", ".img"), CacheKey.name("BB", ".img"));
        assertEquals(CacheKey.name("x", ".audio"), CacheKey.name("x", ".audio"));
    }
    @Test public void oldFileIsMovedNotLost() throws Exception {
        File dir = Files.createTempDirectory("ck").toFile();
        File old = new File(dir, "old.img");
        Files.write(old.toPath(), new byte[]{1, 2, 3});
        File f = CacheKey.pick(dir, "new.img", "old.img");
        assertEquals("new.img", f.getName());
        assertTrue(f.exists()); assertFalse(old.exists());
        assertEquals(3, f.length());
        assertEquals("new.img", CacheKey.pick(dir, "new.img", "old.img").getName());
        File none = CacheKey.pick(dir, "other.img", "missing.img");
        assertFalse(none.exists());
    }
    @Test public void onlineCacheKeysIgnoreMirror() {
        assertEquals(OnlineCache.key("https://a.example/v1/tracks/9/stream?app_name=x"),
                     OnlineCache.key("https://b.example/v1/tracks/9/stream"));
        assertNotEquals(OnlineCache.key("https://a/v1/tracks/9/stream"), OnlineCache.oldKey("https://a/v1/tracks/9/stream"));
    }
}
