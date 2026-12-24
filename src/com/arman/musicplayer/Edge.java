package com.arman.musicplayer;

import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.WeakHashMap;

/**
 * v15.6 edge to edge: the app draws behind a transparent status bar and navigation bar, so the aurora,
 * theme and cover colours fill the whole screen. Full-screen layers get the bar heights as extra padding,
 * so nothing that matters sits under the clock or the gesture bar.
 */
final class Edge {
    static int top, bottom, left, right;
    static final WeakHashMap<View, int[]> BASE = new WeakHashMap<>();

    static void window(Window w, boolean light) {
        if (w == null) return;
        try {
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            // v20.7: the window itself takes the theme colour. Theme.Material's window background is black, and wherever
            // a phone keeps the bars outside the app (Samsung 3-button navigation, a letterboxed or cutout-avoiding
            // window) a transparent bar showed that black strip instead of the app's colour.
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(MainActivity.BG));
            w.setStatusBarColor(Color.TRANSPARENT);
            // Android 7 can't draw dark navigation buttons, so a light theme keeps a faint scrim behind white ones
            w.setNavigationBarColor(light && Build.VERSION.SDK_INT < 26 ? 0x55000000 : Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 29) {
                w.setStatusBarContrastEnforced(false);
                w.setNavigationBarContrastEnforced(false);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams lp = w.getAttributes();
                // v20.7: ALWAYS on Android 11+, so a notch or punch hole never leaves a black band in any orientation
                lp.layoutInDisplayCutoutMode = cutoutMode();
                w.setAttributes(lp);
            }
            if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (light) {
                f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(f);
        } catch (Throwable t) {
            AppLog.w("edge window", t);
            try { w.setStatusBarColor(MainActivity.BG); w.setNavigationBarColor(MainActivity.BG); } catch (Throwable ignored) { L.d("Edge/window", ignored); }
        }
    }

    /** v20.7: the cutout mode the app window asks for (ALWAYS from Android 11, SHORT_EDGES on 9 and 10). */
    @android.annotation.SuppressLint("InlinedApi")   // v23.5: the constants are compile-time ints, only used on the API they belong to
    static int cutoutMode() {
        return Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }

    // ---------------------------------------------------------------- v17.0 Drive mode: all black, cutout included
    /** What {@link #black} changes on a window, so {@link #restore} can put it back exactly. */
    static final class Bars {
        int status, nav, ui, cutout = -1, bg; boolean saved, sc, nc;
    }

    /** Remembers the window's bar colours, bar appearance and cutout mode. */
    static Bars save(Window w) {
        Bars b = new Bars();
        if (w == null) return b;
        try {
            b.status = w.getStatusBarColor(); b.nav = w.getNavigationBarColor();
            b.ui = w.getDecorView().getSystemUiVisibility();
            if (Build.VERSION.SDK_INT >= 28) b.cutout = w.getAttributes().layoutInDisplayCutoutMode;
            if (Build.VERSION.SDK_INT >= 29) { b.sc = w.isStatusBarContrastEnforced(); b.nc = w.isNavigationBarContrastEnforced(); }
            b.saved = true;
        } catch (Throwable t) { AppLog.w("edge save", t); }
        return b;
    }

