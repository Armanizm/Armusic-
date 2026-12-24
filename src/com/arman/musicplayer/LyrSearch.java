package com.arman.musicplayer;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * v15.5: manual lyrics search. Some files have names that have nothing to do with the song, so the
 * automatic match picks the wrong lyrics or none. This dialog lets him type the title/artist (or any
 * words), lists what LRCLIB has (synced first, then the closest length to the playing song), and the
 * one he taps is shown at once and saved for this song, so it wins over the automatic match next time.
 * "Forget saved & auto-match" removes that choice and runs the automatic search again.
 */
final class LyrSearch {
    private LyrSearch() {}

    static final class Hit {
        long id;
        String name = "", artist = "", album = "", synced = "", plain = "";
        double dur;
        boolean instr;
    }

    // ------------------------------------------------------------------ prefill

    /** Best guess at {title, artist} from the tags, falling back to a cleaned file name. */
    static String[] guess(PlayerService.Track t) {
        String title = t.title == null ? "" : t.title;
        String artist = t.artist == null || t.artist.startsWith("Unknown") || "<unknown>".equals(t.artist) ? "" : t.artist;
        title = title.replaceAll("(?i)\\.(mp3|m4a|flac|ogg|opus|wav|aac|wma)$", "");
        title = title.replaceAll("(?i)\\b(www\\.)?[a-z0-9-]+\\.(com|ir|net|org|info|me|co)\\b", " ");   // site names stuffed into tags
        title = title.replaceAll("@\\S+", " ");
        title = title.replaceAll("(?i)[(\\[]\\s*(\\d{2,3}\\s*k(bps)?|320|128|192|256|free download|download)\\s*[)\\]]", " ");
        title = title.replaceAll("[(\\[]\\s*[)\\]]", " ");
        title = MainActivity.cleanTitle(title);
        if (artist.isEmpty()) {   // "Artist - Title" file names
            int d = title.indexOf(" - ");
            if (d < 0) d = title.indexOf(" – ");
            if (d > 0 && d < title.length() - 3) {
                artist = title.substring(0, d).trim();
                title = title.substring(d + 3).trim();
            }
        }
        title = title.replaceAll("\\s{2,}", " ").trim();
        artist = artist.replaceAll("\\s{2,}", " ").trim();
        return new String[]{title, artist};
    }

    // ------------------------------------------------------------------ dialog

