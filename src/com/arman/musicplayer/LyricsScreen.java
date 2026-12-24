package com.arman.musicplayer;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Lyrics overlay: fetch, disk cache, synced/karaoke display, share card.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class LyricsScreen {
    final MainActivity ma; final UiKit kit;

    LyricsScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // v19.0: the lyrics scroll's touch listener only notes that the user is reading (returns false, never a click),
    // so there is no click for performClick to stand for.
    @SuppressLint("ClickableViewAccessibility")
    View buildLyrics() {
        LinearLayout f = new LinearLayout(ma);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setBackgroundColor(MainActivity.BG);
        f.setClickable(true);
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(10));
        ImageView close = kit.icon(R.drawable.ic_down, 40, MainActivity.TXT);
        close.setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6));
        close.setBackground(kit.round(MainActivity.CARD, Ui.circle(40)));
        close.setOnClickListener(v -> closeLyrics());
        top.addView(close);
        LinearLayout tc = new LinearLayout(ma);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(kit.dp(14), 0, 0, 0);
        tc.addView(kit.text("LYRICS", Ui.TEXT_CAPTION, MainActivity.SUB, true));
        ma.lyricsTitle = kit.text("", Ui.TEXT_SUBTITLE, MainActivity.TXT, true);
        ma.lyricsTitle.setSingleLine(true); ma.lyricsTitle.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(ma.lyricsTitle);
        top.addView(tc, kit.lp(0, MainActivity.WC, 1));
        f.addView(top);
        ma.lyricsStatus = kit.text("", Ui.TEXT_BODY, MainActivity.SUB, false);
        ma.lyricsStatus.setPadding(kit.dp(24), kit.dp(4), kit.dp(24), 0);
        f.addView(ma.lyricsStatus);
        ma.lyricsScroll = new ScrollView(ma);
        ma.lyricsScroll.setVerticalScrollBarEnabled(false);
        ma.lyricsScroll.setOnTouchListener((v, e) -> {   // v15.0: he's reading on his own, so auto-scroll waits a moment
            ma.lyrTouchAt = android.os.SystemClock.uptimeMillis();
            if (ma.lyrScrollAnim != null) ma.lyrScrollAnim.cancel();
            return false;
        });
        ma.lyricsBody = new LinearLayout(ma);
        ma.lyricsBody.setOrientation(LinearLayout.VERTICAL);
        ma.lyricsBody.setPadding(kit.dp(8), kit.dp(28), kit.dp(8), kit.dp(220));
        ma.lyricsBody.setClipChildren(false);   // v15.6: the sung line's glow may spill into the side margins
        ma.lyricsBody.setClipToPadding(false);
        ma.lyricsScroll.addView(ma.lyricsBody);
        f.addView(ma.lyricsScroll, kit.lp(MainActivity.MP, 0, 1));
        LinearLayout lyBtns = new LinearLayout(ma);
        lyBtns.setGravity(Gravity.CENTER);
        lyBtns.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), 0);
        TextView again = kit.pill("Search again", false);
        again.setOnClickListener(v -> lyricsSearchAgain());
        TextView paste = kit.pill("Paste lyrics", false);
        paste.setOnClickListener(v -> lyricsPaste());
        LinearLayout.LayoutParams bl = kit.lp(MainActivity.WC, MainActivity.WC, 0); bl.setMargins(kit.dp(6), 0, kit.dp(6), 0);
        lyBtns.addView(again, bl);
        lyBtns.addView(paste, new LinearLayout.LayoutParams(bl));
        TextView manual = kit.pill("Search lyrics", false);   // v15.5: pick the right lyrics by hand from a list
        manual.setOnClickListener(v -> { try { LyrSearch.open(ma); } catch (Throwable e) { AppLog.w("lyrics search dialog", e); } });
        lyBtns.addView(manual, new LinearLayout.LayoutParams(bl));
        TextView all = kit.pill("Lyrics for all", false);   // v25.7: lyrics for the whole library at once
        all.setOnClickListener(v -> { try { BulkLyrics.open(ma); } catch (Throwable e) { AppLog.w("bulk lyrics", e); } });
        lyBtns.addView(all, new LinearLayout.LayoutParams(bl));
        TextView card = kit.pill("Share card", false);   // v15.0: lyric lines as a picture
        card.setOnClickListener(v -> shareLyricCard());
        lyBtns.addView(card, new LinearLayout.LayoutParams(bl));
        HorizontalScrollView lyBtnScroll = new HorizontalScrollView(ma);   // four pills don't fit narrow phones in one row
        lyBtnScroll.setHorizontalScrollBarEnabled(false);
        lyBtnScroll.setFillViewport(true);
        lyBtnScroll.addView(lyBtns, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.WC));
        f.addView(lyBtnScroll);
        TextView credit = kit.text("Song file • LRCLIB • lyrics.ovh", Ui.TEXT_CAPTION, MainActivity.SUB, false);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, kit.dp(6), 0, kit.dp(10));
        f.addView(credit);
        return f;
    }

    /** Side padding of a lyric line (room for the sung line's growth and glow). v16.8: re-applied after a rotation. */
    int sidePad() { return (int) (ma.getResources().getDisplayMetrics().widthPixels * 0.035f) + kit.dp(14); }

    void resizeLines() {
        int side = sidePad();
        for (TextView tv : ma.lyricLines) tv.setPadding(side, tv.getPaddingTop(), side, tv.getPaddingBottom());
    }

        void openLyrics(PlayerService.Track t) {
        ma.ensureOverlays();   // v22.0: built on first open
        if (t == null || t.live) { ma.toast("No lyrics for live radio"); return; }
        ma.lyricsFor = t;
        Tr.text(Tr.raw(ma.lyricsTitle), t.title + (TextUtils.isEmpty(t.artist) ? "" : " • " + t.artist));
        ma.lyricsBody.removeAllViews();
        ma.lyricLines.clear(); ma.lyricTimes.clear(); ma.lyricActive = -1;
        Motion.enter(ma.lyricsView, true, 1f, false);   // v17.0 (no-op when it is already open)
        String[] cached = ma.lyricsCache.get(t.uri);
        if (cached == null) cached = diskLyrics(t);
        if (cached != null) { ma.lyricsCache.put(t.uri, cached); showLyrics(t, cached); return; }
        searchLyrics(t, MainActivity.cleanTitle(t.title), t.artist == null || t.artist.startsWith("Unknown") ? "" : t.artist, true);
    }

    /** v17.0: close with the shared transition; false when it was not open (or already closing). */
    boolean closeLyrics() { return PageKit.closeOverlay(ma.lyricsView); }

    static boolean noLyr(String[] r) {
        return r == null || ((r[0] == null || r[0].isEmpty() || r[0].equals("null")) && (r[1] == null || r[1].isEmpty() || r[1].equals("null")) && !"1".equals(r[2]));
    }

    String[] lrclibPick(JSONArray arr, PlayerService.Track t) throws Exception {
        if (arr == null || arr.length() == 0) return null;
        JSONObject best = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            boolean has = !o.optString("syncedLyrics", "").isEmpty() && !"null".equals(o.optString("syncedLyrics")) || !o.optString("plainLyrics", "").isEmpty() && !"null".equals(o.optString("plainLyrics"));
            if (!has) continue;
            if (best == null) best = o;
            if (t.duration > 0 && Math.abs(o.optDouble("duration") * 1000 - t.duration) < 4000) { best = o; break; }
        }
        if (best == null) return null;
        return new String[]{best.optString("syncedLyrics", ""), best.optString("plainLyrics", ""), best.optBoolean("instrumental") ? "1" : ""};
    }

    /** Tries, in order: lyrics inside the song file or a .lrc beside it, LRCLIB (exact, then several searches), lyrics.ovh. */
    void searchLyrics(PlayerService.Track t, String title, String artist, boolean useLocal) {
        ma.lyricsStatus.setText(Tr.t("Searching lyrics…"));
        ma.lyricsStatus.setVisibility(View.VISIBLE);
        ma.lyricsBody.removeAllViews();
        AppExecutors.bg().execute(() -> {
            String[] res = null;
            boolean netErr = false;
            if (useLocal && !t.uri.startsWith("http")) res = Lyr.local(ma, t);
            if (noLyr(res) && !artist.isEmpty()) {
                try {
                    String u = "https://lrclib.net/api/get?track_name=" + MainActivity.enc(title) + "&artist_name=" + MainActivity.enc(artist)
                            + (t.duration > 0 ? "&duration=" + (t.duration / 1000) : "");
                    JSONObject o = new JSONObject(MainActivity.get(u));
                    res = new String[]{o.optString("syncedLyrics", ""), o.optString("plainLyrics", ""), o.optBoolean("instrumental") ? "1" : ""};
                } catch (Exception ignored) { AppLog.w("LyricsScreen/searchLyrics", ignored); }
            }
            if (noLyr(res)) {
                kit.ui.post(() -> { if (ma.lyricsFor == t) ma.lyricsStatus.setText(Tr.t("Searching more sources…")); });
                String[] qs = artist.isEmpty()
                        ? new String[]{"q=" + MainActivity.enc(title)}
                        : new String[]{"q=" + MainActivity.enc((title + " " + artist).trim()), "track_name=" + MainActivity.enc(title) + "&artist_name=" + MainActivity.enc(artist), "track_name=" + MainActivity.enc(title), "q=" + MainActivity.enc(title)};
                for (String q : qs) {
                    try { res = lrclibPick(new JSONArray(MainActivity.get("https://lrclib.net/api/search?" + q)), t); }
                    catch (Exception e) { netErr = true; }
                    if (!noLyr(res)) break;
                }
            }
            if (noLyr(res) && !artist.isEmpty()) {
                try {
                    JSONObject o = new JSONObject(MainActivity.get("https://api.lyrics.ovh/v1/" + MainActivity.enc(artist).replace("+", "%20") + "/" + MainActivity.enc(title).replace("+", "%20")));
                    String ly = o.optString("lyrics", "");
                    if (!ly.trim().isEmpty()) res = new String[]{"", ly.replace("\r\n", "\n").trim(), ""};
                } catch (Exception ignored) { AppLog.w("LyricsScreen/searchLyrics#2", ignored); }
            }
            if (noLyr(res) && netErr) res = new String[]{"", "", "err"};
            else if (noLyr(res)) res = null;
            final String[] r = res;
            kit.ui.post(() -> {
                if (r != null && !"err".equals(r[2])) { ma.lyricsCache.put(t.uri, r); saveDiskLyrics(t, r); }
                if (ma.lyricsFor == t) showLyrics(t, r);
            });
        });
    }

    void lyricsSearchAgain() {
        PlayerService.Track t = ma.lyricsFor;
        if (t == null) return;
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        EditText ti = kit.input("Title"); ti.setText(MainActivity.cleanTitle(t.title));
        EditText ar = kit.input("Artist"); ar.setText(t.artist == null || t.artist.startsWith("Unknown") ? "" : t.artist);
        box.addView(ti);
        LinearLayout.LayoutParams l2 = kit.lp(MainActivity.MP, MainActivity.WC, 0); l2.topMargin = kit.dp(10);
        box.addView(ar, l2);
        ma.new SBuilder(ma).setTitle("Search with other words").setView(box)
                .setPositiveButton("Search again", (d, w) -> searchLyrics(t, ti.getText().toString().trim(), ar.getText().toString().trim(), false))
                .setNegativeButton("Cancel", null).show();
    }

    void lyricsPaste() {
        PlayerService.Track t = ma.lyricsFor;
        if (t == null) return;
        EditText e = kit.input("Paste or type the lyrics here");
        e.setSingleLine(false);
        e.setMinLines(6); e.setMaxLines(14);
        e.setGravity(Gravity.TOP | Gravity.START);
        String[] cur = ma.lyricsCache.get(t.uri);
        if (cur != null) e.setText(!TextUtils.isEmpty(cur[0]) && !"null".equals(cur[0]) ? cur[0] : (cur[1] == null || "null".equals(cur[1]) ? "" : cur[1]));
        FrameLayout box = new FrameLayout(ma);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        box.addView(e);
        ma.new SBuilder(ma).setTitle("Paste lyrics").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String txt = e.getText().toString().trim();
                    if (txt.isEmpty()) return;
                    boolean synced = java.util.regex.Pattern.compile("(?m)^\\s*\\[\\d+:\\d+").matcher(txt).find();
                    String[] r = synced ? new String[]{txt, "", ""} : new String[]{"", txt, ""};
                    ma.lyricsCache.put(t.uri, r);
                    boolean keep = ma.prefs.getBoolean("lyrOffline", true);
                    ma.prefs.edit().putBoolean("lyrOffline", true).apply();
                    saveDiskLyrics(t, r);
                    if (!keep) ma.prefs.edit().putBoolean("lyrOffline", false).apply();
                    if (ma.lyricsFor == t) showLyrics(t, r);
                    ma.toast("Lyrics saved");
                }).setNegativeButton("Cancel", null).show();
    }

    /** v25.8: read the lyrics file in the background at start, so opening lyrics never reads it on the UI thread. */
    void preload() {
        final java.io.File f = new java.io.File(ma.getFilesDir(), "lyrics.json");
        AppExecutors.io().execute(() -> {
            JSONObject o = null;
            try {
                if (f.exists()) {
                    byte[] b = new byte[(int) f.length()];
                    try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { Lyr.read(in, b); }
                    o = new JSONObject(new String(b, "UTF-8"));
                }
            } catch (Throwable e) { AppLog.w("LyricsScreen/preload", e); }
            final JSONObject got = o;
            if (got != null) kit.ui.post(() -> { if (ma.lyrDisk == null) ma.lyrDisk = got; });
        });
    }

    JSONObject lyrStore() {
        if (ma.lyrDisk != null) return ma.lyrDisk;
        try {
            java.io.File f = new java.io.File(ma.getFilesDir(), "lyrics.json");
            if (f.exists()) {
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int o = 0, n; while (o < b.length && (n = in.read(b, o, b.length - o)) > 0) o += n; }
                ma.lyrDisk = new JSONObject(new String(b, "UTF-8"));
            }
        } catch (Exception ignored) { AppLog.w("LyricsScreen/lyrStore", ignored); }
        if (ma.lyrDisk == null) ma.lyrDisk = new JSONObject();
        return ma.lyrDisk;
    }

    String[] diskLyrics(PlayerService.Track t) {
        try {
            JSONArray a = lyrStore().optJSONArray(LyrSearch.uriKey(t));   // v15.5: a manual pick for this exact song wins
            if (a == null || a.length() != 3) a = lyrStore().optJSONArray(MainActivity.lyrKey(t));
            if (a != null && a.length() == 3) return new String[]{a.getString(0), a.getString(1), a.getString(2)};
        } catch (Exception ignored) { AppLog.w("LyricsScreen/diskLyrics", ignored); }
        return null;
    }

    void saveDiskLyrics(PlayerService.Track t, String[] r) {
        if (!ma.prefs.getBoolean("lyrOffline", true) || r == null) return;
        boolean empty = (r[0] == null || r[0].isEmpty() || "null".equals(r[0])) && (r[1] == null || r[1].isEmpty() || "null".equals(r[1])) && !"1".equals(r[2]);
        if (empty) return;
        try {
            JSONArray a = new JSONArray(); a.put(r[0] == null ? "" : r[0]); a.put(r[1] == null ? "" : r[1]); a.put(r[2] == null ? "" : r[2]);
            JSONObject st = lyrStore();
            synchronized (st) { st.put(MainActivity.lyrKey(t), a); }
            LyrSearch.write(ma, st);   // v25.8: one batched, atomic writer (was a second, unlocked one here)
        } catch (Exception ignored) { AppLog.w("LyricsScreen/saveDiskLyrics#2", ignored); }
    }

    /** One synced lyric line: start time and text ("♪" for an empty line). */
    static final class LrcLine {
        final long ms; final String text;
        LrcLine(long ms, String text) { this.ms = ms; this.text = text; }
    }

    static final java.util.regex.Pattern LRC_TAG = java.util.regex.Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]\\s*");

    /** Synced (LRC) lyrics -> lines in time order. Metadata lines ([ar:..], [ti:..]) and untimed lines are skipped.
     *  v16.6: a line with several time tags ("[00:12.00][00:45.10]Chorus", the compressed LRC form) becomes one line
     *  per tag; before, only the first tag counted and the rest showed up as text. */
    static List<LrcLine> parseLrc(String synced) {
        List<LrcLine> out = new ArrayList<>();
        if (synced == null) return out;
        for (String line : synced.split("\n")) {
            String l = line.trim();
            java.util.regex.Matcher m = LRC_TAG.matcher(l);
            List<Long> times = new ArrayList<>();
            int at = 0;
            while (m.find(at) && m.start() == at) {
                long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
                if (m.group(3) != null) { String fr = (m.group(3) + "00").substring(0, 3); ms += Long.parseLong(fr); }
                times.add(ms);
                at = m.end();
            }
            if (times.isEmpty()) continue;
            String txt = l.substring(at);
            if (txt.isEmpty()) txt = "♪";
            for (long ms : times) out.add(new LrcLine(ms, txt));
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(a.ms, b.ms));   // stable: equal times keep file order
        return out;
    }

    /** v17.1: shared empty state with the existing lyric-search dialog as its action. */
    private void noLyrics() {
        ma.lyricsStatus.setVisibility(View.GONE);
        ma.lyricsBody.addView(ma.pageKit.emptyState(R.drawable.ic_note, "No lyrics found for this song.", "Search lyrics",
                () -> LyrSearch.open(ma)));
    }

    void showLyrics(PlayerService.Track t, String[] r) {
        ma.lyricsBody.removeAllViews();
        ma.lyricLines.clear(); ma.lyricTimes.clear(); ma.lyricActive = -1;
        if (r == null) { noLyrics(); return; }
        if ("err".equals(r[2])) { Tr.text(ma.lyricsStatus, "Couldn't reach the lyrics service. Check your internet."); return; }
        if ("1".equals(r[2])) { Tr.text(ma.lyricsStatus, "This one's instrumental ♪"); return; }
        String synced = r[0] == null || r[0].equals("null") ? "" : r[0];
        String plain = r[1] == null || r[1].equals("null") ? "" : r[1];
        if (synced.isEmpty() && plain.isEmpty()) { noLyrics(); return; }
        ma.lyricsStatus.setVisibility(View.GONE);
        if (!synced.isEmpty()) {
            final boolean kar = KaraokeLyrics.karaokeOn(ma);
            for (LrcLine ll : parseLrc(synced)) {
                final long ms = ll.ms;
                String txt = ll.text;
                TextView tv;
                if (kar) {   // v15.0 karaoke line: fills as it's sung
                    KaraokeLyrics.KLine kl = new KaraokeLyrics.KLine(ma);
                    kl.setLine(txt);
                    kl.start = ms;
                    kl.setTextSize(22); kl.setTextColor(MainActivity.SUB);   // lyrics keep their own sizes
                    Fonts.weight(kl, Ui.W_BOLD);
                    Tr.raw(kl);
                    tv = kl;
                } else tv = kit.text(KaraokeLyrics.WORD_TAG.matcher(txt).replaceAll("").trim().isEmpty() ? "♪" : KaraokeLyrics.WORD_TAG.matcher(txt).replaceAll("").trim(), Ui.TEXT_TITLE, MainActivity.SUB, true);
                // v15.6: the sung line grows a little; side padding leaves room for that growth plus its glow,
                // so a long line wraps inside the frame instead of running past the screen edge
                int side = sidePad();
                tv.setPadding(side, kit.dp(12), side, kit.dp(12));
                tv.setLineSpacing(kit.dp(4), 1f);
                final long seekMs = ms;
                tv.setOnClickListener(v -> { PlayerService s = PlayerService.inst; if (s != null && PlayerService.current() == t) s.seekTo((int) seekMs); });
                ma.lyricsBody.addView(tv);
                ma.lyricLines.add(tv); ma.lyricTimes.add(ms);
            }
            for (int i = 0; i < ma.lyricLines.size(); i++) {   // each karaoke line ends where the next begins
                TextView lt = ma.lyricLines.get(i);
                if (lt instanceof KaraokeLyrics.KLine) ((KaraokeLyrics.KLine) lt).end = i + 1 < ma.lyricTimes.size() ? ma.lyricTimes.get(i + 1) : ma.lyricTimes.get(i) + 6000;
            }
        } else {
            TextView tv = kit.text(plain, 19, MainActivity.TXT, true);
            tv.setLineSpacing(kit.dp(6), 1f);
            ma.lyricsBody.addView(tv);
        }
    }

    void tickLyrics() {
        if (ma.lyricsView == null || ma.lyricsView.getVisibility() != View.VISIBLE || ma.lyricTimes.isEmpty()) return;
        PlayerService s = PlayerService.inst;
        if (s == null || PlayerService.current() != ma.lyricsFor) return;
        int pos = s.position();
        int idx = -1;
        for (int i = 0; i < ma.lyricTimes.size(); i++) if (ma.lyricTimes.get(i) <= pos + 300) idx = i; else break;
        if (idx != ma.lyricActive) lyricLineChanged(idx);
        // v15.0 karaoke: keep the sweep moving every frame between these 250 ms ticks
        ma.kSamplePos = pos; ma.kSampleAt = android.os.SystemClock.uptimeMillis(); ma.kPlaying = s.isPlaying();
        if (ma.lyricActive >= 0 && ma.lyricActive < ma.lyricLines.size() && ma.lyricLines.get(ma.lyricActive) instanceof KaraokeLyrics.KLine) {
            KaraokeLyrics.KLine kl = (KaraokeLyrics.KLine) ma.lyricLines.get(ma.lyricActive);
            if (Math.abs(pos - ma.kShown) > 400 || pos > ma.kShown) ma.kShown = pos;
            kl.setFill(kl.offsetAt(ma.kShown));
            if (!ma.karaokeRunning && ma.kPlaying && !LookPrefs.calm(ma)) { ma.karaokeRunning = true; ma.lyricsScroll.postOnAnimation(ma.karaokeFrame); }
        }
    }

    void lyricLineChanged(int idx) {
        boolean kar = KaraokeLyrics.karaokeOn(ma);
        if (ma.lyricActive >= 0 && ma.lyricActive < ma.lyricLines.size()) {
            TextView old = ma.lyricLines.get(ma.lyricActive);
            old.setTextColor(MainActivity.SUB);
            old.getPaint().setShader(null);
            if (old instanceof KaraokeLyrics.KLine) ((KaraokeLyrics.KLine) old).setFill(-1f);
            old.animate().scaleX(1f).scaleY(1f).alpha(0.55f).setDuration(260).start();
        }
        ma.lyricActive = idx;
        for (int i = 0; i < ma.lyricLines.size(); i++) {
            if (i == idx) continue;
            int dist = idx < 0 ? 3 : Math.abs(i - idx);
            ma.lyricLines.get(i).setAlpha(dist <= 1 ? 0.6f : dist == 2 ? 0.42f : 0.28f);
        }
        if (kar) KaraokeLyrics.softenLines(ma, ma.lyricLines, idx);
        if (idx >= 0) {
            TextView tv = ma.lyricLines.get(idx);
            tv.setTextColor(MainActivity.TXT);
            if (tv.getWidth() > 0 && tv.getHeight() > 0) { tv.setPivotX(tv.getWidth() / 2f); tv.setPivotY(tv.getHeight() / 2f); }
            else if (Build.VERSION.SDK_INT >= 28) tv.resetPivot();   // v15.6: never pin the pivot to the left edge before layout
            if (tv instanceof KaraokeLyrics.KLine) {
                ma.kShown = ma.lyricTimes.get(idx);
                ((KaraokeLyrics.KLine) tv).activate(MainActivity.ACCENT, MainActivity.ACCENT2, MainActivity.TXT, kit.dp(7));
            } else {
                float lw = Math.max(1, tv.getWidth());
                tv.getPaint().setShader(new android.graphics.LinearGradient(0, 0, lw, 0, MainActivity.ACCENT, MainActivity.ACCENT2, android.graphics.Shader.TileMode.CLAMP));
            }
            tv.setScaleX(0.94f); tv.setScaleY(0.94f); tv.setAlpha(0.6f);
            tv.animate().scaleX(1.05f).scaleY(1.05f).alpha(1f).setDuration(380)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
            // v15.6: centre the whole sung block (it may wrap to several lines), a touch above the middle
            int y = Math.max(0, tv.getTop() + tv.getHeight() / 2 - (int) (ma.lyricsScroll.getHeight() * 0.42f));
            if (!kar) ma.lyricsScroll.smoothScrollTo(0, y);
            else if (android.os.SystemClock.uptimeMillis() - ma.lyrTouchAt > 2500) {
                // smooth, unhurried glide to the sung line
                if (ma.lyrScrollAnim != null) ma.lyrScrollAnim.cancel();
                int from = ma.lyricsScroll.getScrollY();
                if (LookPrefs.calm(ma) || Math.abs(y - from) > ma.lyricsScroll.getHeight() * 2) ma.lyricsScroll.scrollTo(0, y);
                else {
                    final android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, y);
                    va.setDuration(560);
                    va.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
                    va.addUpdateListener(an -> ma.lyricsScroll.scrollTo(0, (int) an.getAnimatedValue()));
                    ma.lyrScrollAnim = va;
                    va.start();
                }
            }
        }
    }

    /** v15.0: pick lyric lines and share them as a picture card. */
    void shareLyricCard() {
        PlayerService.Track t = ma.lyricsFor;
        if (t == null) return;
        List<String> lines = new ArrayList<>();
        int pre = -1;
        if (!ma.lyricLines.isEmpty()) {
            for (int i = 0; i < ma.lyricLines.size(); i++) {
                String x = String.valueOf(ma.lyricLines.get(i).getText()).trim();
                if (x.isEmpty() || "♪".equals(x)) continue;
                if (i == ma.lyricActive) pre = lines.size();
                lines.add(x);
            }
        } else {
            String[] r = ma.lyricsCache.get(t.uri);
            String plain = r == null || r[1] == null || "null".equals(r[1]) ? "" : r[1];
            for (String x : plain.split("\n")) if (!x.trim().isEmpty()) lines.add(x.trim());
        }
        LyricsShareCard.shareLyrics(ma, t, lines, pre);
    }
}
