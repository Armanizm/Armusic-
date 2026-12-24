package com.arman.musicplayer;

import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.LinearLayout;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * v16.8 landscape & large screens.
 *
 * The activity declares configChanges (orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden), so a
 * rotation never recreates it: playback, the current tab, list scroll positions, open pages and overlays (Now Playing,
 * lyrics, settings, EQ) simply stay. {@link MainActivity#onConfigurationChanged} calls {@link #relayout} to re-size
 * the few things whose size was fixed at build time. Everything here only changes sizes and placement.
 */
final class Rotation {
    private Rotation() { }

    /** Extra re-layout steps registered by pages built later (e.g. the Breathe circle). Weak: pages come and go. */
    static final WeakHashMap<View, Runnable> HOOKS = new WeakHashMap<>();

    static void onChange(View owner, Runnable r) {
        if (owner == null || r == null) return;
        HOOKS.put(owner, r);
        try { r.run(); } catch (Throwable t) { AppLog.w("rotation hook", t); }
    }

    static int pref(MainActivity a) {
        try { return a.prefs.getInt(LandLayout.PREF, LandLayout.AUTO); } catch (Throwable t) { return LandLayout.AUTO; }
    }

    /** Applies Settings › Screen rotation (Drive mode always follows the phone's auto-rotate). */
    static void applyOrientation(MainActivity a) {
        try {
            int want = LandLayout.orientationFor(pref(a), a.drive != null);
            if (a.getRequestedOrientation() != want) a.setRequestedOrientation(want);
        } catch (Throwable t) { AppLog.w("orientation", t); }
    }

    static Configuration cfg(MainActivity a) { return a.getResources().getConfiguration(); }

    static boolean landscape(Configuration c) { return c != null && c.orientation == Configuration.ORIENTATION_LANDSCAPE; }

    static boolean compact(MainActivity a) {
        Configuration c = cfg(a);
        return LandLayout.compactHeight(landscape(c), c.screenHeightDp);
    }

    /** Dialog / sheet width in px, or -1 to keep the old full-width behaviour. */
    static int sheetWidthPx(MainActivity a) {
        int d = LandLayout.sheetWidthDp(cfg(a).screenWidthDp);
        return d < 0 ? -1 : a.dp(d);
    }

    /** Re-lays out everything sized at build time. Safe to call any time after onCreate built the views. */
    static void relayout(MainActivity a) {
        Configuration c = cfg(a);
        boolean land = landscape(c);
        boolean compact = LandLayout.compactHeight(land, c.screenHeightDp);
        try { chrome(a, compact); } catch (Throwable t) { AppLog.w("rot chrome", t); }
        try { a.nowPlayingUi.applyPanes(LandLayout.npTwoPane(land, c.screenWidthDp, c.screenHeightDp)); } catch (Throwable t) { AppLog.w("rot np", t); }
        try { gridCols(a, a.albumsGrid); } catch (Throwable t) { AppLog.w("rot grid", t); }
        try { a.lyricsScreen.resizeLines(); } catch (Throwable t) { AppLog.w("rot lyrics", t); }
        try { a.driveMode.relayout(); } catch (Throwable t) { AppLog.w("rot drive", t); }
        for (Map.Entry<View, Runnable> e : new java.util.ArrayList<>(HOOKS.entrySet())) {
            try { if (e.getKey() != null && e.getValue() != null) e.getValue().run(); } catch (Throwable t) { AppLog.w("rot hook", t); }
        }
        try { if (a.rootFrame != null) { a.rootFrame.requestApplyInsets(); Edge.reapply(a, a.rootFrame); } } catch (Throwable t) { AppLog.w("rot insets", t); }
        try { if (a.dock != null) a.ui.post(a.dock::syncSpacer); } catch (Throwable t) { AppLog.w("rot dock", t); }
        try { a.ui.post(() -> a.placeNavPill(false)); } catch (Throwable t) { AppLog.w("rot pill", t); }
    }

    /** Header, mini player and navigation bar: compact on a short landscape screen, as before otherwise. */
    static void chrome(MainActivity a, boolean compact) {
        if (a.appHeader != null) {
            a.appHeader.setPadding(a.dp(20), a.dp(compact ? 6 : 18), a.dp(14), a.dp(compact ? 2 : 8));
            if (a.headerTitle != null) a.headerTitle.setTextSize(compact ? Ui.TEXT_TITLE : 30);
            if (a.headerGear != null) {
                ViewGroup.LayoutParams p = a.headerGear.getLayoutParams();
                int s = a.dp(compact ? 38 : 44);
                if (p != null && p.width != s) { p.width = s; p.height = s; a.headerGear.setLayoutParams(p); }
                int pad = a.dp(compact ? 8 : 10);
                a.headerGear.setPadding(pad, pad, pad, pad);
            }
        }
        if (a.miniArt != null) {
            ViewGroup.LayoutParams p = a.miniArt.getLayoutParams();
            int s = a.dp(compact ? 40 : 50);
            if (p != null && p.width != s) { p.width = s; p.height = s; a.miniArt.setLayoutParams(p); }
            if (a.miniArt.getParent() instanceof View) {
                int pad = a.dp(compact ? 6 : 10);
                ((View) a.miniArt.getParent()).setPadding(pad, pad, pad, pad);
            }
        }
        for (LinearLayout item : new LinearLayout[]{a.navLibrary, a.navOnline, a.navQueue}) {
            if (item == null || item.getChildCount() < 2) continue;
            item.getChildAt(1).setVisibility(compact ? View.GONE : View.VISIBLE);   // labels; icons stay
            item.setPadding(0, a.dp(compact ? 4 : 6), 0, a.dp(compact ? 2 : 4));
        }
        if (a.dock != null) a.dock.setSide(compact);   // floating island: mini player and island share one row
        if (a.navBar != null) {
            // the floating island keeps its own padding (NavIsland.Dock sets 6/6/6/4); the classic bar was 12/4/12/8
            if (a.dock == null) a.navBar.setPadding(a.dp(12), a.dp(compact ? 2 : 4), a.dp(12), a.dp(compact ? 4 : 8));
            else a.navBar.setPadding(a.dp(6), a.dp(compact ? 4 : 6), a.dp(6), a.dp(compact ? 2 : 4));
        }
    }

    /** Album grid: column count from its width (2 on phones in portrait, as before). */
    static void gridCols(MainActivity a, GridView g) {
        if (g == null) return;
        int w = g.getWidth() - g.getPaddingLeft() - g.getPaddingRight();
        float dens = a.getResources().getDisplayMetrics().density;
        int wdp;
        if (w > 0) wdp = (int) (w / dens);
        else wdp = Math.max(0, cfg(a).screenWidthDp - 32);   // not laid out yet: screen minus the library's side padding
        int n = LandLayout.albumColumns(wdp);
        if (g.getNumColumns() != n) g.setNumColumns(n);
    }

    /** Keeps the grid's columns in step with its width (rotation, split screen, foldables). */
    static void watchGrid(final MainActivity a, final GridView g) {
        if (g == null) return;
        gridCols(a, g);
        g.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) a.ui.post(() -> { try { gridCols(a, g); } catch (Throwable e) { AppLog.w("grid cols", e); } });
        });
    }

    /** Used by dialogs: true when the view tree already scrolls by itself. */
    static boolean scrollsItself(View v) {
        if (v instanceof android.widget.ScrollView || v instanceof android.widget.AbsListView) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (scrollsItself(g.getChildAt(i))) return true;
        }
        return false;
    }

    /** On a short landscape screen a dialog's custom view is wrapped in a ScrollView so nothing is cut off. */
    static View scrollable(MainActivity a, View v) {
        try {
            if (v == null || !compact(a) || scrollsItself(v) || v.getParent() != null) return v;
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.setVerticalScrollBarEnabled(false);
            sv.setFillViewport(true);
            sv.addView(v, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return sv;
        } catch (Throwable t) { AppLog.w("dialog scroll", t); return v; }
    }
}
