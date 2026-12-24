package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** v20.5 «کتابخانه‌ی امن»: relink after restore with shifted ids, hidden subfolders, auto-hide, batched sound scan,
 *  delete list across recreate, merged cover switch, Solar Hijri "This year". */
public class V205SafeLibraryTest {
    static final String B = "content://media/external/audio/media/";

    static PlayerService.Track song(long id, String path, long dur) {
        PlayerService.Track t = new PlayerService.Track(path.substring(path.lastIndexOf('/') + 1), "", B + id, false);
        t.path = path; t.duration = dur; t.folder = path.substring(0, path.lastIndexOf('/'));
        return t;
    }

    /** The phone after "clear data": same files, every id moved by 1000. */
    static List<PlayerService.Track> phoneAfter() {
        return Arrays.asList(
                song(1001, "/storage/emulated/0/Music/Shajarian/Morgh-e Sahar.mp3", 300000),
                song(1002, "/storage/emulated/0/Music/Googoosh/Hejrat.flac", 250000),
                song(1003, "/storage/emulated/0/Download/Bahar.mp3", 200000));
    }

    @Test public void tracksJsonKeepsPath() {
        List<PlayerService.Track> l = new ArrayList<>(Arrays.asList(song(5, "/storage/emulated/0/Music/a.mp3", 1000)));
        List<PlayerService.Track> back = PlayerService.tracksFromJson(PlayerService.tracksToJson(l).toString());
        assertEquals("/storage/emulated/0/Music/a.mp3", back.get(0).path);
        PlayerService.Track live = new PlayerService.Track("Radio", "", "https://x/stream", true); live.path = "/x";
        assertFalse(PlayerService.tracksToJson(Arrays.asList(live)).toString().contains("path"));
    }

    @Test public void relLowerCaseUnderStorageRoot() {
        assertEquals("music/a.mp3", Relink.rel("/storage/emulated/0/Music/A.mp3"));
        assertEquals("music/a.mp3", Relink.rel("/storage/1234-ABCD/Music/A.mp3"));
    }

    @Test public void restoreWithShiftedIdsMovesListsAndStats() throws Exception {
        Relink.Index ix = new Relink.Index(phoneAfter());
        // backup taken before: favourites carry a path (new format); playlist entry is old format (no path) but the
        // stats index knows it; the third one only matches by file name + length (moved to another folder)
        Map<String, String> index = new HashMap<>();
        index.put(B + 2, "/storage/emulated/0/Music/Googoosh/Hejrat.flac|250000");
        index.put(B + 3, "/storage/emulated/0/Music/Old/Bahar.mp3|200500");
        index.put(B + 9, "/storage/emulated/0/Music/Gone.mp3|1000");
        Map<String, String> moves = Relink.movesFromIndex(index, ix);
        assertEquals(B + 1002, moves.get(B + 2));
        assertEquals(B + 1003, moves.get(B + 3));
        assertFalse(moves.containsKey(B + 9));

        String favs = "[{\"title\":\"Morgh\",\"uri\":\"" + B + "1\",\"path\":\"/storage/emulated/0/Music/Shajarian/Morgh-e Sahar.mp3\",\"dur\":300000}]";
        String nf = Relink.fixTracks(favs, ix, index, moves);
        assertEquals(B + 1001, new JSONArray(nf).getJSONObject(0).getString("uri"));

        String pls = "[{\"name\":\"Mix\",\"tracks\":[{\"title\":\"Hejrat\",\"uri\":\"" + B + "2\",\"dur\":250000},{\"title\":\"Gone\",\"uri\":\"" + B + "9\"}]}]";
        JSONArray np = new JSONArray(Relink.fixWrapped(pls, ix, index, moves)).getJSONObject(0).getJSONArray("tracks");
        assertEquals(B + 1002, np.getJSONObject(0).getString("uri"));
        assertEquals(B + 9, np.getJSONObject(1).getString("uri"));   // not on the phone: left as it was

        JSONObject counts = new JSONObject().put(B + 2, 7).put(B + 3, 2).put(B + 1003, 1);
        JSONObject nc = new JSONObject(Relink.renameKeys(counts.toString(), moves, false));
        assertEquals(7, nc.getInt(B + 1002));
        assertEquals(3, nc.getInt(B + 1003));   // the same song under two ids: plays add up
        assertFalse(nc.has(B + 2));

        JSONObject pairs = new JSONObject().put(B + 2, new JSONObject().put(B + 3, 4));
        JSONObject npairs = new JSONObject(Relink.renameKeys(pairs.toString(), moves, true));
        assertEquals(4, npairs.getJSONObject(B + 1002).getInt(B + 1003));

        JSONObject dlog = new JSONObject().put("20261201", new JSONObject().put("s", new JSONObject().put(B + 2, 3)).put("n", new JSONObject().put(B + 2, "Hejrat")));
        JSONObject nd = new JSONObject(Relink.renameDlog(dlog.toString(), moves));
        assertEquals(3, nd.getJSONObject("20261201").getJSONObject("s").getInt(B + 1002));
        assertEquals("Hejrat", nd.getJSONObject("20261201").getJSONObject("n").getString(B + 1002));
    }