    static void open(final MainActivity a) {
        final PlayerService.Track t = a.lyricsFor;
        if (t == null) return;
        String[] g = guess(t);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(20), a.dp(8), a.dp(20), 0);
        final EditText ti = a.input("Title");
        Tr.raw(ti).setText(g[0]);
        final EditText ar = a.input("Artist");
        Tr.raw(ar).setText(g[1]);
        final EditText fr = a.input("Other words (optional)");
        Tr.raw(fr);
        fr.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(ti);
        LinearLayout.LayoutParams l2 = a.lp(MainActivity.MP, MainActivity.WC, 0); l2.topMargin = a.dp(8);
        box.addView(ar, l2);
        box.addView(fr, new LinearLayout.LayoutParams(l2));

        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, a.dp(10), 0, a.dp(4));
        final TextView go = a.pill("Search", true);
        bar.addView(go);
        final TextView status = a.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
        status.setPadding(a.dp(12), 0, 0, 0);
        status.setMaxLines(2);
        bar.addView(status, a.lp(0, MainActivity.WC, 1));
        box.addView(bar);

        final int maxH = a.dp(300);
        ScrollView sv = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) {
                int lim = maxH;   // v16.8: a short landscape dialog gives less room; take what is left (at least 96 dp)
                if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) lim = Math.max(a.dp(96), Math.min(maxH, MeasureSpec.getSize(h)));
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(lim, MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, a.dp(4), 0, a.dp(8));
        sv.addView(list);
        box.addView(sv, a.lp(MainActivity.MP, MainActivity.WC, 0));

        final android.app.AlertDialog d = a.new SBuilder(a).setTitle("Search lyrics").setView(box)
                .setNegativeButton("Close", null)
                .setNeutralButton("Forget saved & auto-match", (x, w) -> forget(a, t))
                .create();
        final int[] gen = {0};
        final View.OnClickListener doSearch = v -> {
            final String qt = ti.getText().toString().trim(), qa = ar.getText().toString().trim(), qf = fr.getText().toString().trim();
            if (qt.isEmpty() && qf.isEmpty()) { status.setText(Tr.t("Type a title or some words first")); return; }
            hideKeys(a, fr);
            final int my = ++gen[0];
            status.setText(Tr.t("Searching…"));
            list.removeAllViews();
            AppExecutors.bg().execute(() -> {
                List<Hit> hits = null;
                boolean err = false;
                try { hits = search(qt, qa, qf, t.duration); } catch (Throwable e) { err = true; AppLog.w("lyrics manual search", e); }
                final List<Hit> res = hits;
                final boolean failed = err;
                a.ui.post(() -> {
                    try {
                        if (my != gen[0] || a.isFinishing() || !d.isShowing()) return;
                        if (failed) { status.setText(Tr.t("Couldn't reach LRCLIB. Check your internet.")); a.toast("Couldn't reach LRCLIB. Check your internet."); return; }
                        if (res == null || res.isEmpty()) { status.setText(Tr.t("No matches. Try other or fewer words")); return; }
                        status.setText(Tr.t("Tap one to use it for this song"));
                        for (Hit h : res) list.addView(row(a, t, h, d));
                    } catch (Throwable e) { AppLog.w("lyrics results", e); }
                });
            });
        };
        go.setOnClickListener(doSearch);
        fr.setOnEditorActionListener((v, id, e) -> { if (id == EditorInfo.IME_ACTION_SEARCH) { doSearch.onClick(go); return true; } return false; });
        d.show();
        if (!g[0].isEmpty()) doSearch.onClick(go);   // start with the guess so there's something to pick from right away
    }

    static View row(final MainActivity a, final PlayerService.Track t, final Hit h, final android.app.AlertDialog d) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
        r.setBackground(a.round(MainActivity.CARD2, Ui.LARGE));
        LinearLayout.LayoutParams rl = a.lp(MainActivity.MP, MainActivity.WC, 0); rl.topMargin = a.dp(6);
        r.setLayoutParams(rl);

        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = a.text("", Ui.TEXT_BODY, MainActivity.TXT, true);
        Tr.text(Tr.raw(name), h.name + (h.artist.isEmpty() ? "" : " – " + h.artist));
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(name, a.lp(0, MainActivity.WC, 1));
        boolean syn = !h.synced.isEmpty();
        TextView badge = a.text(h.instr && !syn && h.plain.isEmpty() ? "Instrumental" : syn ? "Synced" : "Plain", Ui.TEXT_CAPTION,
                syn ? MainActivity.ON_ACC : MainActivity.SUB, true);
        badge.setPadding(a.dp(8), a.dp(2), a.dp(8), a.dp(2));
        badge.setBackground(syn ? a.gradient(Ui.SMALL) : a.round(MainActivity.CARD, Ui.SMALL));
        LinearLayout.LayoutParams bl = a.lp(MainActivity.WC, MainActivity.WC, 0); bl.leftMargin = a.dp(8);
        top.addView(badge, bl);
        r.addView(top);

        StringBuilder sub = new StringBuilder();
        if (!h.album.isEmpty()) sub.append(h.album);
        if (h.dur > 0) {
            int s = (int) Math.round(h.dur);
            if (sub.length() > 0) sub.append(" • ");
            sub.append(String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60));
        }
        if (sub.length() > 0) {
            TextView st = a.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
            Tr.raw(st).setText(sub.toString());
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(st);
        }
        String preview = firstLine(syn ? h.synced : h.plain);
        if (!preview.isEmpty()) {
            TextView pv = a.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
            Tr.text(Tr.raw(pv), "“" + preview + "”");
            pv.setSingleLine(true);
            pv.setEllipsize(TextUtils.TruncateAt.END);
            pv.setAlpha(0.75f);
            r.addView(pv);
        }
        r.setOnClickListener(v -> {
            try { d.dismiss(); } catch (Throwable ignored) { L.d("LyrSearch/row", ignored); }
            apply(a, t, h);
        });
        return r;
    }

    static String firstLine(String s) {
        if (s == null) return "";
        for (String line : s.split("\n")) {
            String x = line.replaceAll("\\[[^\\]]*]", "").replaceAll("<[^>]*>", "").trim();
            if (!x.isEmpty()) return x;
        }
        return "";
    }

    static void hideKeys(Context c, View v) {
        try {
            InputMethodManager im = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null && v != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) { L.d("LyrSearch/hideKeys", ignored); }
    }

    // ------------------------------------------------------------------ network (background thread only)

    static String str(JSONObject o, String k) {
        if (o == null || o.isNull(k)) return "";
        String s = o.optString(k, "");
        return "null".equals(s) ? "" : s.trim();
    }

    /** Runs on a background thread. Throws only when every request failed (no network). */
    static List<Hit> search(String title, String artist, String free, long durMs) throws Exception {
        List<String> qs = new ArrayList<>();
        if (!free.isEmpty()) {
            qs.add("q=" + MainActivity.enc(free));
            if (!title.isEmpty()) qs.add("q=" + MainActivity.enc((title + " " + free).trim()));
        } else {
            if (!artist.isEmpty()) qs.add("track_name=" + MainActivity.enc(title) + "&artist_name=" + MainActivity.enc(artist));
            qs.add("q=" + MainActivity.enc((title + " " + artist).trim()));
            if (!artist.isEmpty()) qs.add("track_name=" + MainActivity.enc(title));
        }
        List<Hit> out = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        Exception last = null;
        int ok = 0;
        for (String q : qs) {
            JSONArray arr;
            try { arr = new JSONArray(Net.get("https://lrclib.net/api/search?" + q)); ok++; }
            catch (Exception e) { last = e; continue; }
            for (int i = 0; i < arr.length() && out.size() < 60; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Hit h = new Hit();
                h.id = o.optLong("id", -1);
                h.name = str(o, "trackName");
                if (h.name.isEmpty()) h.name = str(o, "name");
                h.artist = str(o, "artistName");
                h.album = str(o, "albumName");
                h.dur = o.optDouble("duration", 0);
                if (Double.isNaN(h.dur)) h.dur = 0;
                h.synced = str(o, "syncedLyrics");
                h.plain = str(o, "plainLyrics");
                h.instr = o.optBoolean("instrumental", false);
                if (h.synced.isEmpty() && h.plain.isEmpty() && !h.instr) continue;
                String key = h.id >= 0 ? "#" + h.id : h.name + "|" + h.artist + "|" + h.dur;
                if (!seen.add(key)) continue;
                out.add(h);
            }
            if (out.size() >= 25) break;   // enough to choose from; spare LRCLIB the other queries
        }
        if (ok == 0 && last != null) throw last;
        final double want = durMs > 0 ? durMs / 1000.0 : -1;
        Collections.sort(out, new Comparator<Hit>() {
            @Override public int compare(Hit x, Hit y) {
                int sx = x.synced.isEmpty() ? 1 : 0, sy = y.synced.isEmpty() ? 1 : 0;
                if (sx != sy) return sx - sy;
                if (want <= 0) return 0;
                double dx = x.dur > 0 ? Math.abs(x.dur - want) : 1e6, dy = y.dur > 0 ? Math.abs(y.dur - want) : 1e6;
                return Double.compare(dx, dy);
            }
        });
        return out.size() > 40 ? new ArrayList<>(out.subList(0, 40)) : out;
    }

    // ------------------------------------------------------------------ apply / forget (UI thread)

    static void apply(MainActivity a, PlayerService.Track t, Hit h) {
        try {
            String[] r = new String[]{h.synced, h.plain, h.instr && h.synced.isEmpty() && h.plain.isEmpty() ? "1" : ""};
            a.lyricsCache.put(t.uri, r);
            JSONArray arr = new JSONArray(); arr.put(r[0]); arr.put(r[1]); arr.put(r[2]);
            JSONObject store = a.lyrStore();
            synchronized (store) {
                store.put(uriKey(t), arr);              // this exact song, even when its name is unrelated
                store.put(MainActivity.lyrKey(t), arr);  // and the usual name key, replacing the old auto match
            }
            write(a, store);
            if (a.lyricsFor == t) a.showLyrics(t, r);
            a.toast("Lyrics saved for this song");
        } catch (Throwable e) {
            AppLog.w("lyrics apply", e);
            a.toast("Couldn't use those lyrics");
        }
    }

    static void forget(MainActivity a, PlayerService.Track t) {
        try {
            a.lyricsCache.remove(t.uri);
            JSONObject store = a.lyrStore();
            synchronized (store) { store.remove(uriKey(t)); store.remove(MainActivity.lyrKey(t)); }
            write(a, store);
            a.toast("Saved lyrics removed. Matching automatically…");
            if (a.lyricsFor == t)
                a.searchLyrics(t, MainActivity.cleanTitle(t.title), t.artist == null || t.artist.startsWith("Unknown") ? "" : t.artist, true);
        } catch (Throwable e) { AppLog.w("lyrics forget", e); }
    }

    static String uriKey(PlayerService.Track t) { return "u:" + t.uri; }

    /** v25.8: writes are batched (one write ~1.2 s after the last change) and the text is built off the UI thread,
     *  under the store's lock, so a big lyrics file (after "Lyrics for all") never stalls the screen. */
    private static volatile boolean writePending;
    private static volatile JSONObject pendingStore;
    private static volatile java.io.File pendingDir;
    private static final Runnable flush = () -> {
        writePending = false;
        final JSONObject st = pendingStore; final java.io.File dir = pendingDir;
        if (st == null || dir == null) return;
        AppExecutors.bg().execute(() -> {
            String data;
            synchronized (st) { data = st.toString(); }
            writeFile(dir, data);
        });
    };

    static void write(final MainActivity a, JSONObject store) {
        pendingStore = store; pendingDir = a.getFilesDir();
        if (writePending) return;
        writePending = true;
        AppExecutors.main().postDelayed(flush, 1200);
    }

    /** Atomic: a temp file renamed over the old one, one writer at a time. Any thread. */
    static boolean writeFile(java.io.File dir, String data) {
        synchronized (LyrSearch.class) {
            java.io.File tmp = new java.io.File(dir, "lyrics.json.tmp"), f = new java.io.File(dir, "lyrics.json");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) { out.write(data.getBytes("UTF-8")); }
            catch (Exception e) { AppLog.w("lyrics write", e); return false; }
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) { AppLog.w("lyrics write", new java.io.IOException("rename failed")); return false; } }
            return true;
        }
    }
}
