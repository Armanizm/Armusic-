package com.arman.musicplayer;

import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decades / genres pickers and the speed & pitch dialog.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class PickerDialogs {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    PickerDialogs(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void showDecades() {
        AppExecutors.bg().execute(() -> {
            Map<String, PlayerService.Track> byUri = new java.util.HashMap<>();
            for (PlayerService.Track t : lib.localSnap.get()) byUri.put(t.uri, t);   // v19.1: not allLocal (main thread only)
            Map<Integer, List<PlayerService.Track>> g = new java.util.TreeMap<>(java.util.Collections.reverseOrder());
            Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            for (PlayerService.Track t : lib.localSnap.get())   // v20.0: the scan already read the year
                if (t.year >= 1900 && t.year <= 2100) g.computeIfAbsent(t.year / 10 * 10, k -> new ArrayList<>()).add(t);
            if (g.isEmpty()) try (Cursor c = ma.getContentResolver().query(base, new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.YEAR}, null, null, null)) {
                if (c != null) while (c.moveToNext()) {
                    int y = c.getInt(1);
                    if (y < 1900 || y > 2100) continue;
                    PlayerService.Track t = byUri.get(ContentUris.withAppendedId(base, c.getLong(0)).toString());
                    if (t == null) continue;
                    int dec = y / 10 * 10;
                    List<PlayerService.Track> l = g.get(dec);
                    if (l == null) { l = new ArrayList<>(); g.put(dec, l); }
                    l.add(t);
                }
            } catch (Exception ignored) { AppLog.w("PickerDialogs/showDecades", ignored); }
            kit.ui.post(() -> {
                if (g.isEmpty()) { ma.toast("Your songs don't have a year tag yet"); return; }
                final List<Integer> keys = new ArrayList<>(g.keySet());
                String[] labels = new String[keys.size()];
                for (int i = 0; i < keys.size(); i++) {
                    int d = keys.get(i);
                    labels[i] = (d >= 2000 ? d + "s" : "'" + String.valueOf(d).substring(2) + "s") + "  •  " + g.get(d).size();
                }
                ma.new SBuilder(ma).setTitle("Decades")
                        .setItems(labels, (dd, w) -> {
                            List<PlayerService.Track> l = g.get(keys.get(w));
                            MainActivity.Album a = new MainActivity.Album();
                            a.name = labels[w].replace("  •  ", " • ");
                            a.key = "decade:" + keys.get(w);
                            a.art = l.get(0).art;
                            a.tracks.addAll(l);
                            ma.libraryScreen.openDetail(a);
                        }).setNegativeButton("Close", null).show();
            });
        });
    }

    void showGenres() {
        AppExecutors.bg().execute(() -> {
            Map<String, PlayerService.Track> byUri = new java.util.HashMap<>();
            for (PlayerService.Track t : lib.localSnap.get()) byUri.put(t.uri, t);   // v19.1: not allLocal (main thread only)
            Map<String, List<PlayerService.Track>> g = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            for (PlayerService.Track t : lib.localSnap.get())   // v20.0: the scan already read the genre
                if (t.genre != null && !t.genre.trim().isEmpty()) g.computeIfAbsent(t.genre.trim(), k -> new ArrayList<>()).add(t);
            if (g.isEmpty()) try (Cursor c = ma.getContentResolver().query(MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME}, null, null, null)) {
                if (c != null) while (c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null || name.trim().isEmpty()) continue;
                    name = name.trim();
                    try (Cursor m = ma.getContentResolver().query(MediaStore.Audio.Genres.Members.getContentUri("external", c.getLong(0)),
                            new String[]{MediaStore.Audio.Genres.Members.AUDIO_ID}, null, null, null)) {
                        if (m != null) while (m.moveToNext()) {
                            PlayerService.Track t = byUri.get(ContentUris.withAppendedId(base, m.getLong(0)).toString());
                            if (t == null) continue;
                            List<PlayerService.Track> l = g.get(name);
                            if (l == null) { l = new ArrayList<>(); g.put(name, l); }
                            if (!l.contains(t)) l.add(t);
                        }
                    } catch (Exception ignored) { AppLog.w("PickerDialogs/showGenres", ignored); }
                }
            } catch (Exception ignored) { AppLog.w("PickerDialogs/showGenres#2", ignored); }
            kit.ui.post(() -> {
                g.values().removeIf(List::isEmpty);
                if (g.isEmpty()) { ma.toast("Your songs don't have genre tags yet"); return; }
                final List<String> names = new ArrayList<>(g.keySet());
                String[] labels = new String[names.size()];
                for (int i = 0; i < names.size(); i++) labels[i] = names.get(i) + "  •  " + g.get(names.get(i)).size();
                ma.new SBuilder(ma).setTitle("Genres")
                        .setItems(labels, (d, w) -> {
                            MainActivity.Album a = new MainActivity.Album();
                            List<PlayerService.Track> l = g.get(names.get(w));
                            a.name = names.get(w) + " • " + l.size();
                            a.key = "genre:" + names.get(w);
                            a.art = l.get(0).art;
                            a.tracks.addAll(l);
                            ma.libraryScreen.openDetail(a);
                        }).setNegativeButton("Close", null).show();
            });
        });
    }

    void speedPitchDialog() {
        PlayerService.Track ct = PlayerService.current();
        final boolean spoken = ct != null && ("Podcast".equals(ct.source) || "Audiobook".equals(ct.source));
        LinearLayout col = new LinearLayout(ma);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(kit.dp(24), kit.dp(8), kit.dp(24), kit.dp(4));
        final TextView sl = kit.text("", Ui.TEXT_BODY, MainActivity.TXT, true);
        final SeekBar sb = new SeekBar(ma);
        sb.setMax(50); // 0.5x .. 3.0x in 0.05 steps
        sb.setProgress(Math.round((PlayerSettings.speed - 0.5f) / 0.05f));
        col.addView(sl); col.addView(sb);
        final TextView pl = kit.text("", Ui.TEXT_BODY, MainActivity.TXT, true);
        pl.setPadding(0, kit.dp(16), 0, 0);
        final SeekBar pb = new SeekBar(ma);
        pb.setMax(24); // -12 .. +12 semitones
        float cur = ma.prefs.getFloat("pitch", 1f);
        pb.setProgress(12 + Math.round((float) (12 * Math.log(cur) / Math.log(2))));
        if (!spoken) { col.addView(pl); col.addView(pb); }
        else { TextView n = kit.text("Pitch is for music only.", Ui.TEXT_SMALL, MainActivity.SUB, false); n.setPadding(0, kit.dp(12), 0, 0); col.addView(n); }
        Runnable upd = () -> {
            sl.setText(String.format(java.util.Locale.US, "Speed  %.2fx", 0.5f + sb.getProgress() * 0.05f));
            int st = pb.getProgress() - 12;
            Tr.text(pl, "Pitch  " + (st > 0 ? "+" : "") + st + " semitones");
        };
        upd.run();
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) {
                upd.run();
                if (!u) return;
                PlayerSettings.speed = 0.5f + sb.getProgress() * 0.05f;
                ma.prefs.edit().putFloat(spoken ? "spSpeed" : "muSpeed", PlayerSettings.speed)
                        .putFloat("pitch", spoken ? ma.prefs.getFloat("pitch", 1f) : (float) Math.pow(2, (pb.getProgress() - 12) / 12.0)).apply();
                if (PlayerService.inst != null) PlayerService.inst.applySpeed();
                ma.onPlayerChanged();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        };
        sb.setOnSeekBarChangeListener(l); pb.setOnSeekBarChangeListener(l);
        ma.new SBuilder(ma).setTitle("Speed & pitch").setView(col)
                .setPositiveButton("Done", null)
                .setNeutralButton("Reset", (d, w) -> {
                    PlayerSettings.speed = 1f;
                    ma.prefs.edit().putFloat(spoken ? "spSpeed" : "muSpeed", 1f).putFloat("pitch", 1f).apply();
                    if (PlayerService.inst != null) PlayerService.inst.applySpeed();
                    ma.onPlayerChanged();
                }).show();
    }
}
