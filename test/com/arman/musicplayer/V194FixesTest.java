package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * v19.4: the start-intent gate (N4), the shuffle tag pre-read plan (N2), the gain ramp and the delayed gain
 * re-apply (N2), and the chunked SongCache migration (N5). SQLite can't open in this JVM, so the migration is
 * checked through its Sink and SongCache works from memory.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class V194FixesTest {

    Context c;

    @Before public void setUp() { c = ApplicationProvider.getApplicationContext(); SongCache.clearMem(); }
    @After public void tearDown() { SongCache.clearMem(); }

    // ---------------------------------------------------------------- N4 start-intent gate
    @Test public void startGateAcceptsOnlyMediaButtonsAndTokenIntents() {
        assertTrue(PlayerService.acceptStart(Intent.ACTION_MEDIA_BUTTON, false));
        assertTrue(PlayerService.acceptStart(PlayerService.A_NEXT, true));
        assertTrue(PlayerService.acceptStart(null, true));            // our own no-action intent (onUpdateNotification)
        assertFalse(PlayerService.acceptStart(null, false));          // a stranger's empty intent
        assertFalse(PlayerService.acceptStart("com.evil.WAKE", false));
        assertFalse(PlayerService.acceptStart(PlayerService.A_TOGGLE, false));
    }

    @Test public void appIntentsCarryTheTokenAndStrangersDoNot() {
        Intent ours = PlayerService.control(c, PlayerService.A_TOGGLE);
        assertTrue(PlayerService.acceptStart(ours.getAction(), PlayerService.trusted(c, ours)));
        Intent internal = new Intent(c, PlayerService.class).putExtra(PlayerService.EXTRA_TOKEN, PlayerService.token(c));
        assertTrue(PlayerService.acceptStart(internal.getAction(), PlayerService.trusted(c, internal)));
        Intent bare = new Intent(c, PlayerService.class);
        assertFalse(PlayerService.acceptStart(bare.getAction(), PlayerService.trusted(c, bare)));
        Intent forged = new Intent(c, PlayerService.class).setAction("x.y").putExtra(PlayerService.EXTRA_TOKEN, "0123456789abcdef0123456789abcdef");
        assertFalse(PlayerService.acceptStart(forged.getAction(), PlayerService.trusted(c, forged)));
    }

    // ---------------------------------------------------------------- N2 shuffle plan
    static PlayerService.Track tr(String u) { return new PlayerService.Track(u, "", "content://media/external/audio/media/" + u, false); }

    @Test public void shufflePlanHoldsOnlyForTheSameSongAndQueue() {
        List<PlayerService.Track> q = new ArrayList<>();
        for (int i = 0; i < 5; i++) q.add(tr("s" + i));
        PlayerService.Track cur = q.get(1), nxt = q.get(3);
        assertTrue(PlayerService.planValid(q, 1, cur, 3, nxt));
        assertFalse(PlayerService.planValid(q, 2, cur, 3, nxt));       // he jumped to another song
        assertFalse(PlayerService.planValid(q, 1, cur, 1, cur));       // never the current song
        assertFalse(PlayerService.planValid(q, 1, cur, 9, nxt));       // out of range
        q.remove(0);                                                    // queue changed: positions moved
        assertFalse(PlayerService.planValid(q, 1, cur, 3, nxt));
        assertFalse(PlayerService.planValid(q, 0, null, 3, nxt));
    }

    // ---------------------------------------------------------------- N2 gain ramp
    @Test public void gainRampGlidesInsteadOfStepping() {
        assertEquals(0f, PlayerService.rampFraction(0, 300), 1e-6);
        assertEquals(0.5f, PlayerService.rampFraction(150, 300), 1e-6);
        assertEquals(1f, PlayerService.rampFraction(400, 300), 1e-6);
        assertEquals(1f, PlayerService.rampFraction(5, 0), 1e-6);
        float a = 1f, b = 0.4f, prev = a;
        for (int ms = 0; ms <= 300; ms += 16) {
            float v = PlayerService.rampValue(a, b, PlayerService.rampFraction(ms, PlayerService.GAIN_RAMP_MS));
            assertTrue("monotonic down", v <= prev + 1e-6);
            assertTrue("no step bigger than ~6%", prev - v < 0.06f);
            prev = v;
        }
        assertEquals(b, PlayerService.rampValue(a, b, 1f), 1e-6);
        assertEquals(b, PlayerService.rampValue(a, b, 7f), 1e-6);      // clamped
    }

    @Test public void delayedTagsReapplyTheRealGain() {
        PlayerService.Track t = tr("loud");
        Rg.Result before = Rg.gainFor(c, t, false);
        assertFalse(before.known);
        assertTrue("cut-only until the tags are read", before.db <= 0);
        Rg.Tags tags = new Rg.Tags(); tags.tg = -8; tags.tp = 0.9;
        SongCache.put(c, SongCache.RG, t.uri, tags.encode());          // what the background read stores
        Rg.Result after = Rg.gainFor(c, t, false);
        assertTrue(after.known);
        assertEquals(-8, after.db, 0.01);
        assertTrue(Rg.volume(after.db) < Rg.volume(before.db));
        SongCache.forgetTags(c);                                        // Rescan music: read again next time
        assertFalse(Rg.gainFor(c, t, false).known);
    }

    // ---------------------------------------------------------------- N5 chunked migration
    static class Rec implements SongCache.Sink {
        int open = 0, commits = 0, maxPerTx = 0, inTx = 0;
        final Map<String, String[]> rows = new LinkedHashMap<>();
        public void begin() { assertEquals(0, open); open++; inTx = 0; }
        public void insert(String u, String rg, String fx, long t) { assertEquals(1, open); rows.put(u, new String[]{rg, fx}); inTx++; maxPerTx = Math.max(maxPerTx, inTx); }
        public void commit() { commits++; }
        public void end() { open--; }
    }

    @Test public void migrationRunsInSmallTransactionsUpToTheCap() {
        Map<String, Object> rg = new HashMap<>(), fx = new LinkedHashMap<>();
        for (int i = 0; i < 4500; i++) rg.put("u" + i, "-3.0;x;x;x");
        fx.put("u7", "m1"); fx.put("u9", 42);                           // a non-string value is skipped
        Rec r = new Rec();
        int n = SongCache.migrateInto(r, rg, fx, 1000L);
        assertEquals(SongCache.DB_CAP, n);
        assertEquals(SongCache.DB_CAP, r.rows.size());
        assertEquals(0, r.open);
        assertTrue(r.maxPerTx <= SongCache.MIGRATE_CHUNK);
        assertEquals(SongCache.DB_CAP / SongCache.MIGRATE_CHUNK, r.commits);
        String first = r.rows.keySet().iterator().next();
        assertEquals("measured songs go first", "u7", first);
        assertEquals("m1", r.rows.get("u7")[1]);
        assertNull(r.rows.get("u9")[1]);
        assertEquals("-3.0;x;x;x", r.rows.get("u9")[0]);
    }

    @Test public void migrationOfNothingWritesNothing() {
        Rec r = new Rec();
        assertEquals(0, SongCache.migrateInto(r, new HashMap<String, Object>(), new HashMap<String, Object>(), 0));
        assertEquals(0, r.commits);
    }

    @Test public void migrationClosesTheTransactionWhenAWriteFails() {
        Rec r = new Rec() { @Override public void insert(String u, String rg, String fx, long t) { throw new IllegalStateException("disk"); } };
        Map<String, Object> rg = new HashMap<>(); rg.put("a", "x;x;x;x");
        try { SongCache.migrateInto(r, rg, new HashMap<String, Object>(), 0); fail(); } catch (IllegalStateException expected) { }
        assertEquals(0, r.open);
        assertEquals(0, r.commits);
    }
}
