package com.arman.musicplayer;

import android.content.Intent;
import android.content.ContentUris;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * M3U import/export and settings backup/restore.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class BackupIo {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    BackupIo(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void writeM3u(Uri u, MainActivity.Album p) {
        Map<String, PlayerService.Track> byUri = new java.util.HashMap<>();
        for (PlayerService.Track t : lib.allLocal) byUri.put(t.uri, t);
        int[] counts = new int[2];
        StringBuilder sb = new StringBuilder(m3uText(p.name, p.tracks, byUri, counts));
        int n = counts[0], skipped = counts[1];
        try (java.io.OutputStream o = ma.getContentResolver().openOutputStream(u)) {
            o.write(sb.toString().getBytes("UTF-8"));
            ma.toast("Exported " + n + " songs" + (skipped > 0 ? " (" + skipped + " preview-only songs skipped)" : ""));
        } catch (Exception e) { ma.toast("Couldn't save the file"); }
    }

    /** v16.6 (moved out of writeM3u unchanged, for tests): the exported .m3u text. counts[0] = songs written,
     *  counts[1] = songs skipped (online previews with no file or http link). */
    static String m3uText(String name, List<PlayerService.Track> tracks, Map<String, PlayerService.Track> byUri, int[] counts) {
        StringBuilder sb = new StringBuilder("#EXTM3U\n#PLAYLIST:" + name + "\n");
        int n = 0, skipped = 0;
        for (PlayerService.Track t : tracks) {
            PlayerService.Track loc = byUri.get(t.uri);
            String line = loc != null && loc.path != null ? loc.path : (t.uri != null && t.uri.startsWith("http") ? t.uri : null);
            if (line == null) { skipped++; continue; }
            String ar = t.artist == null || t.artist.isEmpty() ? "" : t.artist + " - ";
            sb.append("#EXTINF:").append(t.duration > 0 ? t.duration / 1000 : -1).append(',').append(ar).append(t.title).append('\n').append(line).append('\n');
            n++;
        }
        counts[0] = n; counts[1] = skipped;
        return sb.toString();
    }

    interface FilePath { String of(String fileUri); }

    /** v16.6 (moved out of readM3u unchanged, for tests): the songs of an .m3u, matched to the library by full path
     *  (byPath, lower case) or else by file name (byFile). name[0] is replaced by a #PLAYLIST: line; missing[0] counts
     *  entries not on this phone. */
    static List<PlayerService.Track> parseM3u(java.io.BufferedReader r, Map<String, PlayerService.Track> byPath, Map<String, PlayerService.Track> byFile,
                                             FilePath fileUri, String[] name, int[] missing) throws java.io.IOException {
        List<PlayerService.Track> out = new ArrayList<>();
        String line, info = null;
        while ((line = r.readLine()) != null) {
            line = line.replace("\uFEFF", "").trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#PLAYLIST:")) { name[0] = line.substring(10).trim(); continue; }
            if (line.startsWith("#EXTINF")) { int k = line.indexOf(','); info = k > 0 ? line.substring(k + 1).trim() : null; continue; }
            if (line.startsWith("#")) continue;
            if (line.startsWith("http://") || line.startsWith("https://")) {
                String title = info != null && !info.isEmpty() ? info : line.substring(line.lastIndexOf('/') + 1);
                PlayerService.Track t = new PlayerService.Track(title, "Stream", line, false);
                out.add(t); info = null; continue;
            }
            String path = line.replace('\\', '/');
            if (path.startsWith("file://")) path = fileUri.of(path);
            PlayerService.Track t = path == null ? null : byPath.get(path.toLowerCase(java.util.Locale.ROOT));
            if (t == null && path != null) t = byFile.get(path.substring(path.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT));
            if (t != null) out.add(t); else missing[0]++;
            info = null;
        }
        return out;
    }

    void readM3u(Uri u) {
        AppExecutors.bg().execute(() -> {
            String name = "Imported";
            try (Cursor c = ma.getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0).replaceAll("(?i)\\.m3u8?$", "");
            } catch (Exception ignored) { AppLog.w("BackupIo/readM3u", ignored); }
            Map<String, PlayerService.Track> byPath = new java.util.HashMap<>(), byFile = new java.util.HashMap<>();
            for (PlayerService.Track t : lib.localSnap.get()) if (t.path != null) {   // v19.1: background-safe copy
                byPath.put(t.path.toLowerCase(java.util.Locale.ROOT), t);
                byFile.put(t.path.substring(t.path.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT), t);
            }
            List<PlayerService.Track> out = new ArrayList<>();
            int missing = 0;
            String[] nameBox = {name};
            int[] missBox = new int[1];
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(ma.getContentResolver().openInputStream(u), "UTF-8"))) {
                out.addAll(parseM3u(r, byPath, byFile, fu -> Uri.parse(fu).getPath(), nameBox, missBox));
                name = nameBox[0]; missing = missBox[0];
            } catch (Exception e) { kit.ui.post(() -> ma.toast("Couldn't read that file")); return; }
            final String fn = name; final int miss = missing;
            kit.ui.post(() -> {
                if (out.isEmpty()) { ma.toast(miss > 0 ? "None of these songs are on this phone" : "That playlist is empty"); return; }
                String nm = fn;
                for (int k = 2; ma.playlistOps.findPlaylist(nm) != null; k++) nm = fn + " (" + k + ")";
                MainActivity.Album a = ma.playlistOps.createPlaylist(nm);
                a.tracks.addAll(out);
                ma.playlistOps.savePlaylists(); ma.libraryScreen.filterLibrary();
                ma.toast("Imported “" + nm + "” • " + out.size() + " songs" + (miss > 0 ? ", " + miss + " not found" : ""));
            });
        });
    }

    void startExport() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "armusic-backup-" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date()) + ".json");
        try { ma.startActivityForResult(i, MainActivity.REQ_EXPORT); } catch (Exception e) { ma.toast("No file picker available"); }
    }

    void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { ma.startActivityForResult(i, MainActivity.REQ_IMPORT); } catch (Exception e) { ma.toast("No file picker available"); }
    }

    void doExport(Uri u) { doExport(u, false); }

    /** v8.8: a weekly backup to Download/Armusic that survives uninstalling the app. */
    void autoBackup() {
        if (Build.VERSION.SDK_INT < 29) return;
        if (!ma.prefs.getBoolean("autoBackup", true)) return;
        long last = ma.prefs.getLong("autoBackupAt", 0);
        if (System.currentTimeMillis() - last < 7L * 86400000L) return;
        ma.net.execute(() -> {
            try {
                android.content.ContentResolver cr = ma.getContentResolver();
                Uri coll = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                String name = "armusic-autobackup.json";
                Uri target = null;
                try (android.database.Cursor c = cr.query(coll, new String[]{android.provider.MediaStore.MediaColumns._ID},
                        android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{name}, null)) {
                    if (c != null && c.moveToFirst()) target = android.content.ContentUris.withAppendedId(coll, c.getLong(0));
                }
                if (target == null) {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
                    v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Armusic");
                    target = cr.insert(coll, v);
                }
                if (target != null && doExport(target, true)) ma.prefs.edit().putLong("autoBackupAt", System.currentTimeMillis()).apply();
            } catch (Exception x11) { AppLog.w("autoBackup", x11); }
        });
    }

    boolean doExport(Uri u, boolean quiet) {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "Armusic"); root.put("version", 2);
            List<String> names = new ArrayList<>(java.util.Arrays.asList(MainActivity.BACKUP_PREFS));
            if (ma.prefs.getBoolean("backupKeys", false)) names.add("keys");
            for (String name : names) {
                root.put(name, prefsJson(ma.getSharedPreferences(name, MainActivity.MODE_PRIVATE).getAll()));
            }
            // v11.0: favorites, playlists, stats and the taste cache now live in the SQLite store
            JSONObject st = new JSONObject();
            for (Map.Entry<String, String> e : Store.all(ma).entrySet()) {
                String pn = e.getKey().substring(0, Math.max(0, e.getKey().indexOf('/')));
                if (names.contains(pn)) st.put(e.getKey(), e.getValue());
            }
            root.put("store", st);
            try (java.io.OutputStream os = ma.getContentResolver().openOutputStream(u, "wt")) {   // v17.5: closed on error too
                if (os == null) throw new java.io.IOException("no stream");
                os.write(root.toString().getBytes("UTF-8"));
            }
            if (!quiet) ma.toast("Backup saved: playlists, favorites, your taste, stats and settings");
            return true;
        } catch (Exception e) { if (!quiet) ma.toast("Backup failed"); return false; }
    }

    /** One settings file as backup JSON: {key: {"t": type, "v": value}}.
     *  v16.6: string sets ("ss", a JSON array) are kept too; before they were left out, so a restore lost them. */
    static JSONObject prefsJson(Map<String, ?> all) throws org.json.JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            Object v = e.getValue();
            JSONObject w = new JSONObject();
            if (v instanceof Boolean) w.put("t", "b");
            else if (v instanceof Integer) w.put("t", "i");
            else if (v instanceof Long) w.put("t", "l");
            else if (v instanceof Float) w.put("t", "f");
            else if (v instanceof String) w.put("t", "s");
            else if (v instanceof java.util.Set) {
                org.json.JSONArray a = new org.json.JSONArray();
                for (Object x : (java.util.Set<?>) v) if (x instanceof String) a.put(x);
                w.put("t", "ss"); w.put("v", a); o.put(e.getKey(), w);
                continue;
            }
            else continue;
            w.put("v", v instanceof Float ? (double) (Float) v : v);
            o.put(e.getKey(), w);
        }
        return o;
    }

    /** Puts a prefsJson() object back into an editor (the caller clears and commits). */
    static void restorePrefs(JSONObject o, SharedPreferences.Editor ed) throws org.json.JSONException {
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject w = o.getJSONObject(k);
            switch (w.optString("t")) {
                case "b": ed.putBoolean(k, w.getBoolean("v")); break;
                case "i": ed.putInt(k, w.getInt("v")); break;
                case "l": ed.putLong(k, w.getLong("v")); break;
                case "f": ed.putFloat(k, (float) w.getDouble("v")); break;
                case "ss": {
                    org.json.JSONArray a = w.getJSONArray("v");
                    java.util.Set<String> set = new java.util.HashSet<>();
                    for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
                    ed.putStringSet(k, set);
                    break;
                }
                default: ed.putString(k, w.getString("v"));
            }
        }
    }

    void doImport(Uri u) {
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {   // v17.5: closed on error too
                if (in == null) throw new java.io.IOException("no stream");
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            JSONObject root = new JSONObject(bo.toString("UTF-8"));
            if (!"Armusic".equals(root.optString("app"))) { ma.toast("That's not an Armusic backup"); return; }
            List<String> restored = new ArrayList<>();
            for (String name : MainActivity.RESTORE_PREFS) {
                JSONObject o = root.optJSONObject(name);
                if (o == null) continue;
                restored.add(name);
                SharedPreferences.Editor ed = ma.getSharedPreferences(name, MainActivity.MODE_PRIVATE).edit().clear();
                restorePrefs(o, ed);
                ed.apply();   // v18.0: in-memory at once, so recreate() below already sees it; disk write is async
            }
            // v11.0: blobs go back into the store. Old backups (v1) carry them inside the prefs, so take them from there.
            for (String name : restored) Store.clearPrefix(ma, name);
            Store.migrate(ma, true);
            JSONObject st = root.optJSONObject("store");
            if (st != null) for (java.util.Iterator<String> it = st.keys(); it.hasNext(); ) {
                String k = it.next();
                String pn = k.substring(0, Math.max(0, k.indexOf('/')));
                if (restored.contains(pn)) Store.put(ma, k, st.optString(k));
            }
            ma.prefs.edit().putBoolean(Relink.PENDING, true).apply();   // v20.5: next scan relinks songs whose id changed
            ma.toast("Backup restored");
            ma.recreate();
        } catch (Exception e) { ma.toast("Couldn't read that backup"); }
    }
}
