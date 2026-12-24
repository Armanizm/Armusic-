package com.arman.musicplayer;

import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * v25.7: Lyrics › Get lyrics for all songs. Asks LRCLIB (free, no key) for every library song that has no lyrics
 * yet, one at a time, and keeps them for offline use. Only exact matches (artist, title, length within a few
 * seconds) are kept, so a wrong song's words never land on yours.
 */
final class BulkLyrics {
    private BulkLyrics() {}

    static final AtomicBoolean running = new AtomicBoolean(), stop = new AtomicBoolean();

    /** LRCLIB's exact-match answer is trusted only when its length is close to the song's. Pure. */
    static boolean closeEnough(double lrclibSec, long songMs) {
        if (songMs <= 0 || lrclibSec <= 0) return true;
        return Math.abs(lrclibSec - songMs / 1000.0) <= 4;
    }

    /** {synced, plain, instrumental} from an LRCLIB /api/get answer, or null when it has nothing to keep. Pure. */
    static String[] fromAnswer(JSONObject o, long songMs) {
        if (o == null) return null;
        if (!closeEnough(o.optDouble("duration", 0), songMs)) return null;
        String syn = o.optString("syncedLyrics", ""), pl = o.optString("plainLyrics", "");
        if ("null".equals(syn)) syn = "";
        if ("null".equals(pl)) pl = "";
        boolean instr = o.optBoolean("instrumental", false);
        if (syn.isEmpty() && pl.isEmpty() && !instr) return null;
        return new String[]{syn, pl, instr && syn.isEmpty() && pl.isEmpty() ? "1" : ""};
    }

    static void open(final MainActivity a) {
        if (running.get()) { a.toast(Tr.t("Already getting lyrics…")); return; }
        final List<PlayerService.Track> todo = new ArrayList<>();
        JSONObject store = a.lyrStore();
        for (PlayerService.Track t : new ArrayList<>(a.lib.allLocal)) {
            if (t == null || t.live || t.uri == null) continue;
            if (store.has(LyrSearch.uriKey(t)) || store.has(MainActivity.lyrKey(t))) continue;
            if (LyrSearch.guess(t)[1].isEmpty()) continue;   // no artist: too easy to match the wrong song
            todo.add(t);
        }
        if (todo.isEmpty()) { a.toast(Tr.t("Every song already has lyrics or can't be matched")); return; }
        LinearLayout box = new LinearLayout(a);
        box.setPadding(a.dp(22), a.dp(8), a.dp(22), 0);
        final TextView msg = a.text("", Ui.TEXT_BODY, MainActivity.SUB, false);
        final String intro = Tr.t("Songs without lyrics:") + " " + todo.size() + "\n" + Tr.t("Only exact matches are kept. Uses the internet; best on Wi-Fi.");
        msg.setText(intro);
        box.addView(msg);
        final android.app.AlertDialog d = a.new SBuilder(a).setTitle(Tr.t("Get lyrics for all songs")).setView(box)
                .setPositiveButton(Tr.t("Start"), null)
                .setNegativeButton(Tr.t("Close"), null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (running.get()) { stop.set(true); return; }
            ((TextView) v).setText(Tr.t("Stop"));
            run(a, todo, msg);
        }));
        d.show();
    }

    static void run(final MainActivity a, final List<PlayerService.Track> todo, final TextView msg) {
        running.set(true); stop.set(false);
        final android.content.Context app = a.getApplicationContext();
        AppExecutors.newThread(() -> {   // v25.8: its own thread, so it never holds a slot of the shared pool for minutes
            int found = 0, done = 0;
            try {
                for (PlayerService.Track t : todo) {
                    if (stop.get()) break;
                    done++;
                    String[] r = null;
                    try {
                        if (Lyr.local(app, t) == null) {
                            String[] g = LyrSearch.guess(t);
                            String q = "track_name=" + MainActivity.enc(g[0]) + "&artist_name=" + MainActivity.enc(g[1])
                                    + (t.duration > 0 ? "&duration=" + Math.round(t.duration / 1000.0) : "");
                            r = fromAnswer(new JSONObject(Net.get("https://lrclib.net/api/get?" + q)), t.duration);
                        }
                    } catch (Exception notFound) { /* 404 = LRCLIB has no exact match */ }
                    final String[] keep = r; final int dn = done, total = todo.size();
                    if (keep != null) found++;
                    final int fn = found;
                    AppExecutors.main().post(() -> {
                        if (keep != null) save(a, t, keep, dn % 20 == 0 || dn == total);
                        final String line = Tr.t("Checked") + " " + dn + " / " + total + "\n" + Tr.t("Lyrics found:") + " " + fn;
                        msg.setText(line);
                    });
                    try { Thread.sleep(300); } catch (InterruptedException e) { break; }
                }
            } finally {
                final int fn = found;
                AppExecutors.main().post(() -> {
                    running.set(false);
                    LyrSearch.write(a, a.lyrStore());
                    a.toast(Tr.t("Lyrics found:") + " " + fn);
                    AppLog.i(app, "BulkLyrics: " + fn + " found");
                });
            }
        }, "armusic-lyrics").start();
    }

    /** UI thread. */
    static void save(MainActivity a, PlayerService.Track t, String[] r, boolean flush) {
        try {
            JSONArray arr = new JSONArray(); arr.put(r[0]); arr.put(r[1]); arr.put(r[2]);
            JSONObject store = a.lyrStore();
            synchronized (store) { store.put(MainActivity.lyrKey(t), arr); }
            a.lyricsCache.put(t.uri, r);
            LyrSearch.write(a, store);   // batched
        } catch (Throwable e) { AppLog.w("BulkLyrics/save", e); }
    }
}
