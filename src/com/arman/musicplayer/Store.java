package com.arman.musicplayer;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v11.0: a small SQLite key-value store for the big JSON blobs that used to sit in SharedPreferences
 * (favorites, playlists, play stats, the taste cache). SharedPreferences rewrites its whole XML file on
 * every change and keeps everything in memory, which got slow and risky as these grew to hundreds of KB.
 *
 * Keys are "prefsName/key" (for example "stats/counts"). Reads come from an in-memory copy; writes update
 * the copy at once and reach the database in order on one background thread.
 */
final class Store extends SQLiteOpenHelper {
    /** Blobs that live here now, as prefsName/key. Anything else stays in SharedPreferences. */
    static final String[] MOVED = {
            "ui/favs", "ui/playlists",
            "stats/counts", "stats/last", "stats/artists", "stats/hours", "stats/pairs", "stats/dlog", "stats/days", "stats/skips",
            "taste/artists4"};

    private static volatile Store inst;
    private static final Map<String, String> mem = new ConcurrentHashMap<>();
    private static final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "armusic-store"); t.setPriority(Thread.MIN_PRIORITY); return t;
    });
    private static final String NULL = "\u0000";   // marks a removed key in the memory copy

    private Store(Context c) {
        super(c.getApplicationContext(), "armusic.db", null, 2);
        // v19.4: write-ahead log, so a main-thread read (SongCache.get on the play path) never waits behind a
        // long write on the writer thread (the one-time SongCache migration, a big taste save).
        try { setWriteAheadLoggingEnabled(true); } catch (Throwable e) { AppLog.w("Store WAL", e); }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS kv(k TEXT PRIMARY KEY, v TEXT)");
        // v18.9: per-song volume data (ReplayGain tags, measured start/loudness), see SongCache. Not loaded into memory.
        db.execSQL("CREATE TABLE IF NOT EXISTS songfx(u TEXT PRIMARY KEY, rg TEXT, fx TEXT, t INTEGER)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { onCreate(db); }

    /** v18.9: the database itself (for SongCache's own table), or null when it can't open. Opens the store if needed. */
    static SQLiteDatabase db(Context c) {
        try { return open(c).getWritableDatabase(); } catch (Exception e) { AppLog.w("Store.db", e); return null; }
    }

    /** v18.9: runs [r] on the store's single, ordered writer thread. */
    static void write(Runnable r) { writer.execute(r); }

    /** v12: wait (up to 2 s) for queued writes, so closing the app can't lose a playlist or taste change. */
    static void flush() {
        try { writer.submit(() -> { }).get(2, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { AppLog.w("Store.flush", e); }
    }

    static Store open(Context c) {
        Store s = inst;
        if (s != null) return s;
        synchronized (Store.class) {
            if (inst == null) {
                Store n = new Store(c);
                try {
                    SQLiteDatabase db = n.getWritableDatabase();
                    try (Cursor cu = db.rawQuery("SELECT k, v FROM kv", null)) {
                        while (cu.moveToNext()) mem.put(cu.getString(0), cu.getString(1) == null ? "" : cu.getString(1));
                    }
                } catch (Exception e) { AppLog.w(c, "Store open", e); }
                inst = n;
                migrate(c, false);
            }
            return inst;
        }
    }

    static boolean moved(String prefs, String key) {
        String k = prefs + "/" + key;
        for (String m : MOVED) if (m.equals(k)) return true;
        return false;
    }

    /** One-time move from SharedPreferences. force: a restored old backup put the blobs back in prefs, take them again. */
    static synchronized void migrate(Context c, boolean force) {
        open(c);
        if (!force && "1".equals(mem.get("_migrated"))) return;
        int n = 0;
        for (String m : MOVED) {
            int sl = m.indexOf('/');
            SharedPreferences sp = c.getSharedPreferences(m.substring(0, sl), Context.MODE_PRIVATE);
            String key = m.substring(sl + 1);
            String v = null;
            try { v = sp.getString(key, null); } catch (Exception ignored) { AppLog.w("Store/migrate", ignored); }
            if (v == null) continue;
            // only overwrite when the store doesn't have it yet, or a restore asks for it
            if (force || !mem.containsKey(m)) { putNow(c, m, v); n++; }
            sp.edit().remove(key).apply();   // v18.0: the value is already in the store (putNow); a lost removal just re-migrates
        }
        putNow(c, "_migrated", "1");
        if (n > 0) AppLog.i(c, "Store: moved " + n + " blobs out of prefs");
    }

    /** Synchronous write, used by the migration so nothing is lost if the app dies right after. */
    private static void putNow(Context c, String k, String v) {
        mem.put(k, v);
        try {
            ContentValues cv = new ContentValues();
            cv.put("k", k); cv.put("v", v);
            inst.getWritableDatabase().insertWithOnConflict("kv", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (Exception e) { AppLog.w(c, "Store write", e); }
    }

    static String get(Context c, String k, String def) {
        open(c);
        String v = mem.get(k);
        return v == null || NULL.equals(v) ? def : v;
    }

    static void put(Context c, final String k, final String v) {
        if (v == null) { remove(c, k); return; }
        final Store s = open(c);
        mem.put(k, v);
        final Context app = c.getApplicationContext();
        writer.execute(() -> {
            // the newest value wins: skip writes that a later put already replaced
            if (!v.equals(mem.get(k))) return;
            try {
                ContentValues cv = new ContentValues();
                cv.put("k", k); cv.put("v", v);
                s.getWritableDatabase().insertWithOnConflict("kv", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Exception e) { AppLog.w(app, "Store put " + k, e); }
        });
    }

    static void remove(Context c, final String k) {
        final Store s = open(c);
        mem.put(k, NULL);
        final Context app = c.getApplicationContext();
        writer.execute(() -> {
            if (!NULL.equals(mem.get(k))) return;   // put back since
            try { s.getWritableDatabase().delete("kv", "k=?", new String[]{k}); } catch (Exception e) { AppLog.w(app, "Store remove", e); }
        });
    }

    /** Removes every key under "prefsName/". */
    static synchronized void clearPrefix(Context c, String prefs) {
        Store s = open(c);
        for (String k : new java.util.ArrayList<>(mem.keySet())) if (k.startsWith(prefs + "/")) mem.put(k, NULL);
        try { s.getWritableDatabase().delete("kv", "k LIKE ?", new String[]{prefs + "/%"}); } catch (Exception e) { AppLog.w(c, "Store clear", e); }
    }

    /** Every stored blob (for backups). */
    static Map<String, String> all(Context c) {
        open(c);
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, String> e : mem.entrySet())
            if (!e.getKey().startsWith("_") && !NULL.equals(e.getValue())) out.put(e.getKey(), e.getValue());
        return out;
    }

    static long bytes(Context c) {
        long n = 0;
        for (String v : all(c).values()) n += v.length();
        return n;
    }
}
