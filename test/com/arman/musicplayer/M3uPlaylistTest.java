package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** v16.6: playlist export to / import from .m3u files. */
public class M3uPlaylistTest {

    static PlayerService.Track local(String title, String artist, String path, long dur) {
        PlayerService.Track t = new PlayerService.Track(title, artist, "content://media/external/audio/media/" + Math.abs(path.hashCode()), false);
        t.artist = artist; t.path = path; t.duration = dur;
        return t;
    }

    final PlayerService.Track a = local("Song A", "Artist", "/storage/emulated/0/Music/Song A.mp3", 185_400);
    final PlayerService.Track b = local("Song B", "", "/storage/emulated/0/Music/Sub/b.flac", 0);
    final List<PlayerService.Track> library = Arrays.asList(a, b);

    Map<String, PlayerService.Track> byPath() {
        Map<String, PlayerService.Track> m = new HashMap<>();
        for (PlayerService.Track t : library) m.put(t.path.toLowerCase(), t);
        return m;
    }

    Map<String, PlayerService.Track> byFile() {
        Map<String, PlayerService.Track> m = new HashMap<>();
        for (PlayerService.Track t : library) m.put(t.path.substring(t.path.lastIndexOf('/') + 1).toLowerCase(), t);
        return m;
    }

    static final BackupIo.FilePath DECODE = u -> {
        try { return URLDecoder.decode(u.substring("file://".length()), "UTF-8"); } catch (Exception e) { return null; }
    };

    List<PlayerService.Track> parse(String text, String[] name, int[] missing) throws Exception {
        return BackupIo.parseM3u(new BufferedReader(new StringReader(text)), byPath(), byFile(), DECODE, name, missing);
    }

    @Test public void exportWritesPathsAndSkipsPreviews() {
        PlayerService.Track stream = new PlayerService.Track("Radio Song", "x", "https://cdn.example/a.mp3", false);
        stream.artist = "Net"; stream.duration = 60_000;
        PlayerService.Track preview = new PlayerService.Track("Preview", "x", "deezer:123", false);
        Map<String, PlayerService.Track> byUri = new HashMap<>();
        for (PlayerService.Track t : library) byUri.put(t.uri, t);
        int[] counts = new int[2];
        String out = BackupIo.m3uText("Mix", Arrays.asList(a, stream, preview, b), byUri, counts);
        assertEquals("#EXTM3U\n#PLAYLIST:Mix\n"
                + "#EXTINF:185,Artist - Song A\n/storage/emulated/0/Music/Song A.mp3\n"
                + "#EXTINF:60,Net - Radio Song\nhttps://cdn.example/a.mp3\n"
                + "#EXTINF:-1,Song B\n/storage/emulated/0/Music/Sub/b.flac\n", out);
        assertEquals(3, counts[0]);
        assertEquals(1, counts[1]);
    }

    @Test public void importMatchesByPathIgnoringCase() throws Exception {
        String[] name = {"file"}; int[] miss = new int[1];
        List<PlayerService.Track> l = parse("#EXTM3U\n/STORAGE/emulated/0/music/song a.MP3\n", name, miss);
        assertEquals(1, l.size()); assertSame(a, l.get(0)); assertEquals(0, miss[0]);
    }

    @Test public void importFallsBackToFileNameForOtherDevices() throws Exception {
        String[] name = {"file"}; int[] miss = new int[1];
        List<PlayerService.Track> l = parse("C:\\Users\\me\\Music\\B.FLAC\n../elsewhere/Song A.mp3\n", name, miss);
        assertEquals(Arrays.asList(b, a), l);
    }

    @Test public void importFileUris() throws Exception {
        String[] name = {"file"}; int[] miss = new int[1];
        List<PlayerService.Track> l = parse("file:///storage/emulated/0/Music/Song%20A.mp3\n", name, miss);
        assertEquals(Arrays.asList(a), l);
    }

    @Test public void importStreamsUseExtinfTitleOrFileName() throws Exception {
        String[] name = {"file"}; int[] miss = new int[1];
        List<PlayerService.Track> l = parse("#EXTINF:120,Artist - Title\nhttps://x.org/s/one.mp3\nhttp://x.org/two.ogg\n", name, miss);
        assertEquals(2, l.size());
        assertEquals("Artist - Title", l.get(0).title);
        assertEquals("https://x.org/s/one.mp3", l.get(0).uri);
        assertEquals("two.ogg", l.get(1).title);   // EXTINF applies to the next entry only
    }

    @Test public void importNameBomBlankLinesAndMissing() throws Exception {
        String[] name = {"file"}; int[] miss = new int[1];
        List<PlayerService.Track> l = parse("\uFEFF#EXTM3U\n\n#PLAYLIST: Road trip \n#EXTINF:1,x\n/sdcard/not-here.mp3\n\n/storage/emulated/0/Music/Sub/b.flac\n", name, miss);
        assertEquals("Road trip", name[0]);
        assertEquals(Arrays.asList(b), l);
        assertEquals(1, miss[0]);
    }

    @Test public void exportThenImportGivesTheSameSongs() throws Exception {
        Map<String, PlayerService.Track> byUri = new HashMap<>();
        for (PlayerService.Track t : library) byUri.put(t.uri, t);
        List<PlayerService.Track> pl = new ArrayList<>(Arrays.asList(b, a, b));
        String text = BackupIo.m3uText("Again", pl, byUri, new int[2]);
        String[] name = {"file"}; int[] miss = new int[1];
        assertEquals(pl, parse(text, name, miss));
        assertEquals("Again", name[0]);
    }
}
