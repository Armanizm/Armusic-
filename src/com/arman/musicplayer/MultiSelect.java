package com.arman.musicplayer;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * v20.1 multi-select in song lists (Songs, Favorites, and an open album, artist, folder, playlist or smart list).
 * Long-press a song to start; taps then tick songs instead of playing them. The bar on top offers Play, Play next,
 * Add to queue, Add to playlist, Edit tags, Share, Delete (with a confirmation) and, in a playlist, Remove.
 * Back, ✕, changing tab or closing the list ends it.
 */
final class MultiSelect {
    final MainActivity ma; final UiKit kit; final LibraryState lib;
    /** The list being selected from (identity), or null when not selecting. */
    List<PlayerService.Track> source;
    final Set<String> picked = new LinkedHashSet<>();
    LinearLayout bar;
    private TextView count;
    private TextView removePl;

    MultiSelect(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- model (unit-tested) ----------
    boolean active() { return source != null; }
    boolean isSource(List<PlayerService.Track> l) { return source != null && source == l; }
    boolean has(PlayerService.Track t) { return t != null && t.uri != null && picked.contains(t.uri); }

    void start(List<PlayerService.Track> src, PlayerService.Track first) {
        source = src;
        picked.clear();
        if (first != null && first.uri != null) picked.add(first.uri);
        changed();
    }

    void toggle(PlayerService.Track t) {
        if (t == null || t.uri == null) return;
        if (!picked.remove(t.uri)) picked.add(t.uri);
        if (picked.isEmpty()) { clear(); return; }
        changed();
    }

    void selectAll() {
        if (source == null) return;
        boolean all = picked.size() >= distinct(source);
        picked.clear();
        if (!all) for (PlayerService.Track t : source) if (t.uri != null) picked.add(t.uri);
        if (picked.isEmpty()) { clear(); return; }
        changed();
    }

    static int distinct(List<PlayerService.Track> l) {
        Set<String> s = new java.util.HashSet<>();
        for (PlayerService.Track t : l) if (t.uri != null) s.add(t.uri);
        return s.size();
    }

    /** Ticked songs in list order (each once). */
    List<PlayerService.Track> selected() {
        List<PlayerService.Track> out = new ArrayList<>();
        if (source == null) return out;
        Set<String> seen = new java.util.HashSet<>();
        for (PlayerService.Track t : source) if (t.uri != null && picked.contains(t.uri) && seen.add(t.uri)) out.add(t);
        return out;
    }

    /** Songs that are files on this phone (tags, delete and file sharing only apply to them). */
    static List<PlayerService.Track> localOnly(List<PlayerService.Track> l) {
        List<PlayerService.Track> out = new ArrayList<>();
        for (PlayerService.Track t : l) if (!t.live && t.uri != null && t.uri.startsWith("content://") && t.downloadUrl == null) out.add(t);
        return out;
    }

    void clear() {
        boolean was = source != null;
        source = null;
        picked.clear();
        if (was) changed();
    }

    /** A tap on a row: consumed (true) while selecting from that list. */
    boolean onClick(List<PlayerService.Track> list, PlayerService.Track t) {
        if (!isSource(list)) return false;
        toggle(t);
        return true;
    }

    private void changed() {
        try {
            if (bar != null) {
                bar.setVisibility(active() ? View.VISIBLE : View.GONE);
                if (count != null) count.setText(Tr.on ? Tr.faDigits(String.valueOf(picked.size())) + " انتخاب شد" : picked.size() + " selected");
                if (removePl != null) removePl.setVisibility(active() && source == ma.detailTracks && ma.currentDetail != null
                        && PlaylistOps.isPlaylist(ma.currentDetail) ? View.VISIBLE : View.GONE);
            }
            if (ma.songsAdapter != null) ma.songsAdapter.notifyDataSetChanged();
            if (ma.favAdapter != null) ma.favAdapter.notifyDataSetChanged();
            if (ma.detailAdapter != null) ma.detailAdapter.notifyDataSetChanged();
        } catch (Throwable e) { AppLog.w("MultiSelect/changed", e); }
    }

    // ---------- bar ----------
    View buildBar() {
        bar = new LinearLayout(ma);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(kit.dp(10), kit.dp(8), kit.dp(10), kit.dp(8));
        bar.setBackground(kit.round(MainActivity.CARD, Ui.MEDIUM));
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView x = kit.icon(R.drawable.ic_close, 36, MainActivity.TXT);
        x.setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6));
        x.setContentDescription(Tr.t("Cancel"));
        x.setOnClickListener(v -> clear());
        top.addView(x);
        count = Tr.raw(kit.text("", Ui.TEXT_LEAD, MainActivity.TXT, true));
        count.setPadding(kit.dp(10), 0, kit.dp(8), 0);
        top.addView(count, kit.lp(0, MainActivity.WC, 1));
        TextView all = kit.pill("Select all", false);
        all.setOnClickListener(v -> selectAll());
        top.addView(all);
        bar.addView(top);
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout acts = new LinearLayout(ma);
        acts.setPadding(0, kit.dp(8), 0, 0);
        hs.addView(acts);
        String[] names = {"Play", "Play next", "Add to queue", "Add to playlist", "Edit tags", "Share", "Delete", "Remove from playlist"};
        for (int i = 0; i < names.length; i++) {
            TextView p = kit.pill(names[i], i == 0);
            LinearLayout.LayoutParams lp = kit.lp(MainActivity.WC, MainActivity.WC, 0); lp.setMarginEnd(kit.dp(8));
            final int k = i;
            p.setOnClickListener(v -> act(k, v));
            acts.addView(p, lp);
            if (i == 7) removePl = p;
        }
        bar.addView(hs);
        bar.setVisibility(View.GONE);
        return bar;
    }

    void act(int k, View anchor) {
        final List<PlayerService.Track> sel = selected();
        if (sel.isEmpty()) { clear(); return; }
        switch (k) {
            case 0: PlaybackState.get().setShuffle(false); PlayerService.playQueue(ma, sel, 0); clear(); break;
            case 1: playNext(sel); clear(); break;
            case 2: addToQueue(sel); clear(); break;
            case 3: addToPlaylistDialog(sel); break;
            case 4: {
                List<PlayerService.Track> loc = localOnly(sel);
                if (loc.isEmpty()) { ma.toast("Only songs saved on this phone can be edited"); return; }
                ma.tagEditor.batchTags(loc);
                clear();
                break;
            }
            case 5: share(sel); break;
            case 6: confirmDelete(sel); break;
            case 7: removeFromPlaylist(sel); break;
        }
    }

    void playNext(List<PlayerService.Track> sel) {
        if (PlayerService.current() == null) { PlayerService.playQueue(ma, sel, 0); return; }
        List<PlayerService.Track> q = PlaybackState.get().queue();
        int at = Math.min(q.size(), PlaybackState.get().index() + 1);
        q.addAll(at, sel);
        ma.toast(sel.size() + " songs play next");
        if (ma.currentTab == 2) ma.queueScreen.refreshQueue();
    }

    void addToQueue(List<PlayerService.Track> sel) {
        if (PlayerService.current() == null) { PlayerService.playQueue(ma, sel, 0); return; }
        PlaybackState.get().queue().addAll(sel);
        ma.toast(sel.size() + " songs added to the queue");
        if (ma.currentTab == 2) ma.queueScreen.refreshQueue();
    }

    /** Pure: adds songs not already in the playlist; returns how many were added. */
    static int addAllNew(MainActivity.Album p, List<PlayerService.Track> sel) {
        Set<String> have = new java.util.HashSet<>();
        for (PlayerService.Track t : p.tracks) have.add(t.uri);
        int n = 0;
        for (PlayerService.Track t : sel) if (have.add(t.uri)) { p.tracks.add(t); n++; }
        return n;
    }

    void addToPlaylistDialog(List<PlayerService.Track> sel) {
        String[] items = new String[lib.playlists.size() + 1];
        items[0] = "+  New playlist";
        for (int i = 0; i < lib.playlists.size(); i++) items[i + 1] = lib.playlists.get(i).name + "  (" + lib.playlists.get(i).tracks.size() + ")";
        ma.new SBuilder(ma).setTitle("Add to playlist")
                .setItems(items, (d, w) -> {
                    if (w == 0) ma.playlistOps.askPlaylistName("New playlist", "", n -> addTo(ma.playlistOps.createPlaylist(n), sel));
                    else addTo(lib.playlists.get(w - 1), sel);
                }).show();
    }

    void addTo(MainActivity.Album p, List<PlayerService.Track> sel) {
        int n = addAllNew(p, sel);
        ma.playlistOps.savePlaylists();
        ma.libraryScreen.filterLibrary();
        ma.toast(n + " songs saved to “" + p.name + "”");
        clear();
    }

    void removeFromPlaylist(List<PlayerService.Track> sel) {
        MainActivity.Album p = ma.currentDetail;
        if (p == null || !PlaylistOps.isPlaylist(p)) return;
        Set<String> gone = new java.util.HashSet<>();
        for (PlayerService.Track t : sel) gone.add(t.uri);
        for (int i = p.tracks.size() - 1; i >= 0; i--) if (gone.contains(p.tracks.get(i).uri)) p.tracks.remove(i);
        ma.playlistOps.savePlaylists();
        clear();
        ma.libraryScreen.openDetail(p);
        ma.libraryScreen.filterLibrary();
        ma.toast(sel.size() + " songs removed from the playlist");
    }

    void share(List<PlayerService.Track> sel) {
        List<PlayerService.Track> loc = localOnly(sel);
        if (loc.isEmpty()) { ma.toast("Only songs saved on this phone can be shared as files"); return; }
        ArrayList<Uri> uris = new ArrayList<>();
        for (PlayerService.Track t : loc) uris.add(Uri.parse(t.uri));
        Intent i = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        i.setType("audio/*");
        if (uris.size() == 1) i.putExtra(Intent.EXTRA_STREAM, uris.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { ma.startActivity(Intent.createChooser(i, Tr.t("Share songs"))); clear(); }
        catch (Exception e) { ma.toast("No app to share with"); }
    }

    void confirmDelete(List<PlayerService.Track> sel) {
        final List<PlayerService.Track> loc = localOnly(sel);
        if (loc.isEmpty()) { ma.toast("Only songs saved on this phone can be deleted"); return; }
        String title = Tr.on ? Tr.faDigits(String.valueOf(loc.size())) + " آهنگ از گوشی پاک شود؟" : "Delete " + loc.size() + (loc.size() == 1 ? " song" : " songs") + " from your phone?";
        ma.new SBuilder(ma).setTitle(title)
                .setMessage("The files are removed from the phone for good. Playlists and favorites lose them too.")
                .setPositiveButton("Delete", (d, w) -> { ma.tagEditor.requestDeleteMany(loc); clear(); })
                .setNegativeButton("Cancel", null).show();
    }
}
