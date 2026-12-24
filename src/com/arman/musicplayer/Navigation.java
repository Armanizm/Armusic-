package com.arman.musicplayer;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Environment;
import android.widget.PopupMenu;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.arman.musicplayer.MainActivity.*;

import static com.arman.musicplayer.MainActivity.*;

/** Bottom navigation, tabs and back handling (handleBack order unchanged). Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class Navigation {
    final MainActivity ma; final UiKit kit;

    Navigation(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    /**
     * v17.6 predictive back (Android 13+, manifest enableOnBackInvokedCallback="true"): back goes through
     * {@link #backCb}; older Android still calls onBackPressed. Both run the same chain in the same order:
     * overlays / sheets / pages close first, and only when nothing is open the system default runs.
     * @return true when something was closed.
     */
    boolean handleBack() {
        if (ma.firstRun.back()) return true;   // v20.0 setup guide is on top of everything
        if (ma.multiSelect.active()) { ma.multiSelect.clear(); return true; }   // v20.1 leave select mode first
        if (MoreUi.back(ma)) return true;
        if (ma.lyricsScreen.closeLyrics()) return true;            // v17.0: closing layers count as closed, so back never fires twice
        if (PageKit.closeOverlay(ma.eqOverlay)) return true;
        if (Eq10Screen.close(ma)) return true;   // v18.6
        if (ma.settingsView != null && Motion.shown(ma.settingsView)) {
            if (ma.setUi != null && ma.setUi.back()) return true;   // v15.1: a category page goes back to the list first
            ma.settingsScreen.closeSettings(); return true;
        }
        if (ma.nowPlaying.getVisibility() == View.VISIBLE) { ma.nowPlayingUi.closeNowPlaying(); return true; }
        if (ma.currentTab == 1 && ma.onlineScreen.onlineBack()) return true;
        if (ma.currentTab == 0 && Motion.shown(ma.detailBox)) { ma.libraryLoader.closeDetail(); return true; }
        if (ma.currentTab != 0) { showTab(0); return true; }
        return false;
    }
    void registerBack() {
        if (Build.VERSION.SDK_INT < 33 || ma.backCb != null) return;
        try {
            android.window.OnBackInvokedCallback cb = () -> { if (!handleBack()) ma.defaultBack(); };
            ma.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            ma.backCb = cb;
        } catch (Throwable t) { AppLog.w("back cb", t); }
    }
    // ---------- bottom nav ----------
    View buildNav() {
        LinearLayout nav = new LinearLayout(ma);
        nav.setPadding(kit.dp(12), kit.dp(4), kit.dp(12), kit.dp(8));
        ma.navLibrary = navItem(R.drawable.ic_library, "Library");
        ma.navOnline = navItem(R.drawable.ic_globe, "Online");
        ma.navQueue = navItem(R.drawable.ic_queue, "Queue");
        nav.addView(ma.navLibrary, kit.lp(0, WC, 1));
        nav.addView(ma.navOnline, kit.lp(0, WC, 1));
        nav.addView(ma.navQueue, kit.lp(0, WC, 1));
        ma.navLibrary.setOnClickListener(v -> { Depth.hop(v); showTab(0); });
        ma.navOnline.setOnClickListener(v -> { Depth.hop(v); ma.onlineScreen.pickVisibleMode(); showTab(1); });   // v16.7: skip hidden segments
        ma.navQueue.setOnClickListener(v -> { Depth.hop(v); showTab(2); });
        FrameLayout nf = new FrameLayout(ma);
        ma.navPill = new View(ma);
        GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{(ACCENT & 0x00FFFFFF) | 0x40000000, (ACCENT2 & 0x00FFFFFF) | 0x40000000});
        pg.setCornerRadius(kit.dp(Ui.PILL));
        ma.navPill.setBackground(pg);
        ma.navPillBg = pg;
        nf.addView(ma.navPill, new FrameLayout.LayoutParams(kit.dp(60), kit.dp(32)));
        nf.addView(nav);
        ma.navBar = nav;
        nav.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeNavPill(false));
        return nf;
    }
    void placeNavPill(boolean animate) {
        if (ma.navBar == null || ma.navBar.getWidth() == 0) return;
        LinearLayout item = ma.currentTab == 0 ? ma.navLibrary : ma.currentTab == 1 ? ma.navOnline : ma.navQueue;
        View ic = item.getChildAt(0);
        float x = item.getLeft() + ic.getLeft() + ic.getWidth() / 2f - kit.dp(30);
        float y = item.getTop() + ic.getTop() + ic.getHeight() / 2f - kit.dp(16);
        if (animate) ma.navPill.animate().translationX(x).translationY(y).setDuration(380)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        else { ma.navPill.setTranslationX(x); ma.navPill.setTranslationY(y); }
        if (animate) {
            ma.navPill.setScaleX(0.6f);
            ma.navPill.animate().scaleX(1f);
            ic.setScaleX(0.7f); ic.setScaleY(0.7f);
            ic.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
        }
    }
    LinearLayout navItem(int res, String label) {
        LinearLayout l = new LinearLayout(ma);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, kit.dp(6), 0, kit.dp(4));
        ImageView ic = kit.icon(res, Ui.ICON_M, SUB);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // v18.3: the label below names it
        l.addView(ic);
        TextView t = kit.text(label, Ui.TEXT_CAPTION, SUB, false);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        return l;
    }
    void styleNav(LinearLayout l, boolean active) {
        ((ImageView) l.getChildAt(0)).setImageTintList(ColorStateList.valueOf(active ? ACCENT : SUB));
        ((TextView) l.getChildAt(1)).setTextColor(active ? TXT : SUB);
    }
    void showTab(int t) {
        boolean tabChanged = ma.currentTab != t;
        if (tabChanged) ma.navTok++;
        ma.currentTab = t;
        if (tabChanged) {
            View in = t == 0 ? ma.libraryView : t == 1 ? ma.onlineView : ma.queueView;
            in.setAlpha(0f); in.setTranslationY(kit.dp(14));
            in.animate().alpha(1f).translationY(0).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        ma.libraryView.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        ma.onlineView.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        ma.queueView.setVisibility(t == 2 ? View.VISIBLE : View.GONE);
        styleNav(ma.navLibrary, t == 0); styleNav(ma.navOnline, t == 1); styleNav(ma.navQueue, t == 2);
        placeNavPill(tabChanged);
        if (ma.dock != null && tabChanged) ma.dock.setHidden(false);
        String ht = t == 0 ? "Library" : t == 1 ? "Online" : "Up next";
        if (tabChanged) {
            ma.headerTitle.animate().cancel();
            final int hs = Feel.endSign(Motion.rtl(ma.headerTitle)) * kit.dp(16);   // v17.0: RTL-aware (Persian: the other way)
            ma.headerTitle.animate().alpha(0f).translationX(-hs).setDuration(110).withEndAction(() -> {
                ma.headerTitle.setText(ht);
                ma.headerTitle.setTranslationX(hs);
                ma.headerTitle.animate().alpha(1f).translationX(0).setDuration(220)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }).start();
        } else ma.headerTitle.setText(ht);
        ma.spokenScreen.useStack(t == 1 && ma.onlineMode == 2);
        if (t == 1) ma.onlineScreen.onlineEnsureLoaded();
        if (t == 2) ma.queueScreen.refreshQueue();
    }
}
