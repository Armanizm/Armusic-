package com.arman.musicplayer;

import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Playlists file, playlist dialogs/menus, favourites toggles, silent queue add.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class PlaylistOps {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    PlaylistOps(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    static boolean isPlaylist(MainActivity.Album a) { return a.key != null && a.key.startsWith("pl:"); }

    void loadPlaylists() {
        lib.playlists.clear();
        try {
            JSONArray arr = new JSONArray(Store.get(ma, "ui/playlists", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MainActivity.Album a = new MainActivity.Album();
                a.name = o.optString("name"); a.key = "pl:" + a.name;
                a.tracks.addAll(PlayerService.tracksFromJson(o.optJSONArray("tracks") == null ? "[]" : o.getJSONArray("tracks").toString()));
                a.art = ImageLoader.collageSrc(a.tracks);   // v25.7 2×2 cover
                lib.playlists.add(a);
            }
        } catch (Exception x11) { AppLog.w("loadPlaylists", x11); }
    }

    void savePlaylists() {
        JSONArray arr = new JSONArray();
        try {
            for (MainActivity.Album a : lib.playlists) {
                JSONObject o = new JSONObject();
                o.put("name", a.name);
                o.put("tracks", PlayerService.tracksToJson(a.tracks));
                a.art = ImageLoader.collageSrc(a.tracks);   // v25.7 2×2 cover
                arr.put(o);
            }
        } catch (Exception x11) { AppLog.w("savePlaylists", x11); }
        Store.put(ma, "ui/playlists", arr.toString());
    }

    MainActivity.Album findPlaylist(String name) {
        for (MainActivity.Album a : lib.playlists) if (a.name.equalsIgnoreCase(name)) return a;
        return null;
    }

    MainActivity.Album createPlaylist(String name) {
        MainActivity.Album a = findPlaylist(name);
        if (a != null) return a;
        a = new MainActivity.Album(); a.name = name; a.key = "pl:" + name;
        lib.playlists.add(0, a);
        savePlaylists();
        ma.toast("Playlist “" + name + "” created");
        return a;
    }

    void askPlaylistName(String title, String start, MainActivity.NameCb cb) {
        EditText in = kit.input("Playlist name");
        in.setText(start);
        LinearLayout box = new LinearLayout(ma);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        box.addView(in, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        ma.new SBuilder(ma).setTitle(title).setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    String n = in.getText().toString().trim();
                    if (n.isEmpty()) { ma.toast("Give it a name"); return; }
                    cb.got(n);
                })
                .setNegativeButton("Cancel", null).show();
    }

    void addToPlaylistDialog(PlayerService.Track t) {
        String[] items = new String[lib.playlists.size() + 1];
        items[0] = "+  New playlist";
        for (int i = 0; i < lib.playlists.size(); i++) items[i + 1] = lib.playlists.get(i).name + "  (" + lib.playlists.get(i).tracks.size() + ")";
        ma.new SBuilder(ma).setTitle("Add to playlist")
                .setItems(items, (d, w) -> {
                    if (w == 0) askPlaylistName("New playlist", "", n -> addToPlaylist(createPlaylist(n), t));
                    else addToPlaylist(lib.playlists.get(w - 1), t);
                }).show();
    }

    void addToPlaylist(MainActivity.Album p, PlayerService.Track t) {
        for (PlayerService.Track x : p.tracks) if (x.uri.equals(t.uri)) { ma.toast("Already in “" + p.name + "”"); return; }
        p.tracks.add(t);
        savePlaylists();
        ma.libraryScreen.filterLibrary();
        ma.toast("Added to “" + p.name + "”");
    }

    void removeFromPlaylist(MainActivity.Album p, PlayerService.Track t) {
        for (int i = p.tracks.size() - 1; i >= 0; i--) if (p.tracks.get(i).uri.equals(t.uri)) p.tracks.remove(i);
        savePlaylists();
        if (ma.currentDetail == p) { ma.detailTracks.clear(); ma.detailTracks.addAll(p.tracks); ma.detailAdapter.notifyDataSetChanged(); }
        ma.libraryScreen.filterLibrary();
        ma.toast("Removed from “" + p.name + "”");
    }

    void showPlaylistMenu(View anchor, MainActivity.Album p) {
        SheetMenu m = new SheetMenu(ma, anchor);
        m.title = p.name; m.headerArt = p.art;
        m.getMenu().add(0, 1, 1, "Play");
        m.getMenu().add(0, 4, 2, "Add to queue");
        m.getMenu().add(0, 2, 3, "Rename");
        m.getMenu().add(0, 3, 5, "Delete playlist");
        m.getMenu().add(0, 5, 4, "Export as M3U");
        m.getMenu().add(0, 6, 4, "Edit tags for all songs");
        m.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: if (!p.tracks.isEmpty()) PlayerService.playQueue(ma, p.tracks, 0); break;
                case 5: {
                    ma.pendingM3u = p;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/x-mpegurl")
                            .putExtra(Intent.EXTRA_TITLE, p.name.replaceAll("[\\\\/:*?\"<>|]", "_") + ".m3u");
                    try { ma.startActivityForResult(i, MainActivity.REQ_M3U_OUT); } catch (Exception e) { ma.toast("No file picker available"); }
                    break;
                }
                case 6: ma.tagEditor.batchTags(p.tracks); break;
                case 4: for (PlayerService.Track t : p.tracks) addToQueueSilent(t); ma.toast("Added " + p.tracks.size() + " songs to queue"); break;
                case 2: askPlaylistName("Rename playlist", p.name, n -> {
                    if (findPlaylist(n) != null && !n.equalsIgnoreCase(p.name)) { ma.toast("A playlist with that name exists"); return; }
                    p.name = n; p.key = "pl:" + n; savePlaylists(); ma.libraryScreen.filterLibrary();
                    if (ma.currentDetail == p) ma.detailTitle.setText(n);
                }); break;
                case 3: ma.new SBuilder(ma).setTitle("Delete “" + p.name + "”?")
                        .setMessage("The songs stay on your phone.")
                        .setPositiveButton("Delete", (d, w) -> { lib.playlists.remove(p); savePlaylists(); if (ma.currentDetail == p) ma.libraryLoader.closeDetail(); ma.libraryScreen.filterLibrary(); ma.libraryScreen.updateEmpty(); })
                        .setNegativeButton("Cancel", null).show(); break;
            }
            return true;
        });
        m.show();
    }

    void addToQueueSilent(PlayerService.Track t) {
        if (PlayerService.current() == null) { PlayerService.playQueue(ma, java.util.Collections.singletonList(t), 0); return; }
        PlaybackState.get().queue().add(t);
    }

    boolean isFav(PlayerService.Track t) {
        for (PlayerService.Track f : lib.favs) if (f.uri.equals(t.uri)) return true;
        return false;
    }

    void toggleFav(PlayerService.Track t) {
        if (isFav(t)) {
            for (int i = lib.favs.size() - 1; i >= 0; i--) if (lib.favs.get(i).uri.equals(t.uri)) lib.favs.remove(i);
            ma.toast("Removed from favorites");
        } else {
            lib.favs.add(0, t);
            ma.toast("Added to favorites ♥");
        }
        ma.saveFavs();
        ma.libraryScreen.filterLibrary();
        ma.onPlayerChanged();
    }
}
