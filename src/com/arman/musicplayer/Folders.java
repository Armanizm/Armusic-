package com.arman.musicplayer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * v26.0: music folders the user picks with the system folder picker. Finds songs the phone's media index missed
 * (new files, folders the index skips), and songs on Android 11+ that are only reachable this way.
 * Tags are read once per file and kept in folders_meta.json.
 */
final class Folders {
    private Folders() { }
    static final int REQ_PICK = 31;
    static final String PREF = "musicFolders";
    static final int MAX_NEW_TAGS = 400;   // per scan; the rest are read on the next scan

    static SharedPreferences p(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE); }

    static List<String> list(Context c) {
        List<String> out = new ArrayList<>();
        try { JSONArray a = new JSONArray(p(c).getString(PREF, "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); }
        catch (Exception e) { AppLog.w("Folders/list", e); }
        return out;
    }

    static void save(Context c, List<String> l) { p(c).edit().putString(PREF, new JSONArray(l).toString()).apply(); }

    static void pick(MainActivity a) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            a.startActivityForResult(i, REQ_PICK);
        } catch (Exception e) { AppLog.w("Folders/pick", e); a.toast(Tr.t("This phone has no folder picker")); }
    }

    static void onPicked(MainActivity a, Uri tree) {
        try { a.getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception e) { AppLog.w("Folders/permission", e); a.toast(Tr.t("Couldn't open that folder")); return; }
        List<String> l = list(a);
        if (!l.contains(tree.toString())) l.add(tree.toString());
        save(a, l);
        a.toast(Tr.t("Folder added, scanning"));
        a.libraryLoader.loadLocal();
    }

    static void remove(MainActivity a, String tree) {
        List<String> l = list(a);
        l.remove(tree);
        save(a, l);
        try { a.getContentResolver().releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
        a.libraryLoader.loadLocal();
    }

    /** A readable name for a picked folder: "Music/Persian" from its tree id "primary:Music/Persian". */
    static String label(String tree) {
        try {
            String id = DocumentsContract.getTreeDocumentId(Uri.parse(tree));
            int k = id.indexOf(':');
            String path = k >= 0 ? id.substring(k + 1) : id;
            return path.isEmpty() ? (k > 0 ? id.substring(0, k) : id) : path;
        } catch (Exception e) { return tree; }
    }

    static boolean isAudio(String mime, String name) {
        if (mime != null && mime.startsWith("audio/")) return true;
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".m4a") || n.endsWith(".ogg") || n.endsWith(".opus")
                || n.endsWith(".wav") || n.endsWith(".aac") || n.endsWith(".wma");
    }

    /** Title and artist from a file name like "Artist - Title.mp3", for files with no tags. */
    static String[] fromName(String name) {
        String n = name == null ? "" : name;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replace('_', ' ').trim();
        int d = n.indexOf(" - ");
        if (d > 0) return new String[]{n.substring(d + 3).trim(), n.substring(0, d).trim()};
        return new String[]{n, null};
    }

    static final class Doc { String uri, name, folder; long modified, size; }

    /** Background thread. Every audio file under the picked folders (depth-limited), skipping hidden folders. */
    static List<Doc> walk(Context c, List<String> trees) {
        List<Doc> out = new ArrayList<>();
        for (String t : trees) {
            try {
                Uri tree = Uri.parse(t);
                walk(c, tree, DocumentsContract.getTreeDocumentId(tree), label(t), 0, out);
            } catch (Throwable e) { AppLog.w("Folders/walk", e); }
        }
        return out;
    }

    private static void walk(Context c, Uri tree, String docId, String path, int depth, List<Doc> out) {
        if (depth > 8 || out.size() > 20000) return;
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE};
        List<String[]> dirs = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(kids, cols, null, null, null)) {
            if (cur == null) return;
            while (cur.moveToNext()) {
                String id = cur.getString(0), name = cur.getString(1), mime = cur.getString(2);
                if (name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) { dirs.add(new String[]{id, name}); continue; }
                if (!isAudio(mime, name)) continue;
                Doc d = new Doc();
                d.uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
                d.name = name; d.folder = path;
                d.modified = cur.isNull(3) ? 0 : cur.getLong(3);
                d.size = cur.isNull(4) ? 0 : cur.getLong(4);
                out.add(d);
            }
        } catch (Throwable e) { AppLog.w("Folders/list kids", e); }
        for (String[] dir : dirs) walk(c, tree, dir[0], path + "/" + dir[1], depth + 1, out);
    }

    /**
     * Background thread. Songs from the picked folders that the media scan did not already list
     * (matched by file name). Runs after the media scan.
     */
    static List<PlayerService.Track> scan(Context c, Set<String> knownNames, boolean hideShort, Set<String> hiddenDirs) {
        List<PlayerService.Track> out = new ArrayList<>();
        List<String> trees = list(c);
        if (trees.isEmpty()) return out;
        java.io.File metaFile = new java.io.File(c.getFilesDir(), "folders_meta.json");
        JSONObject meta;
        try {
            if (metaFile.exists()) {
                byte[] b = new byte[(int) metaFile.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(metaFile)) { Lyr.read(in, b); }
                meta = new JSONObject(new String(b, "UTF-8"));
            } else meta = new JSONObject();
        }
        catch (Throwable e) { meta = new JSONObject(); }
        JSONObject keep = new JSONObject();
        int read = 0;
        for (Doc d : walk(c, trees)) {
            if (knownNames.contains(d.name.toLowerCase(java.util.Locale.ROOT))) continue;   // already in the media scan
            if (LibraryLoader.isHidden("folder:" + d.folder, hiddenDirs)) continue;
            String key = d.uri;
            JSONArray m = meta.optJSONArray(key);
            if (m == null || m.optLong(4) != d.modified) {
                if (read >= MAX_NEW_TAGS) continue;
                read++;
                m = tags(c, d);
            }
            if (m == null) continue;
            try { keep.put(key, m); } catch (Exception ignored) { }
            long dur = m.optLong(3);
            if (hideShort && dur > 0 && dur < 30000) continue;
            String title = m.optString(0), artist = m.optString(1), album = m.optString(2);
            if (artist.isEmpty()) artist = "Unknown artist";
            if (album.isEmpty()) album = "Unknown album";
            PlayerService.Track t = new PlayerService.Track(title, artist + " • " + MainActivity.fmt(dur), d.uri, false);
            t.artist = artist; t.album = album; t.duration = dur; t.dateAdded = d.modified / 1000;
            t.folder = "folder:" + d.folder;
            t.albumId = -1;
            t.art = ImageLoader.localArt(d.uri, "");
            out.add(t);
        }
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(metaFile)) { o.write(keep.toString().getBytes("UTF-8")); }
        catch (Throwable e) { AppLog.w("Folders/meta", e); }
        return out;
    }

    /** [title, artist, album, durationMs, modified]. */
    static JSONArray tags(Context c, Doc d) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(c, Uri.parse(d.uri));
            String[] fn = fromName(d.name);
            String title = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE);
            String artist = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String album = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM);
            String dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            JSONArray a = new JSONArray();
            a.put(title == null || title.trim().isEmpty() ? fn[0] : title.trim());
            a.put(artist == null || artist.trim().isEmpty() ? (fn[1] == null ? "" : fn[1]) : artist.trim());
            a.put(album == null ? "" : album.trim());
            long ms = 0; try { ms = Long.parseLong(dur); } catch (Exception ignored) { }
            a.put(ms);
            a.put(d.modified);
            return a;
        } catch (Throwable e) {
            AppLog.w("Folders/tags", e);
            return null;
        } finally { try { r.release(); } catch (Throwable ignored) { } }
    }

    /** Settings page: the picked folders, with remove, and a button to add one. */
    static void manage(final MainActivity a) {
        final List<String> l = list(a);
        String[] items = new String[l.size() + 1];
        for (int i = 0; i < l.size(); i++) items[i] = Tr.t("Remove") + ": " + label(l.get(i));
        items[l.size()] = Tr.t("Add a music folder");
        a.new SBuilder(a).setTitle("Music folders")
                .setItems(items, (dlg, w) -> {
                    if (w == l.size()) pick(a);
                    else remove(a, l.get(w));
                }).setNegativeButton("Close", null).show();
    }
}
