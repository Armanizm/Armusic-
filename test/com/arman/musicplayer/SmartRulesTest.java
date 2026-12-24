package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

/** v20.1 rule-based smart playlists, saved queues and the multi-select model. */
public class SmartRulesTest {
    static final long DAY = 86_400_000L, NOW = 1_765_000_000_000L;   // a fixed "now" (Dec 2025)

    static PlayerService.Track t(int i) {
        PlayerService.Track x = new PlayerService.Track("Song " + i, "", "content://media/external/audio/media/" + i, false);
        x.artist = i % 2 == 0 ? "Ebi" : "Googoosh"; x.album = "Album " + (i % 3); x.year = 1990 + i; x.genre = i % 2 == 0 ? "Pop" : "پاپ سنتي";
        x.folder = "/sdcard/Music/" + (i < 5 ? "Telegram" : "Rips"); x.duration = (2 + i) * 60_000L;
        x.dateAdded = (NOW - i * 10 * DAY) / 1000;   // song i was added i×10 days ago
        return x;
    }

    static SmartRules.Ctx ctx(int n) throws Exception {
        List<PlayerService.Track> lib = new ArrayList<>();
        for (int i = 0; i < n; i++) lib.add(t(i));
        JSONObject counts = new JSONObject(), last = new JSONObject();
        counts.put(lib.get(0).uri, 9); last.put(lib.get(0).uri, NOW - 2 * DAY);
        counts.put(lib.get(1).uri, 3); last.put(lib.get(1).uri, NOW - 40 * DAY);
        counts.put(lib.get(2).uri, 5); last.put(lib.get(2).uri, NOW - 90 * DAY);
        return SmartRules.Ctx.of(lib, counts, last, Arrays.asList(lib.get(3), lib.get(4)), NOW);
    }

    static List<String> titles(List<PlayerService.Track> l) { List<String> o = new ArrayList<>(); for (PlayerService.Track x : l) o.add(x.title); return o; }

    static SmartRules.Rule builtin(String name) { return SmartRules.find(SmartRules.builtins(NOW), name); }

    @Test public void builtInLists() throws Exception {
        SmartRules.Ctx x = ctx(10);
        assertEquals(Arrays.asList("Song 0", "Song 2", "Song 1"), titles(SmartRules.eval(builtin("Most played"), x)));
        assertEquals(Arrays.asList("Song 0", "Song 1", "Song 2"), titles(SmartRules.eval(builtin("Recently added"), x)));   // added < 30 days
        assertEquals(Arrays.asList("Song 2", "Song 1"), titles(SmartRules.eval(builtin("Not played lately"), x)));      // played, but > 30 days ago
        assertEquals(7, SmartRules.eval(builtin("Never played"), x).size());
        assertEquals(5, SmartRules.builtins(NOW).size());
    }

    @Test public void yearGenreFolderFavoriteRules() throws Exception {
        SmartRules.Ctx x = ctx(10);
        SmartRules.Rule r = new SmartRules.Rule().add(SmartRules.YEAR, SmartRules.GT, "1995").add(SmartRules.YEAR, SmartRules.LT, "1997");
        assertEquals(Arrays.asList("Song 5", "Song 6", "Song 7"), titles(SmartRules.eval(r, x)));
        r = new SmartRules.Rule().add(SmartRules.GENRE, SmartRules.HAS, "پاپ سنتی");   // Arabic ي in the tag, Persian ی typed
        assertEquals(5, SmartRules.eval(r, x).size());
        r = new SmartRules.Rule().add(SmartRules.FOLDER, SmartRules.IS, "telegram");
        assertEquals(5, SmartRules.eval(r, x).size());
        r = new SmartRules.Rule().add(SmartRules.FAV, SmartRules.IS, "yes");
        assertEquals(Arrays.asList("Song 3", "Song 4"), titles(SmartRules.eval(r, x)));
        r = new SmartRules.Rule().add(SmartRules.FAV, SmartRules.IS, "no");
        assertEquals(8, SmartRules.eval(r, x).size());
        r = new SmartRules.Rule().add(SmartRules.ARTIST, SmartRules.NOT, "ebi");
        assertEquals(5, SmartRules.eval(r, x).size());
        r = new SmartRules.Rule().add(SmartRules.MINUTES, SmartRules.GT, "10");
        assertEquals(Arrays.asList("Song 8", "Song 9"), titles(SmartRules.eval(r, x)));
    }

