package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Process;
import androidx.media3.common.MediaItem;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaSession;
import androidx.test.core.app.ApplicationProvider;
import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v18.5: Media3 Android Auto browse tree (AutoCatalog + SessionHolder.Callback). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class AutoBrowseTest {
    static PlayerService.Track tr(int i, String artist, long album) {
        PlayerService.Track t = new PlayerService.Track(String.format("Song %03d", i), artist,
                "content://media/external/audio/media/" + (1000 + i), false);
        t.artist = artist; t.album = "Album " + album; t.albumId = album; t.art = "embed:" + t.uri;
        return t;
    }

    static AutoCatalog.Source src(int n) {
        final List<PlayerService.Track> songs = new ArrayList<>();
        for (int i = 0; i < n; i++) songs.add(tr(i, i % 2 == 0 ? "Shajarian" : "Googoosh", i % 3));
        final Map<String, List<PlayerService.Track>> pls = new LinkedHashMap<>();
        pls.put("Road", new ArrayList<>(songs.subList(0, Math.min(5, n))));
        return new AutoCatalog.Source() {
            @Override public List<PlayerService.Track> songs() { return songs; }
            @Override public List<PlayerService.Track> favs() { return songs.subList(0, Math.min(3, n)); }
            @Override public Map<String, List<PlayerService.Track>> playlists() { return pls; }
        };
    }

    static List<String> ids(List<MediaItem> l) { List<String> o = new ArrayList<>(); for (MediaItem m : l) o.add(m.mediaId); return o; }

    @Test public void rootKeepsTheV184Tree() {
        List<MediaItem> r = AutoCatalog.children(src(10), AutoCatalog.ROOT);
        assertEquals(java.util.Arrays.asList("shuffle", "favs", "pls", "smart", "albums", "artists", "songs"), ids(r));   // v20.1 + Smart playlists
        assertTrue(r.get(0).mediaMetadata.isPlayable);
        assertTrue(r.get(1).mediaMetadata.isBrowsable);
        assertEquals("Favorites", String.valueOf(r.get(1).mediaMetadata.title));
        assertEquals("10 songs", String.valueOf(r.get(0).mediaMetadata.subtitle));
    }

    @Test public void childrenPerNode() {
        AutoCatalog.Source s = src(10);
        assertEquals(3, AutoCatalog.children(s, "favs").size());
        assertEquals(Collections.singletonList("pl:Road"), ids(AutoCatalog.children(s, "pls")));
        assertEquals(5, AutoCatalog.children(s, "pl:Road").size());
        assertEquals(3, AutoCatalog.children(s, "albums").size());
        assertEquals(java.util.Arrays.asList("ar:Shajarian", "ar:Googoosh"), ids(AutoCatalog.children(s, "artists")));
        assertEquals(5, AutoCatalog.children(s, "ar:Googoosh").size());
        List<MediaItem> songs = AutoCatalog.children(s, "songs");
        assertEquals(10, songs.size());
        assertEquals("song:0", songs.get(0).mediaId);
        assertTrue(songs.get(0).mediaMetadata.isPlayable);
    }

    @Test public void unknownAndEmptyIds() {
        AutoCatalog.Source s = src(10);
        assertTrue(AutoCatalog.children(s, "nope").isEmpty());
        assertTrue(AutoCatalog.children(s, "pl:missing").isEmpty());
        assertTrue(AutoCatalog.children(s, AutoCatalog.EMPTY_ROOT).isEmpty());
        assertTrue(AutoCatalog.children(s, "songs#p:x").isEmpty());
        assertNull(AutoCatalog.item(s, "nope"));
        assertNull(AutoCatalog.item(s, AutoCatalog.EMPTY_ROOT));
        assertEquals("Song 002", String.valueOf(AutoCatalog.item(s, "song:2").mediaMetadata.title));
        assertTrue(AutoCatalog.item(s, "pl:Road").mediaMetadata.isBrowsable);
    }

    @Test public void longNodesSplitIntoPagesOf100() {
        AutoCatalog.Source s = src(250);
        List<MediaItem> songs = AutoCatalog.children(s, "songs");
        assertEquals(java.util.Arrays.asList("songs#p:0", "songs#p:1", "songs#p:2"), ids(songs));
        assertEquals("101–200", String.valueOf(songs.get(1).mediaMetadata.title));
        List<MediaItem> p2 = AutoCatalog.children(s, "songs#p:2");
        assertEquals(50, p2.size());
        assertEquals("song:200", p2.get(0).mediaId);   // ids stay global, so playing resolves the same queue
        assertTrue(AutoCatalog.children(s, "songs#p:3").isEmpty());
        assertNotNull(AutoCatalog.item(s, "songs#p:1"));
        // Media3 paging on top
        assertEquals("song:225", AutoCatalog.page(p2, 1, 25).get(0).mediaId);
        assertTrue(AutoCatalog.page(p2, 5, 25).isEmpty());
        assertEquals(50, AutoCatalog.page(p2, 0, Integer.MAX_VALUE).size());
        assertTrue(AutoCatalog.page(p2, Integer.MAX_VALUE, Integer.MAX_VALUE).isEmpty());
    }

    @Test public void searchAndArtwork() {
        AutoCatalog.Source s = src(20);
        List<MediaItem> r = AutoCatalog.searchItems(s, "song 01");
        assertEquals(10, r.size());
        assertEquals("srch:0:song 01", r.get(0).mediaId);
        assertTrue(AutoCatalog.searchItems(s, " ").isEmpty());
        String old = AutoCatalog.artAuthority;
        AutoCatalog.artAuthority = "com.arman.musicplayer.autoart";
        try {
            assertEquals("content://com.arman.musicplayer.autoart/1003",
                    String.valueOf(AutoCatalog.children(s, "songs").get(3).mediaMetadata.artworkUri));
        } finally { AutoCatalog.artAuthority = old; }
        assertEquals("42", ArtProvider.audioId("content://media/external/audio/media/42"));
        assertNull(ArtProvider.audioId("https://x/1"));
        assertNull(ArtProvider.audioId("content://media/external/audio/media/4a"));
    }

    @Test public void addMediaItemsResolvesToRealUris() {
        AutoCatalog.Source s = src(10);
        List<MediaItem> in = new ArrayList<>();
        in.add(new MediaItem.Builder().setMediaId("alt:1:2").build());
        in.add(new MediaItem.Builder().setMediaId(Resumption.RESUME_ID).build());
        in.add(new MediaItem.Builder().setMediaId("song:99").build());   // out of range -> index 0 of the list
        List<MediaItem> out = SessionHolder.resolveAll(s, in);
        assertEquals("alt:1:2", out.get(0).mediaId);                     // id kept for SessionPlayer
        assertEquals("content://media/external/audio/media/1005", String.valueOf(out.get(0).localConfiguration.uri));
        assertSame(in.get(1), out.get(1));                              // resumption passes through
        assertEquals("content://media/external/audio/media/1000", String.valueOf(out.get(2).localConfiguration.uri));
        MediaItem bad = new MediaItem.Builder().setMediaId("plt:0:missing").build();
        assertSame(bad, AutoCatalog.resolveItem(s, bad));
    }

    static MediaSession.ControllerInfo ci(String pkg, int uid) {
        return MediaSession.ControllerInfo.createTestOnlyControllerInfo(pkg, 1, uid, 0, 0, false, new android.os.Bundle(), false);
    }

    /** A uid that is never ours, root or system, whatever uid the test sandbox hands the app (v27.1: was a fixed 10201). */
    static int strangerUid() {
        int u = 10201;
        while (u == Process.myUid() || u == Process.SYSTEM_UID || u == 0) u++;
        return u;
    }

    @Test public void callbackFiltersCallers() throws Exception {
        Context c = ApplicationProvider.getApplicationContext();
        SessionHolder.Callback cb = new SessionHolder.Callback(c);
        MediaSession.ControllerInfo auto = ci("com.google.android.projection.gearhead", 10200);
        MediaSession.ControllerInfo snoop = ci("com.example.snoop", strangerUid());
        MediaSession.ControllerInfo own = ci(c.getPackageName(), Process.myUid());
        assertTrue(cb.trusted(auto));
        assertTrue(cb.trusted(own));
        assertFalse(cb.trusted(snoop));
        LibraryResult<MediaItem> r = cb.onGetLibraryRoot(null, auto, null).get(5, TimeUnit.SECONDS);
        assertEquals(AutoCatalog.ROOT, r.value.mediaId);
        r = cb.onGetLibraryRoot(null, snoop, null).get(5, TimeUnit.SECONDS);
        assertEquals(AutoCatalog.EMPTY_ROOT, r.value.mediaId);
        LibraryResult<ImmutableList<MediaItem>> k = cb.onGetChildren(null, snoop, AutoCatalog.ROOT, 0, 100, null).get(5, TimeUnit.SECONDS);
        assertTrue(k.value.isEmpty());
        k = cb.onGetChildren(null, auto, AutoCatalog.ROOT, 0, 100, null).get(5, TimeUnit.SECONDS);
        assertEquals(7, k.value.size());   // v20.1: + Smart playlists
        assertNotEquals(LibraryResult.RESULT_SUCCESS, cb.onGetItem(null, snoop, "song:0").get(5, TimeUnit.SECONDS).resultCode);
    }
}
