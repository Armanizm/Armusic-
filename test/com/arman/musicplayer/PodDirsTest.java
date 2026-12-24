package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** v22.8: fyyd results and OPML in/out. */
public class PodDirsTest {
    @Test public void fyydParsesFeedsAndSkipsBroken() throws Exception {
        String j = "{\"status\":1,\"data\":[{\"title\":\"رادیو ماجرا\",\"xmlURL\":\"https://feeds.acast.com/x\",\"author\":\"A\",\"smallImageURL\":\"https://img/s.jpg\"},"
                + "{\"title\":\"\",\"xmlURL\":\"https://y\"},{\"title\":\"No feed\"}]}";
        List<MainActivity.Ent> l = PodDirs.parseFyyd(j);
        assertEquals(1, l.size());
        assertEquals("https://feeds.acast.com/x", l.get(0).id);
        assertEquals("رادیو ماجرا", l.get(0).name);
        assertEquals("https://img/s.jpg", l.get(0).art);
        assertEquals("Podcast", l.get(0).src);
        assertTrue(PodDirs.parseFyyd("{\"status\":0}").isEmpty());
    }

    @Test public void opmlFromOtherApps() {
        String x = "<?xml version='1.0'?><opml><body><outline text='feeds'>"
                + "<outline type=\"rss\" text=\"Tom &amp; Jerry\" xmlUrl=\"https://a.com/feed?x=1&amp;y=2\" />"
                + "<outline title='چنل بی' xmlUrl='https://b.com/rss'/>"
                + "<outline text=\"dup\" xmlUrl=\"http://a.com/feed?x=1&amp;y=2/\"/>"
                + "<outline text=\"no url\"/></outline></body></opml>";
        List<MainActivity.Ent> l = PodDirs.parseOpml(x);
        assertEquals(2, l.size());
        assertEquals("Tom & Jerry", l.get(0).name);
        assertEquals("https://a.com/feed?x=1&y=2", l.get(0).id);
        assertEquals("چنل بی", l.get(1).name);
    }

    @Test public void opmlRoundTrip() {
        MainActivity.Ent e = new MainActivity.Ent(); e.id = "https://c.com/f?a=1&b=2"; e.name = "A \"quoted\" <show>"; e.art = "https://c.com/i.jpg";
        String x = PodDirs.buildOpml(java.util.Collections.singletonList(e));
        List<MainActivity.Ent> l = PodDirs.parseOpml(x);
        assertEquals(1, l.size());
        assertEquals(e.id, l.get(0).id);
        assertEquals(e.name, l.get(0).name);
        assertEquals(e.art, l.get(0).art);
        assertTrue(PodDirs.parseOpml(null).isEmpty());
    }
}