    @android.annotation.SuppressLint("WrongConstant")   // the value is the window's own earlier cutout mode
    static void restore(Window w, Bars b) {
        if (w == null || b == null || !b.saved) return;
        try {
            if (Build.VERSION.SDK_INT >= 28 && b.cutout >= 0) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode = b.cutout;
                w.setAttributes(lp);
            }
            w.setStatusBarColor(b.status); w.setNavigationBarColor(b.nav);
            if (Build.VERSION.SDK_INT >= 29) { w.setStatusBarContrastEnforced(b.sc); w.setNavigationBarContrastEnforced(b.nc); }
            w.getDecorView().setSystemUiVisibility(b.ui);
        } catch (Throwable t) { AppLog.w("edge restore", t); }
    }

    /** own = the Drive window itself; otherwise (the app window underneath) only bar colours and icon appearance change.
     *  The whole window black: content drawn into the cutout on every side, black bars, light (dark-theme) bar icons. */
    static void black(Window w, boolean own) {
        if (w == null) return;
        try {
            if (own) w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.BLACK);
            w.setNavigationBarColor(Color.BLACK);
            if (Build.VERSION.SDK_INT >= 29) { w.setStatusBarContrastEnforced(false); w.setNavigationBarContrastEnforced(false); }
            if (own && Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                        ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(lp);
            }
            View d = w.getDecorView();
            if (own) d.setBackgroundColor(Color.BLACK);
            int f = d.getSystemUiVisibility();
            f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            d.setSystemUiVisibility(f);
        } catch (Throwable t) { AppLog.w("edge black", t); }
    }

    /**
     * v17.6 Android 15+ (target 35): full-screen dialog windows are edge to edge too, so their content would slide under
     * the status / navigation bars. Pads {@code v} by exactly the bar area that overlaps it (0 where the window already
     * stops at the bars), on top of its own padding. Does nothing below Android 15, where nothing changed.
     */
    static void fitDialog(final View v) {
        if (v == null || Build.VERSION.SDK_INT < 35) return;
        try {
            final int[] base = {v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()};
            v.setOnApplyWindowInsetsListener((x, in) -> {
                try {
                    android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    x.setPadding(base[0] + s.left, base[1] + s.top, base[2] + s.right, base[3] + s.bottom);
                } catch (Throwable t) { AppLog.w("edge dialog insets", t); }
                return in;
            });
            v.requestApplyInsets();
        } catch (Throwable t) { AppLog.w("edge dialog", t); }
    }

    static void attach(final MainActivity a, final FrameLayout root) {
        try {
            BASE.clear();
            root.setOnApplyWindowInsetsListener((v, in) -> {
                try {
                    int t = in.getSystemWindowInsetTop(), b = in.getSystemWindowInsetBottom();
                    int l = in.getSystemWindowInsetLeft(), r = in.getSystemWindowInsetRight();
                    if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
                        android.view.DisplayCutout dc = in.getDisplayCutout();
                        t = Math.max(t, dc.getSafeInsetTop()); b = Math.max(b, dc.getSafeInsetBottom());
                        l = Math.max(l, dc.getSafeInsetLeft()); r = Math.max(r, dc.getSafeInsetRight());
                    }
                    if (Build.VERSION.SDK_INT >= 30) {   // keyboard: with the decor no longer fitting, lift content above it ourselves
                        try { b = Math.max(b, in.getInsets(WindowInsets.Type.ime()).bottom); } catch (Throwable ignored) { L.d("Edge/attach", ignored); }
                    }
                    // v16.0: always re-apply. The statics outlive the Activity, so after a return from the
                    // background (Activity recreated, same values) the old 'unchanged' check skipped the new views.
                    top = t; bottom = b; left = l; right = r;
                    for (int i = 0; i < root.getChildCount(); i++) apply(a, root.getChildAt(i));
                } catch (Throwable e) { AppLog.w("edge insets", e); }
                return in;
            });
            root.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override public void onChildViewAdded(View parent, View child) {
                    try { apply(a, child); } catch (Throwable e) { AppLog.w("edge add", e); }
                }
                @Override public void onChildViewRemoved(View parent, View child) { }
            });
            root.requestApplyInsets();
        } catch (Throwable t) { AppLog.w("edge attach", t); }
    }

    /** Re-applies padding to every layer, e.g. once the floating dock exists. */
    static void reapply(MainActivity a, FrameLayout root) {
        try { for (int i = 0; i < root.getChildCount(); i++) apply(a, root.getChildAt(i)); } catch (Throwable t) { AppLog.w("edge reapply", t); }
    }

    static void apply(MainActivity a, View child) {
        if (child == null) return;
        if (child instanceof AuroraView || child instanceof VisualizerView || child instanceof LaunchSplash.Splash) return;   // backgrounds go edge to edge
        ViewGroup.LayoutParams p = child.getLayoutParams();
        boolean dockCol = a.dock != null && child == a.dock.col;
        boolean full = p != null && p.width == ViewGroup.LayoutParams.MATCH_PARENT && p.height == ViewGroup.LayoutParams.MATCH_PARENT;
        if (!dockCol && !full) return;   // pills, toasts and other small floating bits keep their own margins
        View target = child;
        // v21.8: a full layer with its own aurora (Settings) keeps the aurora under the status bar too; only its
        // content is inset. Padding the whole layer left a dark strip of plain background behind the clock.
        if (child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 1 && ((ViewGroup) child).getChildAt(0) instanceof AuroraView) {
            ViewGroup g = (ViewGroup) child;
            for (int i = 1; i < g.getChildCount(); i++) pad(g.getChildAt(i), left, top, right, bottom);
            return;
        }
        if (child == a.nowPlaying && a.npScroll != null) {   // the cover backdrop fills the screen; only the scrolling column is inset
            target = a.npScroll;
            if (target instanceof ViewGroup) ((ViewGroup) target).setClipToPadding(false);
        }
        int[] base = BASE.get(target);
        if (base == null) {
            base = new int[]{target.getPaddingLeft(), target.getPaddingTop(), target.getPaddingRight(), target.getPaddingBottom()};
            BASE.put(target, base);
        }
        int t = top;   // v16.0: the dock column takes the status bar inset too
        // with the floating dock, its spacer inside the main column already makes room at the bottom
        int b = a.dock != null && child == a.mainCol ? 0 : bottom;
        int l = left;
        if (child == a.nowPlaying && a.nowPlayingUi != null && a.nowPlayingUi.twoPane && a.nowPlayingUi.artPane != null) {
            // v16.8 landscape Now Playing: the cover pane on the left takes the left inset (cutout / nav bar), the column the rest
            a.nowPlayingUi.artPane.setPadding(left + a.dp(24), top + a.dp(14), a.dp(4), bottom + a.dp(14));
            l = 0;
        }
        target.setPadding(base[0] + l, base[1] + t, base[2] + right, base[3] + b);
    }

    /** v21.8: a page added later into an aurora layer (a Settings sub-page) gets the bar insets itself. */
    static void padInLayer(ViewGroup layer, View v) {
        if (layer != null && layer.getChildCount() > 0 && layer.getChildAt(0) instanceof AuroraView && v != layer.getChildAt(0)) pad(v, left, top, right, bottom);
    }

    static void pad(View v, int l, int t, int r, int b) {
        if (v == null) return;
        int[] base = BASE.get(v);
        if (base == null) {
            base = new int[]{v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()};
            BASE.put(v, base);
        }
        v.setPadding(base[0] + l, base[1] + t, base[2] + r, base[3] + b);
    }
}
