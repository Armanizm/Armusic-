package com.arman.musicplayer;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Queue overlay, saved queues and queue menu.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class QueueScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    QueueScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- queue ----------
    View buildQueue() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        LinearLayout acts = new LinearLayout(ma);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setPadding(0, 0, 0, kit.dp(8));
        ma.queueInfo = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
        acts.addView(ma.queueInfo, kit.lp(0, MainActivity.WC, 1));
        TextView shuf = kit.pill("Shuffle", false);
        shuf.setTextSize(Ui.TEXT_SMALL);
        TextView clear = kit.pill("Clear", false);
        clear.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.setMarginEnd(kit.dp(8));
        TextView saveQ = kit.pill("Save", false);
        saveQ.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams sq = kit.lp(MainActivity.WC, MainActivity.WC, 0); sq.setMarginEnd(kit.dp(8));
        acts.addView(saveQ, sq);
        TextView qs = kit.pill("Queues", false);
        qs.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams qsl = kit.lp(MainActivity.WC, MainActivity.WC, 0); qsl.setMarginEnd(kit.dp(8));
        acts.addView(qs, qsl);
        qs.setOnClickListener(x -> showSavedQueues());
        acts.addView(shuf, sl);
        acts.addView(clear);
        saveQ.setOnClickListener(x -> {
            final List<PlayerService.Track> q = new ArrayList<>();
            for (PlayerService.Track t : PlaybackState.get().queue()) if (!t.live) q.add(t);
            if (q.isEmpty()) { ma.toast("Queue is empty"); return; }
            SheetMenu m = new SheetMenu(ma, x);   // v20.1: a named queue, or a playlist as before
            m.getMenu().add(0, 1, 1, "Save as a named queue");
            m.getMenu().add(0, 2, 2, "Save as playlist");
            m.setOnMenuItemClickListener(it -> {
                if (it.getItemId() == 1) saveNamedQueue(q);
                else saveQueueAsPlaylist(q);
                return true;
            });
            m.show();
        });
        v.addView(acts);
        ma.queueEmpty = ma.pageKit.emptyState(R.drawable.ic_queue, "", null, null);   // v17.1: filled in refreshQueue
        ma.queueEmpty.setVisibility(View.GONE);
        v.addView(ma.queueEmpty);
        ma.queueList = ma.libraryScreen.list();
        ma.queueList.setOnItemLongClickListener(null);
        ma.queueAdapter = new QueueAdapter(ma);
        ma.queueList.setAdapter(ma.queueAdapter);
        ma.queueList.setOnItemClickListener((p, view, pos, id) -> {
            PlaybackState.get().setIndex(pos);
            PlayerService.send(ma, PlayerService.A_PLAY);
        });
        v.addView(ma.queueList, kit.lp(MainActivity.MP, 0, 1));
        shuf.setOnClickListener(x -> {
            List<PlayerService.Track> q = PlaybackState.get().queue();
            if (q.size() < 3 || PlaybackState.get().index() < 0) return;
            PlayerService.Track cur = q.remove(PlaybackState.get().index());
            java.util.Collections.shuffle(q);
            q.add(0, cur);
            PlaybackState.get().setIndex(0);
            refreshQueue();
            ma.toast("Queue shuffled");
        });
        clear.setOnClickListener(x -> {
            List<PlayerService.Track> q = PlaybackState.get().queue();
            if (PlaybackState.get().index() < 0 || q.isEmpty()) return;
            PlayerService.Track cur = q.get(PlaybackState.get().index());
            q.clear(); q.add(cur);
            PlaybackState.get().setIndex(0);
            refreshQueue();
            ma.toast("Cleared, current song kept");
        });
        return v;
    }

    void saveQueueAsPlaylist(List<PlayerService.Track> q) {
        ma.playlistOps.askPlaylistName("Save queue as playlist", "", n -> {
            MainActivity.Album a = ma.playlistOps.createPlaylist(n);
            int added = 0;
            for (PlayerService.Track t : q) {
                boolean dup = false;
                for (PlayerService.Track e : a.tracks) if (e.uri.equals(t.uri)) { dup = true; break; }
                if (!dup) { a.tracks.add(t); added++; }
            }
            ma.playlistOps.savePlaylists(); ma.libraryScreen.filterLibrary();
            ma.toast(added + " songs saved to “" + a.name + "”");
        });
    }

    /** v20.1: save the queue (and the song it is on) under a name; up to 10, the oldest goes first. */
    void saveNamedQueue(List<PlayerService.Track> q) {
        final List<SavedQueues.Q> all = SavedQueues.load(ma);
        int idx = PlaybackState.get().index();
        PlayerService.Track cur = PlayerService.current();
        if (cur != null) for (int i = 0; i < q.size(); i++) if (q.get(i).uri.equals(cur.uri)) { idx = i; break; }
        final int at = idx;
        ma.playlistOps.askPlaylistName("Name this queue", Tr.on ? SavedQueues.nextName(all, "صف") : SavedQueues.nextName(all, "Queue"), n -> {
            SavedQueues.save(all, n, q, at, System.currentTimeMillis());
            SavedQueues.store(ma, all);
            ma.toast("Queue saved: " + n.trim());
        });
    }

    /** v20.1: named queues first (switch or delete), then the automatic history of earlier queues. */
    void showSavedQueues() {
        final List<SavedQueues.Q> named = SavedQueues.load(ma);
        if (named.isEmpty()) { showEarlierQueues(); return; }
        String[] items = new String[named.size() + 1];
        for (int i = 0; i < named.size(); i++) items[i] = named.get(i).name + "  •  " + Tr.count(named.get(i).tracks.size(), "song", "songs");
        items[named.size()] = "Earlier queues…";
        ma.new SBuilder(ma).setTitle("Your queues")
                .setItems(items, (d, w) -> {
                    if (w == named.size()) { showEarlierQueues(); return; }
                    final SavedQueues.Q q = named.get(w);
                    ma.new SBuilder(ma).setTitle(q.name)
                            .setItems(new String[]{"Switch to this queue", "Delete this queue"}, (d2, w2) -> {
                                if (w2 == 0) {
                                    PlayerService.playQueue(ma, new ArrayList<>(q.tracks), q.index);
                                    ma.toast("Back to “" + q.name + "”");
                                } else {
                                    SavedQueues.delete(named, q.name);
                                    SavedQueues.store(ma, named);
                                    ma.toast("Deleted “" + q.name + "”");
                                }
                            }).setNegativeButton("Cancel", null).show();
                })
                .setNegativeButton("Close", null).show();
    }

    void showEarlierQueues() {
        org.json.JSONArray arr;
        try { arr = new org.json.JSONArray(ma.getSharedPreferences("ui", MainActivity.MODE_PRIVATE).getString("savedQueues", "[]")); } catch (Exception e) { arr = new org.json.JSONArray(); }
        if (arr.length() == 0) { ma.toast("Your earlier queues show up here when you start playing something new"); return; }
        String[] names = new String[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.optJSONObject(i);
            int idx = o.optInt("index"), n = 0;
            try { n = new org.json.JSONArray(o.optString("tracks", "[]")).length(); } catch (Exception ignored) { AppLog.w("QueueScreen/showSavedQueues", ignored); }
            names[i] = o.optString("name") + "  •  " + (idx + 1) + "/" + n + (o.optInt("pos") > 0 ? " at " + MainActivity.fmt(o.optInt("pos")) : "");
        }
        final org.json.JSONArray fa = arr;
        ma.new SBuilder(ma).setTitle("Resume a queue")
                .setItems(names, (d, w) -> {
                    org.json.JSONObject o = fa.optJSONObject(w);
                    List<PlayerService.Track> q = PlayerService.tracksFromJson(o.optString("tracks", "[]"));
                    if (q.isEmpty()) return;
                    int idx = Math.max(0, Math.min(q.size() - 1, o.optInt("index")));
                    PlayerService.playQueue(ma, q, idx);
                    PlaybackState.get().setResumePos(o.optInt("pos"));
                    ma.toast("Back to “" + o.optString("name") + "”");
                })
                .setNeutralButton("Clear all", (d, w) -> ma.getSharedPreferences("ui", MainActivity.MODE_PRIVATE).edit().remove("savedQueues").apply())
                .setNegativeButton("Close", null).show();
    }

    void refreshQueue() {
        if (ma.queueAdapter == null) return;
        int n = PlaybackState.get().queue().size();
        ma.queueInfo.setText(n == 0 ? "" : Tr.count(n, "song", "songs") + " • " + (n - Math.max(0, PlaybackState.get().index()) - 1) + " up next");
        if (ma.queueEmpty != null) {   // v17.1: shared empty state; Shuffle all when the library has songs
            if (n == 0) ma.pageKit.fillEmpty(ma.queueEmpty, R.drawable.ic_queue, "Queue is empty. Play something!",
                    lib.allLocal.isEmpty() ? null : "Shuffle all", () -> ma.libraryScreen.shuffleAll());
            ma.queueEmpty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        }
        ma.queueAdapter.notifyDataSetChanged();
    }

    void showQueueMenu(View anchor, int pos) {
        SheetMenu m = new SheetMenu(ma, anchor);
        m.getMenu().add(0, 1, 1, "Move up");
        m.getMenu().add(0, 2, 2, "Move down");
        m.getMenu().add(0, 4, 3, "Play next");
        m.getMenu().add(0, 3, 4, "Remove from queue");
        m.setOnMenuItemClickListener(it -> {
            List<PlayerService.Track> q = PlaybackState.get().queue();
            if (pos >= q.size()) return true;
            int cur = PlaybackState.get().index();
            switch (it.getItemId()) {
                case 1: if (pos > 0) move(pos, pos - 1); break;
                case 2: if (pos < q.size() - 1) move(pos, pos + 1); break;
                case 4: if (pos != cur) move(pos, pos < cur ? cur : cur + 1); break;
                case 3:
                    if (pos == cur) { ma.toast("That's playing now"); break; }
                    q.remove(pos);
                    if (pos < cur) PlaybackState.get().setIndex(PlaybackState.get().index() - 1);
                    break;
            }
            refreshQueue();
            return true;
        });
        m.show();
    }

    void move(int from, int to) {
        List<PlayerService.Track> q = PlaybackState.get().queue();
        PlayerService.Track cur = PlayerService.current();
        PlayerService.Track t = q.remove(from);
        q.add(to, t);
        if (cur != null) PlaybackState.get().setIndex(q.indexOf(cur));
    }
}
