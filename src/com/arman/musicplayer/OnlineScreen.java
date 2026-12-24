package com.arman.musicplayer;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Online tab shell: music/radio/podcast/focus segments, radio pane and station loading.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class OnlineScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    OnlineScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    View buildOnline() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);

        LinearLayout segWrap = new LinearLayout(ma);
        segWrap.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        LinearLayout seg = new LinearLayout(ma);
        seg.setBackground(kit.round(MainActivity.CARD, Ui.PILL));
        seg.setPadding(kit.dp(4), kit.dp(4), kit.dp(4), kit.dp(4));
        ma.segMusic = kit.pill("Music", true);
        ma.segRadio = kit.pill("Radio", false);
        ma.segRadio.setBackground(null); ma.segRadio.setTextColor(MainActivity.SUB);
        ma.segPods = kit.pill("Podcasts", false);
        ma.segPods.setBackground(null); ma.segPods.setTextColor(MainActivity.SUB);
        ma.segFocus = kit.pill("Focus", false);
        ma.segFocus.setBackground(null); ma.segFocus.setTextColor(MainActivity.SUB);
        for (TextView q : new TextView[]{ma.segMusic, ma.segRadio, ma.segPods, ma.segFocus}) { q.setTextSize(Ui.TEXT_SMALL); q.setPadding(kit.dp(4), kit.dp(8), kit.dp(4), kit.dp(8)); q.setSingleLine(true); }
        seg.addView(ma.segMusic, kit.lp(0, MainActivity.WC, 1));
        seg.addView(ma.segRadio, kit.lp(0, MainActivity.WC, 1));
        seg.addView(ma.segPods, kit.lp(0, MainActivity.WC, 1.25f));
        seg.addView(ma.segFocus, kit.lp(0, MainActivity.WC, 1));
        segWrap.addView(seg, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        v.addView(segWrap);

        OnlineSwipe f = new OnlineSwipe(ma);   // v25.0: swipe between segments
        f.listener = dx -> {
            int t = OnlineSwipe.target(visibleModes(), Math.max(0, lastMode), dx, Motion.rtl(f));
            if (t < 0) return false;
            setOnlineMode(t);
            return true;
        };
        v.addView(f, kit.lp(MainActivity.MP, 0, 1));
        ma.musicPane = buildMusicPane();
        ma.radioPane = buildRadioPane();
        ma.radioPane.setVisibility(View.GONE);
        f.addView(ma.musicPane);
        f.addView(ma.radioPane);
        ma.spokenView = ma.spokenScreen.buildSpoken();
        ma.spokenView.setVisibility(View.GONE);
        f.addView(ma.spokenView);
        ma.focusView = ma.focusScreen.buildFocus();
        ma.focusView.setVisibility(View.GONE);
        f.addView(ma.focusView);
        ma.segFocus.setOnClickListener(x -> setOnlineMode(3));
        ma.segMusic.setOnClickListener(x -> setOnlineMode(0));
        ma.segRadio.setOnClickListener(x -> setOnlineMode(1));
        ma.segPods.setOnClickListener(x -> setOnlineMode(2));
        return v;
    }

    void setOnlineMode(boolean radio) { setOnlineMode(radio ? 1 : 0); }

    private int lastMode = -1;

    void setOnlineMode(int m) {
        ma.onlineMode = m;
        TextView[] segs = {ma.segMusic, ma.segRadio, ma.segPods, ma.segFocus};
        for (int k = 0; k < 4; k++) {
            segs[k].setBackground(k == m ? kit.gradient(Ui.PILL) : null);
            segs[k].setTextColor(k == m ? MainActivity.ON_ACC : MainActivity.SUB);
            if (k == m && lastMode >= 0 && lastMode != m) Depth.pop(segs[k]);   // v24.8
        }
        View[] panes = {ma.musicPane, ma.radioPane, ma.spokenView, ma.focusView};
        for (int k = 0; k < 4; k++) panes[k].setVisibility(k == m ? View.VISIBLE : View.GONE);
        if (lastMode >= 0 && lastMode != m) Depth.cubeIn(panes[m], m > lastMode, Motion.rtl(panes[m]));   // v24.8: cube turn
        lastMode = m;
        ma.spokenScreen.useStack(m);
        if (m == 3 && ma.focusPages.size() == 1) ma.focusScreen.fillFocusHub();
        kit.ui.removeCallbacks(ma.focusHubTick);
        if (m == 3) kit.ui.postDelayed(ma.focusHubTick, 5000);
        onlineEnsureLoaded();
    }

    /** v16.7: visible online segments, in mode order (music, radio, podcasts, focus). */
    boolean[] visibleModes() {
        boolean[] v = new boolean[Sections.ONLINE_MODES.length];
        for (int i = 0; i < v.length; i++) v[i] = Sections.on(ma, Sections.ONLINE_MODES[i]);
        return v;
    }

    /** v16.7: before the Online tab opens, make sure a visible segment is selected. */
    void pickVisibleMode() {
        int m = Sections.onlineMode(visibleModes(), ma.onlineMode);
        if (m >= 0 && m != ma.onlineMode) setOnlineMode(m);
    }

    /** v16.7: Show / hide sections -> segment chips and the Online tab itself. */
    void applySections() {
        if (ma.segMusic == null) return;
        boolean[] vis = visibleModes();
        TextView[] segs = {ma.segMusic, ma.segRadio, ma.segPods, ma.segFocus};
        boolean any = false;
        for (int k = 0; k < segs.length; k++) { segs[k].setVisibility(vis[k] ? View.VISIBLE : View.GONE); any |= vis[k]; }
        if (ma.navOnline != null) ma.navOnline.setVisibility(any ? View.VISIBLE : View.GONE);
        if (ma.currentTab == 1) {
            if (!any) ma.showTab(0);
            else pickVisibleMode();
        }
        if (ma.navOnline != null) ma.navOnline.post(() -> ma.placeNavPill(false));
    }

    void onlineEnsureLoaded() {
        if (ma.musicPane.getVisibility() == View.VISIBLE && !ma.browseLoaded) { ma.browseLoaded = true; ma.browseFeed.loadBrowse(); }
        if (ma.radioPane.getVisibility() == View.VISIBLE && !ma.radioLoaded) { ma.radioLoaded = true;
            boolean hasSaved = false; for (PlayerService.Track t : lib.favs) if (t.live) { hasSaved = true; break; }
            boolean hasRecent = ma.getSharedPreferences("radio", MainActivity.MODE_PRIVATE).getString("recent", "[]").length() > 4;
            loadRadio(hasSaved ? "@saved" : hasRecent ? "@recent" : "ambient", true); }
        if (ma.onlineMode == 2) { if (!ma.spokenLoaded) { ma.spokenLoaded = true; ma.spokenScreen.loadSpoken(); } else { ma.spokenScreen.renderContinue(); } }
    }

    boolean onlineBack() {
        if (ma.onlineMode != 1 && ma.pages.size() > 1) { ma.pageKit.popPage(); return true; }
        return false;
    }

    // ===== Radio =====
    LinearLayout buildRadioPane() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ma.radioInput = kit.input("Search stations, cities or genres");
        ma.radioInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        row.addView(ma.radioInput, kit.lp(0, MainActivity.WC, 1));
        ImageView go = kit.icon(R.drawable.ic_search, 46, MainActivity.ON_ACC);
        go.setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(12));
        go.setBackground(kit.gradient(23));
        LinearLayout.LayoutParams gl = kit.lp(kit.dp(46), kit.dp(46), 0); gl.setMarginStart(kit.dp(8));
        row.addView(go, gl);
        v.addView(row);

        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(ma);
        chips.setPadding(0, kit.dp(10), 0, kit.dp(4));
        for (String[] g : MainActivity.GENRES) {
            TextView c = kit.pill(g[0], false);
            c.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams cl = kit.lp(MainActivity.WC, MainActivity.WC, 0); cl.setMarginEnd(kit.dp(8));
            chips.addView(c, cl);
            c.setOnClickListener(x -> loadRadio(g[1], true));
        }
        hs.addView(chips);
        v.addView(hs);

        ma.onlineStatus = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
        ma.onlineStatus.setPadding(kit.dp(4), kit.dp(8), kit.dp(4), kit.dp(6));
        v.addView(ma.onlineStatus);
        ma.stationsList = ma.libraryScreen.list();
        ma.stationsAdapter = new TrackAdapter(ma, ma.stations, true);
        ma.stationsList.setAdapter(ma.stationsAdapter);
        ma.stationsList.setOnItemClickListener((p, view, pos, id) -> PlayerService.playQueue(ma, ma.stations, pos));
        v.addView(ma.stationsList, kit.lp(MainActivity.MP, 0, 1));
        Runnable search = () -> {
            String q = ma.radioInput.getText().toString().trim();
            if (q.isEmpty()) { ma.toast("Type something to search"); return; }
            ma.hideKeyboard(ma.radioInput);
            loadRadio(q, false);
        };
        go.setOnClickListener(x -> search.run());
        ma.radioInput.setOnEditorActionListener((tv, a, e) -> { search.run(); return true; });
        return v;
    }

    void loadRadio(String query, boolean chip) {
        ma.currentRadio = query;
        if (query.startsWith("@")) {
            List<PlayerService.Track> st = new ArrayList<>();
            if (query.equals("@saved")) { for (PlayerService.Track t : lib.favs) if (t.live) st.add(t); }
            else st.addAll(PlayerService.tracksFromJson(ma.getSharedPreferences("radio", MainActivity.MODE_PRIVATE).getString("recent", "[]")));
            ma.stations.clear(); ma.stations.addAll(st); ma.stationsAdapter.notifyDataSetChanged(); ma.stationsList.setSelection(0);
            ma.onlineStatus.setText(st.isEmpty() ? (query.equals("@saved") ? "No saved stations yet. Tap the heart on the player while a station plays." : "No stations played yet.")
                    : st.size() + (query.equals("@saved") ? " saved stations" : " recent stations"));
            return;
        }
        String label = query.equals("persian") ? "Iranian" : query;
        Tr.text(ma.onlineStatus, "Finding " + label + " stations…");
        ma.stations.clear(); ma.stationsAdapter.notifyDataSetChanged();
        ma.net.execute(() -> {
            List<PlayerService.Track> st = new ArrayList<>();
            String err = null;
            try {
                String rb = "https://de1.api.radio-browser.info/json/stations/";
                String tail = "limit=80&hidebroken=true&order=clickcount&reverse=true";
                List<String> urls = new ArrayList<>();
                if (query.equals("persian")) {
                    urls.add(rb + "bycountrycodeexact/IR?" + tail);
                    urls.add(rb + "search?language=persian&" + tail);
                } else if (chip) urls.add(rb + "search?tag=" + MainActivity.enc(query) + "&" + tail);
                else { urls.add(rb + "search?name=" + MainActivity.enc(query) + "&" + tail); urls.add(rb + "search?tag=" + MainActivity.enc(query) + "&" + tail); }
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (String url : urls) {
                    JSONArray arr = new JSONArray(MainActivity.get(url));
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        String u = o.optString("url_resolved", o.optString("url"));
                        if (TextUtils.isEmpty(u) || !seen.add(u)) continue;
                        String country = o.optString("country");
                        int br = o.optInt("bitrate");
                        String sub = "LIVE" + (country.isEmpty() ? "" : " • " + country) + (br > 0 ? " • " + br + " kbps" : "");
                        PlayerService.Track t = new PlayerService.Track(o.optString("name").trim(), sub, u, true);
                        String fav = o.optString("favicon");
                        t.art = fav.startsWith("http") ? fav : null;
                        t.artist = country; t.source = "Radio";
                        st.add(t);
                    }
                }
            } catch (Exception e) { err = "Couldn't reach the radio directory. Check your internet."; }
            final String fErr = err;
            kit.ui.post(() -> {
                if (!query.equals(ma.currentRadio)) return;
                ma.stations.clear(); ma.stations.addAll(st); ma.stationsAdapter.notifyDataSetChanged(); ma.stationsList.setSelection(0);
                if (fErr != null) ma.onlineStatus.setText(fErr);
                else if (st.isEmpty()) Tr.text(ma.onlineStatus, "No stations for “" + label + "”. Try another search.");
                else Tr.text(ma.onlineStatus, st.size() + " stations • " + label);
            });
        });
    }

    // ===== Music (Spotify-style) =====
    LinearLayout buildMusicPane() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);
        LinearLayout sr = new LinearLayout(ma);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        LinearLayout box = new LinearLayout(ma);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(kit.round(MainActivity.CARD, Ui.MEDIUM));
        box.setPadding(kit.dp(14), 0, kit.dp(4), 0);
        box.addView(kit.icon(R.drawable.ic_search, Ui.ICON_M, MainActivity.SUB));
        ma.musicInput = kit.input("Artists, songs or albums");
        ma.musicInput.setBackground(null);
        ma.musicInput.setPadding(kit.dp(10), kit.dp(12), kit.dp(10), kit.dp(12));
        ma.musicInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(ma.musicInput, kit.lp(0, MainActivity.WC, 1));
        ImageView clear = kit.icon(R.drawable.ic_close, 36, MainActivity.SUB);
        clear.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        clear.setOnClickListener(x -> { ma.musicInput.setText(""); ma.hideKeyboard(ma.musicInput); while (ma.pages.size() > 1) ma.pageKit.popPage(); });
        box.addView(clear);
        sr.addView(box, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        v.addView(sr);
        ma.pageHost = new FrameLayout(ma);
        v.addView(ma.pageHost, kit.lp(MainActivity.MP, 0, 1));
        ma.musicInput.setOnEditorActionListener((tv, a, e) -> {
            String q = ma.musicInput.getText().toString().trim();
            if (!q.isEmpty()) { ma.hideKeyboard(ma.musicInput); ma.searchScreen.openSearch(q); }
            return true;
        });
        LinearLayout browse = ma.pageKit.newPage();
        browse.setTag("browse");
        return v;
    }
}