    @Test public void anyAllSortAndLimit() throws Exception {
        SmartRules.Ctx x = ctx(10);
        SmartRules.Rule r = new SmartRules.Rule().add(SmartRules.YEAR, SmartRules.EQ, "1990").add(SmartRules.YEAR, SmartRules.EQ, "1999");
        assertTrue(SmartRules.eval(r, x).isEmpty());   // ALL
        r.any = true;
        assertEquals(2, SmartRules.eval(r, x).size());
        r = new SmartRules.Rule(); r.sort = "year"; r.limit = 3;
        assertEquals(Arrays.asList("Song 0", "Song 1", "Song 2"), titles(SmartRules.eval(r, x)));
        r.sort = "random"; r.name = "x"; r.limit = 0;
        assertEquals(titles(SmartRules.eval(r, x)), titles(SmartRules.eval(r, x)));   // the same order all day (Auto ids stay valid)
        assertEquals(10, SmartRules.eval(r, x).size());
    }

    @Test public void savedAndRestored() {
        SmartRules.Rule r = new SmartRules.Rule(); r.name = "Old pop"; r.any = true; r.limit = 20; r.sort = "plays";
        r.add(SmartRules.GENRE, SmartRules.HAS, "pop").add(SmartRules.YEAR, SmartRules.LT, "1995");
        List<SmartRules.Rule> all = SmartRules.builtins(NOW);
        assertTrue(SmartRules.upsert(all, r));
        SmartRules.Rule b = new SmartRules.Rule(); b.name = "Most played";
        assertFalse(SmartRules.upsert(all, b));                   // built-ins can't be replaced
        List<SmartRules.Rule> back = SmartRules.fromJson(SmartRules.toJson(all).toString());
        assertEquals(1, back.size());                             // only the user's list is stored
        SmartRules.Rule q = back.get(0);
        assertEquals("Old pop", q.name); assertTrue(q.any); assertEquals(20, q.limit); assertEquals("plays", q.sort);
        assertEquals(2, q.conds.size()); assertEquals(SmartRules.LT, q.conds.get(1).op);
        assertTrue(SmartRules.fromJson("not json").isEmpty());
        assertEquals("Give it a name", SmartLists.validate(new SmartRules.Rule(), all, null));
        SmartRules.Rule dup = new SmartRules.Rule(); dup.name = "Old pop"; dup.add(SmartRules.GENRE, SmartRules.HAS, "x");
        assertNotNull(SmartLists.validate(dup, all, null));
        assertNull(SmartLists.validate(dup, all, "Old pop"));        // editing itself is fine
        SmartRules.Rule empty = new SmartRules.Rule(); empty.name = "N"; empty.add(SmartRules.YEAR, SmartRules.GT, " ");
        assertEquals("Fill in a number for every rule", SmartLists.validate(empty, all, null));
        assertEquals("Times played at least 1", SmartRules.describe(builtin("Most played")));
    }

