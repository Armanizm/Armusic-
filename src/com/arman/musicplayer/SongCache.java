package com.arman.musicplayer;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * v18.9 Per-song volume data in one bounded place, instead of the two SharedPreferences files "rg" (ReplayGain
 * tags) and "fx2" (measured start / loudness) that grew by one key per song forever, were loaded whole on first
 * use (on the play path) and rewritten whole on every change.
 *
 * Now: a table in the existing armusic.db (songfx: uri, rg, fx, time written) capped at DB_CAP rows (oldest
 * written go first), and an in-memory LRU of MEM_CAP songs in front of it. Lookups are one indexed row;
 * writes go through Store's ordered writer thread. When the database can't open (tests, a broken file) it
 * works from memory only.
 */
final class SongCache {
    private SongCache() {}

    static final int MEM_CAP = 600, DB_CAP = 4000, PRUNE_EVERY = 200;
    static final int RG = 0, FX = 1;

    /** Access-ordered map that drops its least recently used entry above [cap]. */
    static final class Lru<K, V> extends LinkedHashMap<K, V> {
        final int cap;
        Lru(int cap) { super(16, 0.75f, true); this.cap = cap; }
        @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) { return size() > cap; }
    }

    /** uri -> {rg, fx}; a null slot = not stored. An entry means the database was already asked. */
    private static final Lru<String, String[]> mem = new Lru<>(MEM_CAP);
    private static int writes = 0;
    private static volatile boolean migrated = false;

    static String get(Context c, int kind, String uri) {
        if (uri == null) return null;
        synchronized (mem) {
            String[] v = mem.get(uri);
            if (v != null) return v[kind];
        }
        String[] v = new String[2];
        SQLiteDatabase db = c == null ? null : Store.db(c);
        if (db != null) {
            try (Cursor cu = db.rawQuery("SELECT rg, fx FROM songfx WHERE u=?", new String[]{uri})) {
                if (cu.moveToFirst()) { v[0] = cu.getString(0); v[1] = cu.getString(1); }
            } catch (Exception e) { AppLog.w("SongCache get", e); }
        }
        synchronized (mem) {
            String[] had = mem.get(uri);   // a put may have landed meanwhile; it wins
            if (had != null) return had[kind];
            mem.put(uri, v);
        }
        return v[kind];
    }

    static boolean has(Context c, int kind, String uri) { return get(c, kind, uri) != null; }

    /** v20.2: true when [uri] is in the memory cache, so get() will not touch the database. Any thread. */
    static boolean inMem(String uri) {
        if (uri == null) return false;
        synchronized (mem) { return mem.containsKey(uri); }
    }

    /**
     * v20.2: fills the memory cache with the newest rows (up to MEM_CAP) on a background thread, so the song a
     * Bluetooth button or a restore starts usually finds its gain in memory. Rows already in memory win.
     */
    static void warm(Context ctx) {
        if (ctx == null) return;
        final Context app = ctx.getApplicationContext();
        AppExecutors.io().execute(() -> {
            SQLiteDatabase db = Store.db(app);
            if (db == null) return;
            java.util.List<String[]> rows = new java.util.ArrayList<>();
            try (Cursor cu = db.rawQuery("SELECT u, rg, fx FROM songfx ORDER BY t DESC LIMIT " + MEM_CAP, null)) {
                while (cu.moveToNext()) rows.add(new String[]{cu.getString(0), cu.getString(1), cu.getString(2)});
            } catch (Exception e) { AppLog.w("SongCache warm", e); return; }
            synchronized (mem) {
                for (int i = rows.size() - 1; i >= 0; i--) {   // oldest first, so the newest end up most recent
                    String[] r = rows.get(i);
                    if (r[0] != null && !mem.containsKey(r[0]) && mem.size() < MEM_CAP) mem.put(r[0], new String[]{r[1], r[2]});
                }
            }
        });
    }

    static void put(Context c, final int kind, final String uri, final String value) {
        if (uri == null || value == null) return;
        get(c, kind, uri);   // make sure the other slot is known, so the row write keeps it
        final String rg, fx;
        synchronized (mem) {
            String[] v = mem.get(uri);
            if (v == null) { v = new String[2]; mem.put(uri, v); }
            v[kind] = value;
            rg = v[0]; fx = v[1];
            writes++;
        }
        final boolean prune = writes % PRUNE_EVERY == 0;
        if (c == null) return;
        final Context app = c.getApplicationContext();
        Store.write(() -> {
            SQLiteDatabase db = Store.db(app);
            if (db == null) return;
            try {
                ContentValues cv = new ContentValues();
                cv.put("u", uri); cv.put("rg", rg); cv.put("fx", fx); cv.put("t", System.currentTimeMillis());
                db.insertWithOnConflict("songfx", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                if (prune) prune(db);
            } catch (Exception e) { AppLog.w("SongCache put", e); }
        });
    }

    /** Keeps the newest DB_CAP rows. */
    static void prune(SQLiteDatabase db) {
        db.execSQL("DELETE FROM songfx WHERE u NOT IN (SELECT u FROM songfx ORDER BY t DESC LIMIT " + DB_CAP + ")");
    }

    static int memSize() { synchronized (mem) { return mem.size(); } }
    static void clearMem() { synchronized (mem) { mem.clear(); writes = 0; } }

    /** Forgets everything (Settings › clear caches and tests). */
    static void clear(Context c) {
        clearMem();
        if (c == null) return;
        final Context app = c.getApplicationContext();
        Store.write(() -> { SQLiteDatabase db = Store.db(app); if (db != null) try { db.delete("songfx", null, null); } catch (Exception e) { AppLog.w("SongCache clear", e); } });
    }

    /** v19.4: rows per migration transaction; the writer pauses between them so other database work gets in. */
    static final int MIGRATE_CHUNK = 200;

    /** Where migrated rows go: the database on the phone, a recorder in tests (no native SQLite there). */
    interface Sink {
        void begin();
        /** Insert unless the song already has a row (a newer value written since 18.9 wins). */
        void insert(String uri, String rg, String fx, long t);
        void commit();
        void end();
    }

    static final class DbSink implements Sink {
        final SQLiteDatabase db;
        DbSink(SQLiteDatabase db) { this.db = db; }
        public void begin() { db.beginTransaction(); }
        public void insert(String u, String rg, String fx, long t) {
            ContentValues cv = new ContentValues();
            cv.put("u", u); cv.put("rg", rg); cv.put("fx", fx); cv.put("t", t);
            db.insertWithOnConflict("songfx", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        }
        public void commit() { db.setTransactionSuccessful(); }
        public void end() { db.endTransaction(); }
    }

    /**
     * v19.4 The migration itself: songs with a measurement first, then tag-only ones, at most DB_CAP, in
     * transactions of MIGRATE_CHUNK rows (was one transaction for all of them, which could hold the database
     * while the first song of the first launch after the update looked up its gain). Values that are not
     * strings are skipped. Returns the number of rows written.
     */
    static int migrateInto(Sink sink, Map<String, ?> rg, Map<String, ?> fx, long now) {
        java.util.Set<String> uris = new java.util.LinkedHashSet<>(fx.keySet());
        uris.addAll(rg.keySet());
        java.util.Iterator<String> it = uris.iterator();
        int n = 0;
        while (it.hasNext() && n < DB_CAP) {
            sink.begin();
            try {
                for (int k = 0; k < MIGRATE_CHUNK && it.hasNext() && n < DB_CAP; k++) {
                    String u = it.next();
                    Object a = rg.get(u), b = fx.get(u);
                    sink.insert(u, a instanceof String ? (String) a : null, b instanceof String ? (String) b : null, now - n);
                    n++;
                }
                sink.commit();
            } finally { sink.end(); }
            if (it.hasNext() && n < DB_CAP) Thread.yield();
        }
        return n;
    }

    /** v19.4: Rescan music forgets the cached ReplayGain tags (a file may have been re-tagged), so they are read
     *  again on next play. Measured loudness/start (fx) is kept: measuring again is slow and the audio is the same. */
    static void forgetTags(Context c) {
        synchronized (mem) { for (String[] v : mem.values()) v[RG] = null; }
        if (c == null) return;
        final Context app = c.getApplicationContext();
        Store.write(() -> {
            SQLiteDatabase db = Store.db(app);
            if (db == null) return;
            try {
                db.execSQL("UPDATE songfx SET rg=NULL");
                db.execSQL("DELETE FROM songfx WHERE rg IS NULL AND fx IS NULL");
            } catch (Exception e) { AppLog.w("SongCache forgetTags", e); }
        });
    }

    /**
     * One-time move of the old "rg" and "fx2" prefs into the table (newest-looking first is unknowable, so at most
     * DB_CAP of them), then the old files are emptied. Runs on the writer thread; until it is done a song just
     * looks unmeasured, which is harmless (tags are re-read, the start is measured again).
     */
    static void migrate(Context c) {
        if (migrated || c == null) return;
        migrated = true;
        final Context app = c.getApplicationContext();
        Store.write(() -> {
            try {
                SharedPreferences ui = app.getSharedPreferences("ui", Context.MODE_PRIVATE);
                if (ui.getBoolean("songCacheV1", false)) return;
                SQLiteDatabase db = Store.db(app);
                if (db == null) return;   // keep the old files until the database works
                SharedPreferences rgp = app.getSharedPreferences("rg", Context.MODE_PRIVATE);
                SharedPreferences fxp = app.getSharedPreferences("fx2", Context.MODE_PRIVATE);
                int n = migrateInto(new DbSink(db), rgp.getAll(), fxp.getAll(), System.currentTimeMillis());
                rgp.edit().clear().apply();
                fxp.edit().clear().apply();
                ui.edit().putBoolean("songCacheV1", true).apply();
                if (n > 0) AppLog.i(app, "SongCache: moved " + n + " songs out of prefs");
            } catch (Exception e) { AppLog.w("SongCache migrate", e); }
        });
    }
}
