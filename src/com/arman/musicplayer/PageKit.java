package com.arman.musicplayer;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;

/**
 * Shared builders for the online pages: page stack, section titles, carousels, cards, track rows, overlays.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class PageKit {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    PageKit(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    LinearLayout newPage() {
        shelfRetry = null;   // v21.6: a sub-page's shelves don't re-run the home feed
        ScrollView sv = new ScrollView(ma);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        LinearLayout col = new LinearLayout(ma);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, kit.dp(6), 0, kit.dp(24));
        sv.addView(col);
        final View under = ma.pages.isEmpty() ? null : ma.pages.get(ma.pages.size() - 1);
        ma.navTok++;
        ma.pages.add(sv);
        ma.pageHost.addView(sv);
        if (under != null) {   // v17.0: the new page slides in from the end side, the old one steps back toward the start
            Motion.exit(under, false, Feel.UNDER, true, () -> under.setVisibility(View.GONE));
            Motion.enter(sv, true, 1f, true);
        }
        return col;
    }

    void popPage() {
        if (ma.pages.size() <= 1) return;
        final View top = ma.pages.remove(ma.pages.size() - 1);
        View under = ma.pages.get(ma.pages.size() - 1);
        ma.pageToken++; ma.navTok++;
        // v17.0: the page leaves toward the end side; the one below comes back from the start side
        Motion.exit(top, true, 1f, true, () -> { if (top.getParent() instanceof ViewGroup) ((ViewGroup) top.getParent()).removeView(top); });
        Motion.enter(under, false, Feel.UNDER, true);
    }

    // ---- small builders ----
    TextView sectionTitle(LinearLayout col, String s) {
        TextView t = kit.text(s, Ui.TEXT_TITLE, MainActivity.TXT, true);
        t.setPadding(kit.dp(16), kit.dp(20), kit.dp(16), kit.dp(10));
        if (MainActivity.EMBER) emberText(t);
        col.addView(t);
        return t;
    }

    /** Coral Ember headings: painted coral → orange like the workout app. */
    void emberText(TextView t) {
        t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            float w = Math.max(1, t.getPaint().measureText(String.valueOf(t.getText())));
            t.getPaint().setShader(new android.graphics.LinearGradient(0, 0, w, 0, 0xFFFF6A82, 0xFFFFB25E, android.graphics.Shader.TileMode.CLAMP));
        });
    }

    /** v13.1: the playing row glows in the song's cover colours instead of a flat grey card. */
    GradientDrawable nowRowBg() {
        int a = ma.liveA == 0 ? MainActivity.ACCENT : ma.liveA, b = ma.liveB == 0 ? MainActivity.ACCENT2 : ma.liveB;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{(a & 0x00FFFFFF) | 0x38000000, (b & 0x00FFFFFF) | 0x10000000});
        g.setCornerRadius(kit.dp(Ui.MEDIUM));
        return g;
    }

    /** v13.1: a greeting at the top of the Online home that follows the time of day. */
    void greeting(LinearLayout col) {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String hi = h < 5 ? "Late night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : h < 21 ? "Good evening" : "Good night";
        String sub = h < 5 ? "Something deep and quiet?" : h < 12 ? "A clear start: focus sounds are ready" : h < 17 ? "Keep the flow going" : h < 21 ? "Time to slow down" : "Ambient and sleep sounds for the night";
        String name = ma.getSharedPreferences("ui", MainActivity.MODE_PRIVATE).getString("userName", "");   // v14.1: no built-in name (the app is shared with friends)
        TextView t = kit.text(Tr.t(hi) + (name.isEmpty() ? "" : ", " + name), Ui.TEXT_DISPLAY, MainActivity.TXT, true);
        t.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), 0);
        if (MainActivity.EMBER) emberText(t);
        col.addView(t);
        TextView s = kit.text(Tr.t(sub), Ui.TEXT_SMALL, MainActivity.SUB, false);
        s.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(2));
        col.addView(s);
    }

    /** v17.1: a skeleton (a few grey rounded rows) instead of a plain "Loading…" line. */
    View loadingLine(LinearLayout col) { return skeleton(col, EmptyKit.ROWS_DEFAULT); }

    View skeleton(LinearLayout col, int rows) {
        rows = EmptyKit.clampRows(rows);
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(6));
        box.setContentDescription(Tr.t("Loading…"));
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        int c = EmptyKit.barColor(MainActivity.TXT, MainActivity.LIGHT);
        for (int i = 0; i < rows; i++) {
            LinearLayout r = new LinearLayout(ma);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, kit.dp(6), 0, kit.dp(6));
            View sq = new View(ma);
            sq.setBackground(kit.round(c, Ui.MEDIUM));
            r.addView(sq, kit.lp(kit.dp(44), kit.dp(44), 0));
            LinearLayout bars = new LinearLayout(ma);
            bars.setOrientation(LinearLayout.VERTICAL);
            bars.setPaddingRelative(kit.dp(12), 0, 0, 0);
            bars.addView(bar(c, 12, EmptyKit.titleFrac(i)));
            View gap = new View(ma);
            bars.addView(gap, kit.lp(1, kit.dp(8), 0));
            bars.addView(bar(c, 10, EmptyKit.subFrac(i)));
            r.addView(bars, kit.lp(0, MainActivity.WC, 1));
            box.addView(r);
        }
        col.addView(box);
        // soft pulse at the Animations level (Off: still rows), stopped as soon as it leaves the screen
        final int lvl = Touch.level(ma);
        if (EmptyKit.shimmerMs(lvl) > 0) try {
            final android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(box, "alpha", 1f, EmptyKit.shimmerLow(lvl));
            pulse.setDuration(EmptyKit.shimmerMs(lvl));
            pulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.setRepeatCount(60);
            box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { if (!pulse.isStarted()) pulse.start(); }
                @Override public void onViewDetachedFromWindow(View v) { pulse.cancel(); }
            });
        } catch (Throwable x) { AppLog.w("skeleton pulse", x); }
        return box;
    }

    /** One rounded bar, a fraction of the row wide (weight trick keeps it RTL-correct). */
    private View bar(int color, int hDp, float frac) {
        LinearLayout row = new LinearLayout(ma);
        View b = new View(ma);
        b.setBackground(kit.round(color, hDp / 2f));
        row.addView(b, kit.lp(0, kit.dp(hDp), frac));
        row.addView(new View(ma), kit.lp(0, kit.dp(hDp), 1f - frac));
        return row;
    }

    // ---------- v17.1: shared empty state ----------
    /** An empty state: theme-tinted icon, one short line, and an optional pill action. */
    LinearLayout emptyState(int icon, String msg, String action, Runnable run) {
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        fillEmpty(box, icon, msg, action, run);
        return box;
    }

    void fillEmpty(LinearLayout box, int icon, String msg, String action, Runnable run) {
        box.removeAllViews();
        boolean land = ma.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        box.setPadding(kit.dp(24), kit.dp(land ? 12 : 28), kit.dp(24), kit.dp(land ? 8 : 20));
        ImageView i = kit.icon(icon, EmptyKit.ICON_DP, EmptyKit.iconTint(MainActivity.ACCENT, MainActivity.BG));
        i.setContentDescription(null);
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(i);
        TextView t = kit.text(msg, Ui.TEXT_BODY, MainActivity.SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(0, kit.dp(10), 0, 0);
        box.addView(t, kit.lp(MainActivity.WC, MainActivity.WC, 0));
        if (action != null && run != null) {
            TextView b = kit.pill(action, false);
            b.setTextSize(Ui.TEXT_SMALL);
            b.setTextColor(MainActivity.ACCENT);
            b.setOnClickListener(v -> { try { run.run(); } catch (Throwable e) { AppLog.w("empty action", e); } });
            LinearLayout.LayoutParams bl = kit.lp(MainActivity.WC, MainActivity.WC, 0);
            bl.topMargin = kit.dp(14);
            box.addView(b, bl);
        }
    }

    TextView badge(String src) {
        TextView b = kit.text(src, 9, Color.WHITE, true);
        int c = "Audius".equals(src) ? 0xFFA21CAF : "Jamendo".equals(src) ? 0xFFE11D48 : "ccMixter".equals(src) ? 0xFFD97706 : "Archive".equals(src) ? 0xFF475569 : "Deezer".equals(src) ? 0xFF7C3AED : "Podcast".equals(src) ? 0xFF16A34A : "Audiobook".equals(src) ? 0xFFB45309 : 0xFF0EA5E9;
        b.setBackground(kit.round(c, Ui.SMALL));
        b.setPadding(kit.dp(4), kit.dp(1), kit.dp(4), kit.dp(1));
        return b;
    }

    LinearLayout carousel(LinearLayout col) {
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(kit.dp(16), 0, kit.dp(8), 0);
        LinearLayout row = new LinearLayout(ma);
        hs.addView(row);
        col.addView(hs);
        Depth.coverFlow(hs, row);   // v24.7
        carouselPlaceholder(row);   // v21.5: shelves no longer sit blank while loading or after a failed load
        return row;
    }

    View entCard(MainActivity.Ent e) {
        boolean artist = e.kind == 0;
        int w = artist ? 112 : 140;
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(artist ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        c.setPadding(0, 0, kit.dp(12), 0);
        ImageView a = kit.art(artist ? w / 2f : Ui.MEDIUM);
        ImageLoader.load(ma, e.art, a, new Depth.Monogram(ma, e.name), R.drawable.art_placeholder, 400);
        c.addView(a, kit.lp(kit.dp(w), kit.dp(w), 0));
        TextView t1 = Tr.raw(kit.text(e.name, Ui.TEXT_BODY, MainActivity.TXT, true));
        t1.setMaxLines(2); t1.setEllipsize(TextUtils.TruncateAt.END);
        t1.setPadding(0, kit.dp(8), 0, 0);
        if (artist) t1.setGravity(Gravity.CENTER);
        c.addView(t1, kit.lp(kit.dp(w), MainActivity.WC, 0));
        LinearLayout l2 = new LinearLayout(ma);
        l2.setGravity(Gravity.CENTER_VERTICAL | (artist ? Gravity.CENTER_HORIZONTAL : Gravity.START));
        l2.setPadding(0, kit.dp(3), 0, 0);
        l2.addView(badge(e.src));
        if (!TextUtils.isEmpty(e.sub)) {
            TextView t2 = kit.text(e.sub, Ui.TEXT_CAPTION, MainActivity.SUB, false);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            t2.setPadding(kit.dp(4), 0, 0, 0);
            l2.addView(t2, kit.lp(MainActivity.WC, MainActivity.WC, 0));
        }
        c.addView(l2, kit.lp(kit.dp(w), MainActivity.WC, 0));
        c.setOnClickListener(x -> { if (artist) ma.artistPages.openArtist(e); else ma.artistPages.openEntAlbum(e); });
        Depth.card(c);   // v24.5
        return c;
    }

    View trackRow(List<PlayerService.Track> list, int i, boolean showArt, boolean number) {
        PlayerService.Track t = list.get(i);
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(kit.dp(16), kit.dp(Ui.ROW_PAD_V), kit.dp(6), kit.dp(Ui.ROW_PAD_V));
        if (number) {
            TextView n = kit.text(String.valueOf(i + 1), Ui.TEXT_BODY, MainActivity.SUB, true);
            n.setGravity(Gravity.CENTER);
            row.addView(n, kit.lp(kit.dp(26), MainActivity.WC, 0));
        }
        if (showArt) {
            ImageView a = kit.art(Ui.MEDIUM);
            ImageLoader.load(ma, t.art, a, new Depth.Monogram(ma, t.title), R.drawable.art_placeholder, 160);
            LinearLayout.LayoutParams al = kit.lp(kit.dp(Ui.ROW_ART), kit.dp(Ui.ROW_ART), 0);
            if (number) al.setMarginStart(kit.dp(6));
            row.addView(a, al);
        }
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(kit.dp(12), 0, kit.dp(6), 0);
        TextView t1 = Tr.raw(kit.text(t.title, Ui.TEXT_LEAD, MainActivity.TXT, true));
        t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t1);
        LinearLayout l2 = new LinearLayout(ma);
        l2.setGravity(Gravity.CENTER_VERTICAL);
        l2.setPadding(0, kit.dp(2), 0, 0);
        l2.addView(badge(t.source));
        String subLine = t.subtitle;
        if ("Podcast".equals(t.source) || "Audiobook".equals(t.source)) {
            int pp = ma.getSharedPreferences("podpos", MainActivity.MODE_PRIVATE).getInt(t.uri, 0);
            if (ma.getSharedPreferences("played", MainActivity.MODE_PRIVATE).getBoolean(t.uri, false)) subLine = "✓ Played • " + subLine;
            else if (pp > 0) subLine = "▶ " + MainActivity.mmss(pp) + " • " + subLine;
            java.io.File ef = PlayerService.epFile(t);
            if (ef != null && ef.exists()) subLine = "⬇ " + subLine;
        }
        if (!t.live && t.duration >= 600000 && !"Podcast".equals(t.source) && !"Audiobook".equals(t.source))
            subLine = subLine + " • " + (t.duration / 60000) + " " + Tr.t("min");   // v13.2: long pieces show their length
        TextView t2 = kit.text(Bidi.iso(subLine), Ui.TEXT_SMALL, MainActivity.SUB, false);   // v21.8: parts keep reading order
        t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
        t2.setPadding(kit.dp(6), 0, 0, 0);
        l2.addView(t2);
        tx.addView(l2);
        if (list == ma.detailTracks && ma.currentDetail != null && ma.currentDetail.key != null && ma.currentDetail.key.startsWith("smart:")
                && ma.prefs.getBoolean("showWhy", true) && Taste.why.containsKey(t.uri)) {
            TextView w = kit.text("✦ " + Tr.t(Taste.why.get(t.uri)), Ui.TEXT_CAPTION, MainActivity.ACCENT, false);
            w.setSingleLine(true); w.setEllipsize(TextUtils.TruncateAt.END);
            w.setPadding(0, kit.dp(2), 0, 0);
            tx.addView(w);
        }
        row.addView(tx, kit.lp(0, MainActivity.WC, 1));
        if (ma.trackMenu.canDownload(t)) {
            ImageView dl = kit.icon(R.drawable.ic_download, 38, MainActivity.SUB);
            dl.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            dl.setOnClickListener(x -> ma.trackMenu.download(t, true));
            row.addView(dl);
        }
        ImageView more = kit.icon(R.drawable.ic_more, 38, MainActivity.SUB);
        more.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        more.setOnClickListener(x -> ma.trackMenu.showTrackMenu(x, t));
        row.addView(more);
        row.setOnClickListener(x -> PlayerService.playQueue(ma, list, i));
        row.setOnLongClickListener(x -> { ma.trackMenu.showTrackMenu(x, t); return true; });
        return row;
    }

    void addTracks(LinearLayout col, List<PlayerService.Track> list, int max, boolean number) {
        try {   // v10.0: same song from two sources shows once, your own copy first
            List<PlayerService.Track> d = Taste.dedupe(list, Taste.localIndex(new ArrayList<>(lib.allLocal)));
            if (d.size() != list.size() || !d.equals(list)) { list.clear(); list.addAll(d); }
        } catch (Exception ignored) { AppLog.w("PageKit/addTracks", ignored); }
        for (int i = 0; i < Math.min(max, list.size()); i++) col.addView(trackRow(list, i, true, number));
    }

    LinearLayout actionRow(LinearLayout col, List<PlayerService.Track> tracks, boolean withDownload) {
        LinearLayout acts = new LinearLayout(ma);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(4));
        TextView play = kit.pill("▶  Play", true);
        TextView shuf = kit.pill("Shuffle", false);
        LinearLayout.LayoutParams l1 = kit.lp(MainActivity.WC, MainActivity.WC, 0); l1.setMarginEnd(kit.dp(8));
        acts.addView(play, l1);
        acts.addView(shuf, l1);
        play.setOnClickListener(x -> { if (!tracks.isEmpty()) { PlaybackState.get().setShuffle(false); PlayerService.playQueue(ma, tracks, 0); } });
        shuf.setOnClickListener(x -> { if (!tracks.isEmpty()) { PlaybackState.get().setShuffle(true); PlayerService.playQueue(ma, tracks, ma.rnd.nextInt(tracks.size())); } });
        if (withDownload) {
            TextView dl = kit.pill("Download all", false);
            acts.addView(dl, l1);
            dl.setOnClickListener(x -> {
                int n = 0;
                for (PlayerService.Track t : tracks) if (ma.trackMenu.canDownload(t)) { ma.trackMenu.download(t, false); n++; }
                ma.toast(n == 0 ? "These tracks can't be downloaded" : "Downloading " + n + " songs to Music/Armusic");
            });
        }
        col.addView(acts);
        return acts;
    }

    /** v13: a section that opens on tap and only then loads (saves data and makes the Online tab faster). */
    void fold(LinearLayout col, String title, String sub, final java.util.function.Consumer<LinearLayout> load) {
        LinearLayout head = new LinearLayout(ma);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(12));
        head.setBackground(kit.round(MainActivity.CARD, Ui.LARGE));
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(kit.text(title, Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        tx.addView(kit.text(sub, Ui.TEXT_SMALL, MainActivity.SUB, false));
        head.addView(tx, kit.lp(0, MainActivity.WC, 1));
        final TextView arrow = kit.text("⌄", Ui.TEXT_TITLE, MainActivity.SUB, true);
        head.addView(arrow);
        LinearLayout.LayoutParams hl = kit.lp(MainActivity.MP, MainActivity.WC, 0);
        hl.setMargins(kit.dp(16), kit.dp(14), kit.dp(16), 0);
        col.addView(head, hl);
        final LinearLayout fc = new LinearLayout(ma);
        fc.setOrientation(LinearLayout.VERTICAL);
        fc.setVisibility(View.GONE);
        col.addView(fc);
        final boolean[] loaded = {false};
        head.setOnClickListener(x -> {
            boolean open = fc.getVisibility() != View.VISIBLE;
            fc.setVisibility(open ? View.VISIBLE : View.GONE);
            arrow.setText(open ? "⌃" : "⌄");
            if (open && !loaded[0]) {
                loaded[0] = true;
                try { load.accept(fc); } catch (Throwable t) { AppLog.w("fold " + title, t); }
            }
        });
    }

    TextView moreLink(String s, Runnable r) {
        TextView t = kit.text(s + "  ›", Ui.TEXT_BODY, MainActivity.ACCENT, true);
        t.setPadding(kit.dp(16), kit.dp(10), kit.dp(16), kit.dp(4));
        t.setOnClickListener(x -> r.run());
        return t;
    }

    void openTrackList(String title, List<PlayerService.Track> tracks) {
        LinearLayout col = newPage();
        col.addView(pageHeader(title, null));
        actionRow(col, tracks, false);
        addTracks(col, tracks, tracks.size(), true);
    }

    LinearLayout pageHeader(String title, String sub) {
        LinearLayout h = new LinearLayout(ma);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(kit.dp(12), kit.dp(4), kit.dp(16), kit.dp(4));
        ImageView back = kit.icon(R.drawable.ic_back, 38, MainActivity.TXT);
        back.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        back.setBackground(kit.round(MainActivity.CARD, Ui.circle(38)));
        back.setOnClickListener(x -> popPage());
        h.addView(back);
        LinearLayout tc = new LinearLayout(ma);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(kit.dp(12), 0, 0, 0);
        TextView t = kit.text(title, Ui.TEXT_TITLE, MainActivity.TXT, true);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(t);
        if (sub != null) tc.addView(kit.text(sub, Ui.TEXT_SMALL, MainActivity.SUB, false));
        h.addView(tc, kit.lp(0, MainActivity.WC, 1));
        return h;
    }

    TextView previewNote() {
        TextView t = kit.text("Deezer plays free 30-second previews. Use ⋮ → Full song in… to hear the whole track.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        t.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), 0);
        return t;
    }

    /** v21.5: grey cards while a shelf loads; they go away when the first real card lands,
     *  and after CAROUSEL_WAIT_MS with nothing loaded the shelf says so instead of staying blank. */
    static final long CAROUSEL_WAIT_MS = 25000;
    static final String PH = "carouselPh";

    /** v21.7: fills a shelf and remembers it; when the source returned nothing, shows the last good copy. */
    void fillShelf(LinearLayout row, String key, java.util.List<MainActivity.Ent> l) {
        java.util.List<MainActivity.Ent> show = l;
        if (l == null || l.isEmpty()) show = ShelfCache.load(ma, key);
        else ShelfCache.save(ma, key, l);
        if (show == null) return;
        for (MainActivity.Ent e : show) row.addView(entCard(e));
    }

    /** v21.6: what a failed shelf re-runs when tapped; set by the page that builds the shelves. */
    Runnable shelfRetry;

    void carouselPlaceholder(LinearLayout row) {
        final Runnable retry = shelfRetry;
        int c = EmptyKit.barColor(MainActivity.TXT, MainActivity.LIGHT);
        LinearLayout ph = new LinearLayout(ma);
        ph.setTag(PH);
        ph.setContentDescription(Tr.t("Loading…"));
        for (int i = 0; i < 3; i++) {
            LinearLayout card = new LinearLayout(ma);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(0, 0, kit.dp(12), 0);
            View a = new View(ma);
            a.setBackground(kit.round(c, Ui.MEDIUM));
            card.addView(a, kit.lp(kit.dp(130), kit.dp(130), 0));
            View t = new View(ma);
            t.setBackground(kit.round(c, Ui.PILL));
            LinearLayout.LayoutParams tl = kit.lp(kit.dp(90), kit.dp(10), 0);
            tl.topMargin = kit.dp(10);
            card.addView(t, tl);
            ph.addView(card);
        }
        row.addView(ph);
        row.setOnHierarchyChangeListener(new android.view.ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) {
                if (PH.equals(child.getTag())) return;
                View old = row.findViewWithTag(PH);
                if (old != null) row.post(() -> row.removeView(old));
            }
            @Override public void onChildViewRemoved(View parent, View child) { }
        });
        row.postDelayed(() -> {
            View old = row.findViewWithTag(PH);
            if (old == null || !row.isAttachedToWindow()) return;
            row.removeView(old);
            if (carouselEmpty(row.getChildCount())) {
                TextView e = emptyLine(retry == null ? "Couldn't load right now" : "Couldn't load right now • tap to retry");
                if (retry != null) e.setOnClickListener(v -> { try { retry.run(); } catch (Throwable t) { AppLog.w("shelf retry", t); } });
                e.setTag(PH);   // stays out of the way if cards arrive late
                e.setPadding(0, kit.dp(4), kit.dp(16), kit.dp(8));
                row.addView(e);
            }
        }, CAROUSEL_WAIT_MS);
    }

    static boolean carouselEmpty(int childCount) { return childCount == 0; }

    TextView emptyLine(String s) {
        TextView t = kit.text(s, Ui.TEXT_SMALL, MainActivity.SUB, false);
        t.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(2));
        return t;
    }

    // ---------- overlays ----------
    /** v17.0: full-screen overlays (EQ) open and close with the shared transition. */
    static void openOverlay(View f) { Motion.enter(f, true, 1f, false); }
    static boolean closeOverlay(final View f) {
        if (!Motion.shown(f)) return false;
        Motion.exit(f, true, 1f, false, () -> f.setVisibility(View.GONE));
        return true;
    }

    View buildOverlay(String title, View body) {
        LinearLayout f = new LinearLayout(ma);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setBackgroundColor(MainActivity.BG);
        f.setClickable(true);
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14));
        ImageView back = kit.icon(R.drawable.ic_back, 40, MainActivity.TXT);
        back.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        back.setBackground(kit.round(MainActivity.CARD, Ui.circle(40)));
        back.setOnClickListener(v -> closeOverlay(f));
        top.addView(back);
        TextView tt = kit.text(title, Ui.TEXT_DISPLAY, MainActivity.TXT, true);
        tt.setPadding(kit.dp(14), 0, 0, 0);
        top.addView(tt);
        f.addView(top);
        if (body.getParent() != null) ((ViewGroup) body.getParent()).removeView(body);
        body.setVisibility(View.VISIBLE);
        f.addView(body, kit.lp(MainActivity.MP, 0, 1));
        return f;
    }
}
