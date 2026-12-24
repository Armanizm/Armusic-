package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

public class V210Test {
    @Test public void dropStartsAtHoleAndLandsOnCover() {
        float[] a = LiquidIsland.phase(0f), b = LiquidIsland.phase(1f);
        assertEquals(0f, a[0], 1e-4);
        assertEquals(1f, b[0], 1e-4);
        assertTrue(b[1] >= 0f);
    }

    @Test public void fallNeverGoesBack() {
        float prev = -1f;
        for (int i = 0; i <= 100; i++) {
            float y = LiquidIsland.phase(i / 100f)[0];
            assertTrue(y >= prev - 1e-5);
            prev = y;
        }
    }

    @Test public void holeSwellsThenSettles() {
        assertTrue(LiquidIsland.phase(0.22f)[2] > 0.3f);
        assertEquals(0f, LiquidIsland.phase(0.9f)[2], 1e-4);
        assertTrue(LiquidIsland.SHADER.contains("half4 main"));
        assertTrue(LiquidIsland.SHADER.contains("layout(color) uniform half4 col"));
    }

    @Test public void pullStaysAttachedAndClamps() {
        assertEquals(1f, LiquidIsland.pullFor(10000f, 3f), 1e-6);
        assertEquals(0f, LiquidIsland.pullFor(-5f, 3f), 1e-6);
        for (int i = 0; i <= 10; i++) assertTrue(LiquidIsland.pulled(i / 10f)[3] > 0.1f);
    }

    @Test public void dripNeckSnapsBeforeLanding() {
        assertTrue(LiquidIsland.phase(0.25f)[3] > 0.1f);
        assertEquals(0f, LiquidIsland.phase(LiquidIsland.LAND_AT)[3], 1e-4);
    }

    @org.junit.Test public void fadeOnlyWhenTitleOverflows() {
        org.junit.Assert.assertTrue(FadeEdges.overflows(500f, 300));
        org.junit.Assert.assertFalse(FadeEdges.overflows(200f, 300));
        org.junit.Assert.assertFalse(FadeEdges.overflows(500f, 0));
    }

    @org.junit.Test public void emptyShelfDetected() {
        org.junit.Assert.assertTrue(PageKit.carouselEmpty(0));
        org.junit.Assert.assertFalse(PageKit.carouselEmpty(2));
        org.junit.Assert.assertTrue(PageKit.CAROUSEL_WAIT_MS >= 15000);
    }

    @org.junit.Test public void persianPodsMatchAndMerge() throws Exception {
        org.junit.Assert.assertTrue(PersianPods.nameMatches("رادیو مرز", "Radio Marz | پادکست فارسی رادیو مرز"));
        org.junit.Assert.assertTrue(PersianPods.nameMatches("بی پلاس", "BPLUS بی\u200cپلاس پادکست"));
        org.junit.Assert.assertFalse(PersianPods.nameMatches("رادیو چهرازی", "رادیو پترویونیک"));
        org.junit.Assert.assertTrue(PersianPods.persian("پادکست"));
        org.junit.Assert.assertFalse(PersianPods.persian("podcast"));
        MainActivity.Ent a = new MainActivity.Ent(); a.id = "https://x.com/feed/"; a.name = "A";
        MainActivity.Ent b = new MainActivity.Ent(); b.id = "http://x.com/feed"; b.name = "B";
        MainActivity.Ent c = new MainActivity.Ent(); c.id = "https://y.com/rss"; c.name = "C";
        java.util.List<MainActivity.Ent> m = PersianPods.merge(java.util.Arrays.asList(a), java.util.Arrays.asList(b, c));
        org.junit.Assert.assertEquals(2, m.size());
    }

    @org.junit.Test public void gpodderParse() throws Exception {
        java.util.List<MainActivity.Ent> l = PersianPods.parseGpodder("[{\"url\":\"http://f.com/rss\",\"title\":\"جادی\",\"author\":\"J\",\"logo_url\":\"https://i/x.png\"},{\"url\":\"\",\"title\":\"x\"}]");
        org.junit.Assert.assertEquals(1, l.size());
        org.junit.Assert.assertEquals("http://f.com/rss", l.get(0).id);
        org.junit.Assert.assertEquals("https://i/x.png", l.get(0).art);
    }

    @org.junit.Test public void persianPodsCacheRoundTrip() throws Exception {
        MainActivity.Ent a = new MainActivity.Ent(); a.id = "https://x/rss"; a.name = "رخ"; a.sub = "s"; a.art = null;
        java.util.List<MainActivity.Ent> l = PersianPods.fromJson(PersianPods.toJson(java.util.Arrays.asList(a)));
        org.junit.Assert.assertEquals("رخ", l.get(0).name);
        org.junit.Assert.assertNull(l.get(0).art);
        org.junit.Assert.assertEquals(1, l.get(0).kind);
    }

    @org.junit.Test public void shelfCacheRoundTripSkipsPresetTracks() throws Exception {
        MainActivity.Ent a = new MainActivity.Ent(); a.kind = 0; a.src = "Deezer"; a.id = "27"; a.name = "داریوش"; a.art = null;
        MainActivity.Ent b = new MainActivity.Ent(); b.kind = 1; b.id = "x"; b.tracks = new java.util.ArrayList<>();
        String j = ShelfCache.toJson(java.util.Arrays.asList(a, b));
        java.util.List<MainActivity.Ent> l = ShelfCache.fromJson(j);
        org.junit.Assert.assertEquals(1, l.size());
        org.junit.Assert.assertEquals("Deezer", l.get(0).src);
        org.junit.Assert.assertEquals("داریوش", l.get(0).name);
        org.junit.Assert.assertNull(l.get(0).art);
        org.junit.Assert.assertNull(ShelfCache.toJson(java.util.Arrays.asList(b)));
    }

    @org.junit.Test public void bidiIsolatesSubtitleParts() {
        String r = Bidi.iso("محمدرضا شجریان • 4:53");
        org.junit.Assert.assertEquals("\u2068محمدرضا شجریان\u2069 • \u20684:53\u2069", r);
        org.junit.Assert.assertEquals("HAEVN • 4:19", Bidi.iso("HAEVN • 4:19"));   // no Persian: untouched
        org.junit.Assert.assertEquals(r, Bidi.iso(r));   // already isolated: untouched
        org.junit.Assert.assertNull(Bidi.iso(null));
    }
}