    @Test public void migrationBackFillsPathsAndLeavesPresentSongs() throws Exception {
        Relink.Index ix = new Relink.Index(phoneAfter());
        String favs = "[{\"title\":\"Morgh\",\"uri\":\"" + B + "1001\",\"dur\":300000}]";
        Map<String, String> moves = new HashMap<>();
        JSONObject o = new JSONArray(Relink.fixTracks(favs, ix, new HashMap<>(), moves)).getJSONObject(0);
        assertEquals(B + 1001, o.getString("uri"));
        assertEquals("/storage/emulated/0/Music/Shajarian/Morgh-e Sahar.mp3", o.getString("path"));
        assertTrue(moves.isEmpty());
        assertNull(Relink.fixTracks("[" + o + "]", ix, new HashMap<>(), moves));   // nothing left to do
    }

    @Test public void fileNameNeedsSameLength() {
        Relink.Index ix = new Relink.Index(phoneAfter());
        assertNull(ix.find("/storage/emulated/0/Other/Bahar.mp3", 260000));
        assertNotNull(ix.find("/storage/emulated/0/Other/Bahar.mp3", 201000));
    }

    @Test public void indexKeepsPlayedAndFavouriteSongsOnly() throws Exception {
        Set<String> keep = new HashSet<>(Arrays.asList(B + 1001, B + 9));
        Map<String, String> old = new HashMap<>(); old.put(B + 9, "/x/Gone.mp3|1000"); old.put(B + 8, "/x/Other.mp3|1");
        JSONObject idx = new JSONObject(Relink.buildIndex(old, new HashMap<>(), keep, phoneAfter()));
        assertEquals("/storage/emulated/0/Music/Shajarian/Morgh-e Sahar.mp3|300000", idx.getString(B + 1001));
        assertTrue(idx.has(B + 9));
        assertFalse(idx.has(B + 8));
        assertFalse(idx.has(B + 1002));
    }

    @Test public void hiddenFolderHidesSubfolders() {
        Set<String> h = new HashSet<>(Arrays.asList("/storage/emulated/0/WhatsApp"));
        assertTrue(LibraryLoader.isHidden("/storage/emulated/0/WhatsApp", h));
        assertTrue(LibraryLoader.isHidden("/storage/emulated/0/WhatsApp/Media/WhatsApp Voice Notes/202650", h));
        assertFalse(LibraryLoader.isHidden("/storage/emulated/0/WhatsAppBackup", h));
        assertFalse(LibraryLoader.isHidden("/storage/emulated/0/Music", new HashSet<>()));
    }