    @Test public void namedQueues() {
        List<SavedQueues.Q> l = new ArrayList<>();
        List<PlayerService.Track> q = Arrays.asList(t(1), t(2), t(3));
        SavedQueues.save(l, "Gym", q, 1, 100);
        SavedQueues.save(l, "Road", q.subList(0, 2), 9, 200);
        assertEquals("Road", l.get(0).name);
        assertEquals(1, l.get(0).index);                          // clamped to the list
        SavedQueues.save(l, "gym", q.subList(0, 1), 0, 300);      // same name replaces
        assertEquals(2, l.size());
        assertEquals(1, l.get(0).tracks.size());
        for (int i = 0; i < 12; i++) SavedQueues.save(l, "Q" + i, q, 0, 400 + i);
        assertEquals(SavedQueues.MAX, l.size());
        assertNull(find(l, "gym")); assertNull(find(l, "Road"));  // the oldest went first
        List<SavedQueues.Q> back = SavedQueues.parse(SavedQueues.json(l));
        assertEquals(SavedQueues.MAX, back.size());
        assertEquals(l.get(0).name, back.get(0).name);
        assertEquals(3, back.get(0).tracks.size());
        assertTrue(SavedQueues.delete(back, "Q5"));
        assertFalse(SavedQueues.delete(back, "Q5"));
        assertEquals("Queue 1", SavedQueues.nextName(new ArrayList<>(), "Queue"));
        SavedQueues.save(l, "Queue 1", q, 0, 999);
        assertEquals("Queue 2", SavedQueues.nextName(l, "Queue"));
        SavedQueues.save(l, "  ", q, 0, 1000);                    // no name: nothing saved
        assertEquals("Queue 1", l.get(0).name);
    }

    static SavedQueues.Q find(List<SavedQueues.Q> l, String n) { for (SavedQueues.Q q : l) if (q.name.equalsIgnoreCase(n)) return q; return null; }

    @Test public void multiSelectModel() {
        MultiSelect m = new MultiSelect(null);
        List<PlayerService.Track> list = new ArrayList<>(Arrays.asList(t(1), t(2), t(3), t(4)));
        assertFalse(m.active());
        assertFalse(m.onClick(list, list.get(0)));                // not selecting: the tap plays
        m.start(list, list.get(2));
        assertTrue(m.active() && m.isSource(list) && !m.isSource(new ArrayList<>(list)));
        assertTrue(m.onClick(list, list.get(0)));
        assertEquals(Arrays.asList("Song 1", "Song 3"), titles(m.selected()));   // list order, not tap order
        m.selectAll();
        assertEquals(4, m.selected().size());
        m.selectAll();                                            // second tap: none -> leaves select mode
        assertFalse(m.active());
        m.start(list, list.get(1));
        m.toggle(list.get(1));
        assertFalse(m.active());                                  // un-ticking the last one ends it
        PlayerService.Track online = new PlayerService.Track("o", "", "deezer:1", false);
        PlayerService.Track radio = new PlayerService.Track("r", "", "http://x", true);
        assertEquals(1, MultiSelect.localOnly(Arrays.asList(list.get(0), online, radio)).size());
        MainActivity.Album p = new MainActivity.Album(); p.tracks.add(list.get(0));
        assertEquals(2, MultiSelect.addAllNew(p, Arrays.asList(list.get(0), list.get(1), list.get(2), list.get(1))));
        assertEquals(3, p.tracks.size());
    }

    @Test public void autoShowsSmartPlaylists() throws Exception {
        final SmartRules.Ctx x = ctx(10);
        final java.util.Map<String, List<PlayerService.Track>> sm = new java.util.LinkedHashMap<>();
        for (SmartRules.Rule r : SmartRules.builtins(NOW)) { List<PlayerService.Track> l = SmartRules.eval(r, x); if (!l.isEmpty()) sm.put(r.name, l); }
        AutoCatalog.Source s = new AutoCatalog.Source() {
            @Override public List<PlayerService.Track> songs() { return x.lib; }
            @Override public List<PlayerService.Track> favs() { return new ArrayList<>(); }
            @Override public java.util.Map<String, List<PlayerService.Track>> playlists() { return new java.util.LinkedHashMap<>(); }
            @Override public java.util.Map<String, List<PlayerService.Track>> smart() { return sm; }
        };
        AutoCatalog.Pick p = AutoCatalog.resolve(s, "smt:1:Most played");
        assertEquals("Song 2", p.list.get(p.index).title);
        assertTrue(AutoCatalog.playableId("smt:0:Most played"));
    }
}
