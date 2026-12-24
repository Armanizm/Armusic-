package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** v16.6: one settings file -> backup JSON -> settings file again. */
public class SettingsBackupTest {

    /** An editor that writes into a plain map, like SharedPreferences after commit(). */
    static final class MapEditor implements SharedPreferences.Editor {
        final Map<String, Object> m = new HashMap<>();
        public SharedPreferences.Editor putString(String k, String v) { m.put(k, v); return this; }
        public SharedPreferences.Editor putStringSet(String k, Set<String> v) { m.put(k, new HashSet<>(v)); return this; }
        public SharedPreferences.Editor putInt(String k, int v) { m.put(k, v); return this; }
        public SharedPreferences.Editor putLong(String k, long v) { m.put(k, v); return this; }
        public SharedPreferences.Editor putFloat(String k, float v) { m.put(k, v); return this; }
        public SharedPreferences.Editor putBoolean(String k, boolean v) { m.put(k, v); return this; }
        public SharedPreferences.Editor remove(String k) { m.remove(k); return this; }
        public SharedPreferences.Editor clear() { m.clear(); return this; }
        public boolean commit() { return true; }
        public void apply() { }
    }

    static Map<String, Object> roundTrip(Map<String, ?> prefs) throws Exception {
        String saved = BackupIo.prefsJson(prefs).toString();          // what goes into the backup file
        MapEditor ed = new MapEditor();
        BackupIo.restorePrefs(new JSONObject(saved), ed);
        return ed.m;
    }

    @Test public void everyPlainTypeSurvives() throws Exception {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("resume", true);
        p.put("xfade", 6);
        p.put("autoBackupAt", 1_765_000_000_000L);
        p.put("small", 5L);                  // a long that fits an int must stay a long
        p.put("balance", -0.1f);
        p.put("speed", 1.25f);
        p.put("theme", "dark");
        p.put("json", "{\"a\":[1,2]}");
        p.put("fa", "سلام");
        assertEquals(p, roundTrip(p));
    }

    @Test public void stringSetsSurvive() throws Exception {
        Map<String, Object> p = new HashMap<>();
        p.put("offSyncDone", new HashSet<>(Arrays.asList("a|one", "b|two")));
        p.put("emptySet", new HashSet<String>());
        assertEquals(p, roundTrip(p));
    }

    @Test public void typesAreTagged() throws Exception {
        Map<String, Object> p = new HashMap<>();
        p.put("b", false); p.put("f", 0.5f);
        JSONObject o = BackupIo.prefsJson(p);
        assertEquals("b", o.getJSONObject("b").getString("t"));
        assertEquals("f", o.getJSONObject("f").getString("t"));
        assertEquals(0.5, o.getJSONObject("f").getDouble("v"), 0);
    }

    @Test public void oldBackupWithoutTypeReadsAsText() throws Exception {
        MapEditor ed = new MapEditor();
        BackupIo.restorePrefs(new JSONObject("{\"name\":{\"v\":\"x\"}}"), ed);
        assertEquals("x", ed.m.get("name"));
    }

    @Test public void backupPrefListsKeepKeysOptional() {
        assertFalse(Arrays.asList(MainActivity.BACKUP_PREFS).contains("keys"));   // API keys only when the user opts in
        assertTrue(Arrays.asList(MainActivity.RESTORE_PREFS).containsAll(Arrays.asList(MainActivity.BACKUP_PREFS)));
    }
}