    @Test public void callDoesNotMatchCallisto() {
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/Call"));
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/MIUI/sound_recorder/call_rec"));
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/Call recordings"));
        assertFalse(FirstRun.suggestHidden("/storage/emulated/0/Music/Callisto"));
    }

    @Test public void newVoiceNoteFoldersAutoHideOnce() {
        Set<String> folders = new HashSet<>(Arrays.asList("/s/Music", "/s/WhatsApp/Media/WhatsApp Voice Notes/202651", "/s/Recordings", "/s/Music/New"));
        Set<String> known = new HashSet<>(Arrays.asList("/s/Music", "/s/Recordings"));
        Set<String> add = LibraryLoader.autoHide(folders, known, new HashSet<>(), new HashSet<>());
        assertEquals(new HashSet<>(Arrays.asList("/s/WhatsApp/Media/WhatsApp Voice Notes/202651")), add);
        // he showed it again: never hidden by itself
        assertTrue(LibraryLoader.autoHide(folders, known, new HashSet<>(add), new HashSet<>()).isEmpty());
        // first scan ever: the setup guide asks instead
        assertTrue(LibraryLoader.autoHide(folders, new HashSet<>(), new HashSet<>(), new HashSet<>()).isEmpty());
        // inside an already hidden folder: nothing to add
        assertTrue(LibraryLoader.autoHide(folders, known, new HashSet<>(), new HashSet<>(Arrays.asList("/s/WhatsApp"))).isEmpty());
    }

    @Test public void soundScanPassesAreSpaced() {
        assertTrue(Sound.due(0, 1_000_000));
        assertFalse(Sound.due(1_000_000, 1_000_000 + 60_000));
        assertTrue(Sound.due(1_000_000, 1_000_000 + Sound.GAP));
        assertTrue(Sound.due(5_000_000, 1_000_000));   // clock moved back
        assertTrue(Sound.BATCH > 1);
    }

    @Test public void pendingDeletesRoundTrip() {
        List<PlayerService.Track> l = Arrays.asList(song(1, "/a/x.mp3", 1), song(2, "/a/y.mp3", 1));
        List<PlayerService.Track> back = TagEditor.tracks(TagEditor.uris(l));
        assertEquals(2, back.size());
        assertEquals(B + 2, back.get(1).uri);
        assertNull(TagEditor.tracks(null));
    }

    @Test public void solarYearTurnsAtNowruz() {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tehran"));
        c.clear(); c.set(2026, java.util.Calendar.DECEMBER, 10, 12, 0);
        assertEquals(1405, SmartRules.solarYear(c.getTimeInMillis()));
        c.clear(); c.set(2027, java.util.Calendar.MARCH, 1, 12, 0);
        assertEquals(1405, SmartRules.solarYear(c.getTimeInMillis()));
        c.clear(); c.set(2027, java.util.Calendar.APRIL, 1, 12, 0);
        assertEquals(1406, SmartRules.solarYear(c.getTimeInMillis()));
    }

    @Test public void thisYearMatchesBothCalendars() {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tehran"));
        c.clear(); c.set(2026, java.util.Calendar.DECEMBER, 10, 12, 0);
        SmartRules.Rule r = SmartRules.find(SmartRules.builtins(c.getTimeInMillis()), "This year's music");
        PlayerService.Track g = song(1, "/a/g.mp3", 1); g.year = 2026;
        PlayerService.Track s = song(2, "/a/s.mp3", 1); s.year = 1405;
        PlayerService.Track o = song(3, "/a/o.mp3", 1); o.year = 1999;
        List<PlayerService.Track> l = SmartRules.eval(r, SmartRules.Ctx.of(Arrays.asList(g, s, o), new JSONObject(), new JSONObject(), new ArrayList<>(), c.getTimeInMillis()));
        assertEquals(2, l.size());
        assertFalse(l.contains(o));
    }
}
