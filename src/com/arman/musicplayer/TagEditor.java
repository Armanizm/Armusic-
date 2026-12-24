package com.arman.musicplayer;

import android.Manifest;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Delete, tag editing, batch tags, cover writing, ringtone.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class TagEditor {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    TagEditor(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void confirmDelete(PlayerService.Track t) {
        if (Build.VERSION.SDK_INT >= 30) { requestDelete(t); return; }
        ma.new SBuilder(ma)
                .setTitle("Delete this song?")
                .setMessage("“" + t.title + "” will be permanently removed from your phone.")
                .setPositiveButton("Delete", (d, w) -> requestDelete(t))
                .setNegativeButton("Cancel", null).show();
    }

    void requestDelete(PlayerService.Track t) {
        ma.pendingDelete = t;
        Uri u = Uri.parse(t.uri);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.app.PendingIntent pi = MediaStore.createDeleteRequest(ma.getContentResolver(), java.util.Collections.singletonList(u));
                ma.startIntentSenderForResult(pi.getIntentSender(), 10, null, 0, 0, 0);
                return;
            }
            if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
                return;
            }
            ma.getContentResolver().delete(u, null, null);
            onDeleted(t);
        } catch (SecurityException se) {
            if (Build.VERSION.SDK_INT >= 29 && se instanceof android.app.RecoverableSecurityException) {
                try {
                    ma.startIntentSenderForResult(((android.app.RecoverableSecurityException) se).getUserAction().getActionIntent().getIntentSender(), 11, null, 0, 0, 0);
                } catch (Exception e) { ma.toast("Couldn't delete this file"); }
            } else ma.toast("Couldn't delete this file");
        } catch (Exception e) { ma.toast("Couldn't delete this file"); }
    }

    /** v20.1 multi-select delete: one system request on Android 11+; one by one below. */
    List<PlayerService.Track> pendingDeletes;

    /** v20.5 (L5): the songs waiting for the system delete dialog survive the activity being recreated
     *  (rotation, low memory) while that dialog is open; before, the list was lost and the delete never finished here. */
    static final String PENDING_KEY = "pendingDeletes";

    void saveState(android.os.Bundle out) {
        if (out == null || pendingDeletes == null || pendingDeletes.isEmpty()) return;
        out.putStringArrayList(PENDING_KEY, uris(pendingDeletes));
    }

    void restoreState(android.os.Bundle b) {
        List<PlayerService.Track> l = b == null ? null : tracks(b.getStringArrayList(PENDING_KEY));
        if (l != null && !l.isEmpty()) pendingDeletes = l;
    }

    /** Pure helpers for the saved list. */
    static java.util.ArrayList<String> uris(List<PlayerService.Track> l) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (PlayerService.Track t : l) if (t != null && t.uri != null) out.add(t.uri);
        return out;
    }

    static List<PlayerService.Track> tracks(List<String> uris) {
        if (uris == null) return null;
        List<PlayerService.Track> out = new java.util.ArrayList<>();
        for (String u : uris) if (u != null) out.add(new PlayerService.Track("", "", u, false));
        return out;
    }

    void requestDeleteMany(List<PlayerService.Track> l) {
        if (l == null || l.isEmpty()) return;
        if (l.size() == 1) { requestDelete(l.get(0)); return; }
        pendingDeletes = new java.util.ArrayList<>(l);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                List<Uri> uris = new java.util.ArrayList<>();
                for (PlayerService.Track t : l) uris.add(Uri.parse(t.uri));
                android.app.PendingIntent pi = MediaStore.createDeleteRequest(ma.getContentResolver(), uris);
                ma.startIntentSenderForResult(pi.getIntentSender(), 12, null, 0, 0, 0);
                return;
            }
            if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
                return;
            }
            int ok = 0;
            List<PlayerService.Track> done = new java.util.ArrayList<>();
            for (PlayerService.Track t : l) {
                try { if (ma.getContentResolver().delete(Uri.parse(t.uri), null, null) > 0) { ok++; done.add(t); } }
                catch (Exception e) { AppLog.w("TagEditor/deleteMany", e); }
            }
            onDeletedMany(done);
            if (ok < l.size()) ma.toast("Some files couldn't be deleted");
        } catch (Exception e) { ma.toast("Couldn't delete these files"); }
        pendingDeletes = null;
    }

    void onDeletedMany(List<PlayerService.Track> l) {
        if (l == null || l.isEmpty()) return;
        java.util.Set<String> gone = new java.util.HashSet<>();
        for (PlayerService.Track t : l) gone.add(t.uri);
        PlayerService.Track cur = PlayerService.current();
        if (cur != null && gone.contains(cur.uri)) PlayerService.send(ma, PlayerService.A_NEXT);
        List<PlayerService.Track> q = PlaybackState.get().queue();
        for (int i = q.size() - 1; i >= 0; i--)
            if (gone.contains(q.get(i).uri) && i != PlaybackState.get().index()) {
                q.remove(i);
                if (i < PlaybackState.get().index()) PlaybackState.get().setIndex(PlaybackState.get().index() - 1);
            }
        for (int i = lib.favs.size() - 1; i >= 0; i--) if (gone.contains(lib.favs.get(i).uri)) lib.favs.remove(i);
        ma.saveFavs();
        boolean plChanged = false;
        for (MainActivity.Album p : lib.playlists)
            for (int i = p.tracks.size() - 1; i >= 0; i--) if (gone.contains(p.tracks.get(i).uri)) { p.tracks.remove(i); plChanged = true; }
        if (plChanged) ma.playlistOps.savePlaylists();
        for (int i = ma.detailTracks.size() - 1; i >= 0; i--) if (gone.contains(ma.detailTracks.get(i).uri)) ma.detailTracks.remove(i);
        ma.detailAdapter.notifyDataSetChanged();
        ma.toast(Tr.on ? Tr.faDigits(String.valueOf(l.size())) + " آهنگ پاک شد" : "Deleted " + l.size() + " songs");
        ma.libraryLoader.loadLocal();
    }

    void onDeleted(PlayerService.Track t) {
        PlayerService.Track cur = PlayerService.current();
        if (cur != null && cur.uri.equals(t.uri)) PlayerService.send(ma, PlayerService.A_NEXT);
        for (int i = PlaybackState.get().queue().size() - 1; i >= 0; i--)
            if (PlaybackState.get().queue().get(i).uri.equals(t.uri) && i != PlaybackState.get().index()) {
                PlaybackState.get().queue().remove(i);
                if (i < PlaybackState.get().index()) PlaybackState.get().setIndex(PlaybackState.get().index() - 1);
            }
        for (int i = lib.favs.size() - 1; i >= 0; i--) if (lib.favs.get(i).uri.equals(t.uri)) lib.favs.remove(i);
        ma.saveFavs();
        ma.detailTracks.remove(t);
        ma.detailAdapter.notifyDataSetChanged();
        ma.toast("Deleted “" + t.title + "”");
        ma.libraryLoader.loadLocal();
    }

    // ---------- edit tags ----------
    void editTags(PlayerService.Track t) {
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        String[] cur = {t.title, t.artist.startsWith("Unknown") ? "" : t.artist, t.album.startsWith("Unknown") ? "" : t.album, "", ""};
        try (Cursor c = ma.getContentResolver().query(Uri.parse(t.uri), new String[]{MediaStore.Audio.Media.YEAR}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getInt(0) > 0) cur[3] = String.valueOf(c.getInt(0));
        } catch (Exception ignored) { AppLog.w("TagEditor/editTags", ignored); }
        String[] labels = {"Title", "Artist", "Album", "Year", "Genre"};
        EditText[] fields = new EditText[5];
        for (int i = 0; i < 5; i++) {
            TextView l = kit.text(labels[i], Ui.TEXT_SMALL, MainActivity.SUB, true);
            l.setPadding(kit.dp(4), kit.dp(10), 0, kit.dp(4));
            box.addView(l);
            fields[i] = kit.input(labels[i]);
            fields[i].setText(cur[i]);
            if (i == 3) fields[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            box.addView(fields[i]);
        }
        ScrollView sv = new ScrollView(ma);
        sv.addView(box);
        sv.setBackgroundColor(MainActivity.BG);
        ma.new SBuilder(ma)
                .setTitle("Edit tags")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    String[] vals = new String[5];
                    for (int i = 0; i < 5; i++) vals[i] = fields[i].getText().toString().trim();
                    if (vals[0].isEmpty()) { ma.toast("Title can't be empty"); return; }
                    requestEdit(t, vals);
                })
                .setNegativeButton("Cancel", null).show();
    }

    void pickCover(List<PlayerService.Track> src) {
        List<PlayerService.Track> list = new ArrayList<>();
        for (PlayerService.Track t : src) if (t.uri != null && t.uri.startsWith("content://media")) list.add(t);
        if (list.isEmpty()) { ma.toast("Only songs on your phone can get a new cover"); return; }
        ma.coverTargets = list;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try { ma.startActivityForResult(Intent.createChooser(i, "Choose a cover"), MainActivity.REQ_COVER_PICK); } catch (Exception e) { ma.toast("No gallery app available"); }
    }

    void onCoverPicked(Uri img) {
        AppExecutors.bg().execute(() -> {
            byte[] jpg = null;
            try (java.io.InputStream in = ma.getContentResolver().openInputStream(img)) {
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in);
                if (b != null) {
                    int side = Math.min(b.getWidth(), b.getHeight());
                    android.graphics.Bitmap sq = android.graphics.Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side);
                    if (side > 800) sq = android.graphics.Bitmap.createScaledBitmap(sq, 800, 800, true);
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    sq.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bo);
                    jpg = bo.toByteArray();
                }
            } catch (Throwable ignored) { AppLog.w("TagEditor/onCoverPicked", ignored); }
            final byte[] j = jpg;
            kit.ui.post(() -> {
                if (j == null || ma.coverTargets == null) { ma.toast("Couldn't open that picture"); return; }
                ma.coverJpeg = j;
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        List<Uri> us = new ArrayList<>();
                        for (PlayerService.Track t : ma.coverTargets) us.add(Uri.parse(t.uri));
                        android.app.PendingIntent pi = MediaStore.createWriteRequest(ma.getContentResolver(), us);
                        ma.startIntentSenderForResult(pi.getIntentSender(), MainActivity.REQ_COVER_WRITE, null, 0, 0, 0);
                        return;
                    }
                    if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                        ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 5);
                        ma.toast("Allow storage, then try again");
                        return;
                    }
                    writeCovers(ma.coverTargets, ma.coverJpeg);
                } catch (Exception e) { ma.toast("Couldn't edit these files"); }
            });
        });
    }

    void writeCovers(List<PlayerService.Track> list, byte[] jpg) {
        ma.toast("Saving cover…");
        AppExecutors.bg().execute(() -> {
            int ok = 0, skip = 0;
            for (PlayerService.Track t : list) {
                Uri u = Uri.parse(t.uri);
                try {
                    String mime = ma.getContentResolver().getType(u);
                    String name = "", path = null;
                    try (Cursor c = ma.getContentResolver().query(u, new String[]{MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA}, null, null, null)) {
                        if (c != null && c.moveToFirst()) { name = String.valueOf(c.getString(0)); path = c.getString(1); }
                    }
                    if (!("audio/mpeg".equals(mime) || name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3"))) { skip++; continue; }
                    byte[] data;
                    try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[65536]; int n;
                        while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 150_000_000) throw new Exception("too big"); }
                        data = bo.toByteArray();
                    }
                    byte[] out = Id3Writer.rewrite(data, new LinkedHashMap<>(), jpg);
                    try (android.os.ParcelFileDescriptor pfd = ma.getContentResolver().openFileDescriptor(u, "rwt");
                         java.io.FileOutputStream fo = new java.io.FileOutputStream(pfd.getFileDescriptor())) {
                        fo.write(out); fo.getFD().sync();
                    }
                    if (path != null) android.media.MediaScannerConnection.scanFile(ma, new String[]{path}, null, null);
                    ok++;
                } catch (Exception e) { skip++; }
            }
            final int a = ok, b = skip;
            kit.ui.post(() -> {
                ImageLoader.cache.evictAll();
                synchronized (ImageLoader.missing) { ImageLoader.missing.clear(); }
                ma.lastArt = null;
                ma.toast(a > 0 ? "New cover saved on " + a + " song" + (a > 1 ? "s" : "") + (b > 0 ? " (" + b + " non-MP3 skipped)" : "") : "Covers can only be saved into MP3 files");
                kit.ui.postDelayed(ma.libraryLoader::loadLocal, 1500);
                kit.ui.postDelayed(ma::onPlayerChanged, 1700);
            });
        });
    }

    void batchTags(List<PlayerService.Track> src) {
        List<PlayerService.Track> list = new ArrayList<>();
        for (PlayerService.Track t : src) if (t.uri != null && t.uri.startsWith("content://media")) list.add(t);
        if (list.isEmpty()) { ma.toast("Only songs on your phone can be edited"); return; }
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        TextView h = kit.text(list.size() + " songs. Leave a field empty to keep each song's own value. Titles stay as they are.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        box.addView(h);
        String[] labels = {"Artist", "Album", "Year", "Genre"};
        String[] same = {list.get(0).artist, list.get(0).album, "", ""};
        for (PlayerService.Track t : list) {
            if (same[0] != null && !same[0].equals(t.artist)) same[0] = null;
            if (same[1] != null && !same[1].equals(t.album)) same[1] = null;
        }
        EditText[] f = new EditText[4];
        for (int i = 0; i < 4; i++) {
            TextView l = kit.text(labels[i], Ui.TEXT_SMALL, MainActivity.SUB, true);
            l.setPadding(kit.dp(4), kit.dp(10), 0, kit.dp(4));
            box.addView(l);
            f[i] = kit.input(i < 2 && same[i] == null ? "Mixed • leave empty to keep" : labels[i]);
            if (same[i] != null && !same[i].startsWith("Unknown")) f[i].setText(same[i]);
            if (i == 2) f[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            box.addView(f[i]);
        }
        ScrollView sv = new ScrollView(ma);
        sv.addView(box);
        sv.setBackgroundColor(MainActivity.BG);
        ma.new SBuilder(ma).setTitle("Edit tags • " + list.size() + " songs").setView(sv)
                .setPositiveButton("Save all", (d, w) -> {
                    Map<String, String> v = new LinkedHashMap<>();
                    String[] ids = {"TPE1", "TALB", "TYER", "TCON"};
                    for (int i = 0; i < 4; i++) {
                        String x = f[i].getText().toString().trim();
                        if (x.isEmpty()) continue;
                        if (i < 2 && same[i] != null && x.equals(same[i])) continue;
                        v.put(ids[i], x);
                    }
                    if (v.isEmpty()) { ma.toast("Nothing changed"); return; }
                    ma.pendingBatch = list; ma.pendingBatchVals = v;
                    try {
                        if (Build.VERSION.SDK_INT >= 30) {
                            List<Uri> us = new ArrayList<>();
                            for (PlayerService.Track t : list) us.add(Uri.parse(t.uri));
                            android.app.PendingIntent pi = MediaStore.createWriteRequest(ma.getContentResolver(), us);
                            ma.startIntentSenderForResult(pi.getIntentSender(), 13, null, 0, 0, 0);
                            return;
                        }
                        if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                            ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 5);
                            ma.toast("Allow storage, then tap Save all again");
                            return;
                        }
                        performBatch(list, v);
                    } catch (Exception e) { ma.toast("Couldn't edit these files"); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    void performBatch(List<PlayerService.Track> list, Map<String, String> v) {
        ma.toast("Saving tags for " + list.size() + " songs…");
        AppExecutors.bg().execute(() -> {
            int ok = 0, lib = 0, fail = 0;
            for (PlayerService.Track t : list) {
                Uri u = Uri.parse(t.uri);
                try {
                    String mime = ma.getContentResolver().getType(u);
                    String name = "", path = null;
                    try (Cursor c = ma.getContentResolver().query(u, new String[]{MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA}, null, null, null)) {
                        if (c != null && c.moveToFirst()) { name = String.valueOf(c.getString(0)); path = c.getString(1); }
                    }
                    boolean mp3 = "audio/mpeg".equals(mime) || name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3");
                    if (mp3) {
                        byte[] data;
                        try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {
                            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                            byte[] buf = new byte[65536]; int n;
                            while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 150_000_000) throw new Exception("too big"); }
                            data = bo.toByteArray();
                        }
                        byte[] out = Id3Writer.rewrite(data, v);
                        try (android.os.ParcelFileDescriptor pfd = ma.getContentResolver().openFileDescriptor(u, "rwt");
                             java.io.FileOutputStream fo = new java.io.FileOutputStream(pfd.getFileDescriptor())) {
                            fo.write(out); fo.getFD().sync();
                        }
                        ok++;
                    } else lib++;
                    try {
                        android.content.ContentValues cv = new android.content.ContentValues();
                        if (v.containsKey("TPE1")) cv.put(MediaStore.Audio.Media.ARTIST, v.get("TPE1"));
                        if (v.containsKey("TALB")) cv.put(MediaStore.Audio.Media.ALBUM, v.get("TALB"));
                        if (cv.size() > 0) ma.getContentResolver().update(u, cv, null, null);
                    } catch (Exception ignored) { AppLog.w("TagEditor/performBatch", ignored); }
                    if (path != null) android.media.MediaScannerConnection.scanFile(ma, new String[]{path}, null, null);
                    if (v.containsKey("TPE1")) t.artist = v.get("TPE1");
                    if (v.containsKey("TALB")) t.album = v.get("TALB");
                    t.subtitle = t.artist + " • " + MainActivity.fmt(t.duration);
                } catch (Exception e) { fail++; }
            }
            final int a = ok, b = lib, c2 = fail;
            kit.ui.post(() -> {
                ma.toast("Saved " + a + " songs" + (b > 0 ? ", " + b + " non-MP3 updated in library only" : "") + (c2 > 0 ? ", " + c2 + " failed" : ""));
                kit.ui.postDelayed(ma.libraryLoader::loadLocal, 1500);
                ma.onPlayerChanged();
            });
        });
    }

    void requestEdit(PlayerService.Track t, String[] vals) {
        ma.pendingEdit = t; ma.pendingEditValues = vals;
        Uri u = Uri.parse(t.uri);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.app.PendingIntent pi = MediaStore.createWriteRequest(ma.getContentResolver(), java.util.Collections.singletonList(u));
                ma.startIntentSenderForResult(pi.getIntentSender(), 12, null, 0, 0, 0);
                return;
            }
            if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 5);
                return;
            }
            performEdit(t, vals);
        } catch (Exception e) { ma.toast("Couldn't edit this file"); }
    }

    void performEdit(PlayerService.Track t, String[] vals) {
        Uri u = Uri.parse(t.uri);
        AppExecutors.bg().execute(() -> {
            String msg;
            boolean fileTagsWritten = false;
            try {
                String mime = ma.getContentResolver().getType(u);
                String name = "";
                String path = null;
                try (Cursor c = ma.getContentResolver().query(u, new String[]{MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA}, null, null, null)) {
                    if (c != null && c.moveToFirst()) { name = String.valueOf(c.getString(0)); path = c.getString(1); }
                }
                boolean mp3 = "audio/mpeg".equals(mime) || name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3");
                if (mp3) {
                    byte[] data;
                    try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[65536]; int n;
                        while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 150_000_000) throw new Exception("too big"); }
                        data = bo.toByteArray();
                    }
                    byte[] out = Id3Writer.rewrite(data, Id3Writer.map(vals[0], vals[1], vals[2], vals[3], vals[4]));
                    try (android.os.ParcelFileDescriptor pfd = ma.getContentResolver().openFileDescriptor(u, "rwt");
                         java.io.FileOutputStream fo = new java.io.FileOutputStream(pfd.getFileDescriptor())) {
                        fo.write(out);
                        fo.getFD().sync();
                    }
                    fileTagsWritten = true;
                }
                try {
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(MediaStore.Audio.Media.TITLE, vals[0]);
                    if (!vals[1].isEmpty()) cv.put(MediaStore.Audio.Media.ARTIST, vals[1]);
                    if (!vals[2].isEmpty()) cv.put(MediaStore.Audio.Media.ALBUM, vals[2]);
                    ma.getContentResolver().update(u, cv, null, null);
                } catch (Exception ignored) { AppLog.w("TagEditor/performEdit", ignored); }
                if (path != null) android.media.MediaScannerConnection.scanFile(ma, new String[]{path}, null, null);
                msg = fileTagsWritten ? "Tags saved" : "Saved in your library (file tags can only be written to MP3s)";
            } catch (Exception e) {
                msg = "Couldn't save tags for this file";
            }
            final String m = msg;
            kit.ui.post(() -> {
                ma.toast(m);
                t.title = vals[0];
                if (!vals[1].isEmpty()) t.artist = vals[1];
                if (!vals[2].isEmpty()) t.album = vals[2];
                t.subtitle = t.artist + " • " + MainActivity.fmt(t.duration);
                kit.ui.postDelayed(ma.libraryLoader::loadLocal, 1200);
                ma.onPlayerChanged();
            });
        });
    }

    // ---------- v17.7: tag-fix review, many songs with their own values, one permission ----------
    /** Android 11+: one system dialog for all ticked songs. Android 10: the old path (files Armusic did not
     *  create can fail and are listed as errors). Android 9 and below: storage permission as before. */
    void requestFix(List<TagFixPlan.Proposal> list, java.util.function.Consumer<List<TagFixPlan.Proposal>> done) {
        if (list == null || list.isEmpty()) { ma.toast("Nothing changed"); return; }
        ma.pendingFix = list; ma.pendingFixDone = done;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                List<Uri> us = new ArrayList<>();
                for (TagFixPlan.Proposal p : list) us.add(Uri.parse(p.uri));
                android.app.PendingIntent pi = MediaStore.createWriteRequest(ma.getContentResolver(), us);
                ma.startIntentSenderForResult(pi.getIntentSender(), MainActivity.REQ_FIX_WRITE, null, 0, 0, 0);
                return;
            }
            if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, MainActivity.REQ_FIX_PERM);
                return;
            }
            ma.pendingFix = null;
            performFix(list, done);
        } catch (Exception e) { ma.pendingFix = null; ma.toast("Couldn't edit these files"); }
    }

    /** Writes each song's own values (same writing steps as performEdit), then reports once. */
    void performFix(List<TagFixPlan.Proposal> list, java.util.function.Consumer<List<TagFixPlan.Proposal>> done) {
        final List<TagFixPlan.Proposal> work = new ArrayList<>(list);
        AppExecutors.bg().execute(() -> {
            for (TagFixPlan.Proposal p : work) {
                p.error = null;
                String[] vals = TagFixPlan.values(p);
                if (vals[0].isEmpty()) { p.error = "Title can't be empty"; continue; }
                Uri u = Uri.parse(p.uri);
                try {
                    String mime = ma.getContentResolver().getType(u);
                    String name = "", path = null;
                    try (Cursor c = ma.getContentResolver().query(u, new String[]{MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA}, null, null, null)) {
                        if (c != null && c.moveToFirst()) { name = String.valueOf(c.getString(0)); path = c.getString(1); }
                    }
                    boolean mp3 = "audio/mpeg".equals(mime) || name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3");
                    if (mp3) {
                        byte[] data;
                        try (java.io.InputStream in = ma.getContentResolver().openInputStream(u)) {
                            if (in == null) throw new java.io.IOException("open");
                            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                            byte[] buf = new byte[65536]; int n;
                            while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 150_000_000) throw new Exception("too big"); }
                            data = bo.toByteArray();
                        }
                        byte[] out = Id3Writer.rewrite(data, Id3Writer.map(vals[0], vals[1], vals[2], vals[3], vals[4]));
                        try (android.os.ParcelFileDescriptor pfd = ma.getContentResolver().openFileDescriptor(u, "rwt");
                             java.io.FileOutputStream fo = new java.io.FileOutputStream(pfd.getFileDescriptor())) {
                            fo.write(out); fo.getFD().sync();
                        }
                    }
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(MediaStore.Audio.Media.TITLE, vals[0]);
                    if (!vals[1].isEmpty()) cv.put(MediaStore.Audio.Media.ARTIST, vals[1]);
                    if (!vals[2].isEmpty()) cv.put(MediaStore.Audio.Media.ALBUM, vals[2]);
                    try { ma.getContentResolver().update(u, cv, null, null); }
                    catch (Exception e) { if (!mp3) throw e; AppLog.w("TagEditor:fix", e); }
                    if (path != null) android.media.MediaScannerConnection.scanFile(ma, new String[]{path}, null, null);
                } catch (SecurityException se) {
                    p.error = "No permission to change this file";
                } catch (Exception e) {
                    p.error = "too big".equals(e.getMessage()) ? "File is too large" : "Couldn't save tags for this file";
                }
            }
            kit.ui.post(() -> {
                for (TagFixPlan.Proposal p : work) {
                    if (p.error != null || !(p.track instanceof PlayerService.Track)) continue;
                    PlayerService.Track t = (PlayerService.Track) p.track;
                    String[] vals = TagFixPlan.values(p);
                    t.title = vals[0];
                    if (!vals[1].isEmpty()) t.artist = vals[1];
                    if (!vals[2].isEmpty()) t.album = vals[2];
                    t.subtitle = t.artist + " • " + MainActivity.fmt(t.duration);
                }
                kit.ui.postDelayed(ma.libraryLoader::loadLocal, 1200);
                ma.onPlayerChanged();
                if (done != null) done.accept(work);
            });
        });
    }

    void setRingtone(PlayerService.Track t) {
        if (!android.provider.Settings.System.canWrite(ma)) {
            ma.pendingRingtone = t;
            ma.toast("Allow Armusic to modify system settings, then come back");
            try {
                ma.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ma.getPackageName())));
            } catch (Exception e) { ma.toast("Couldn't open that setting"); }
            return;
        }
        try {
            android.media.RingtoneManager.setActualDefaultRingtoneUri(ma, android.media.RingtoneManager.TYPE_RINGTONE, Uri.parse(t.uri));
            ma.toast("“" + t.title + "” is now your ringtone");
        } catch (Exception e) { ma.toast("Couldn't set ringtone on this phone"); }
    }
}
