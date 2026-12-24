package com.arman.musicplayer;

import static com.arman.musicplayer.MainActivity.CARD;
import static com.arman.musicplayer.MainActivity.MP;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * v27.8: the main layout, moved out of MainActivity.onCreate: the header (title and settings gear), the three tab
 * screens, and the mini player with the nav bar (floating island or classic). Same views, same order as before.
 */
final class MainLayout {
    private MainLayout() {}

    static void build(final MainActivity ma) {
        LinearLayout main = new LinearLayout(ma);
        main.setOrientation(LinearLayout.VERTICAL);
        ma.mainCol = main;

        LinearLayout header = new LinearLayout(ma);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(ma.dp(20), ma.dp(20), ma.dp(14), ma.dp(8));
        ma.headerTitle = ma.text("Library", 30, TXT, true);
        ma.artTint.shimmerTitle();
        header.addView(ma.headerTitle, ma.lp(0, WC, 1));
        ma.appHeader = header;
        ImageView gear = ma.icon(R.drawable.ic_settings, 44, TXT);
        ma.headerGear = gear;
        gear.setPadding(ma.dp(10), ma.dp(10), ma.dp(10), ma.dp(10));
        gear.setBackground(ma.round(CARD, Ui.circle(44)));
        gear.setOnClickListener(v -> ma.settingsScreen.openSettings());
        header.addView(gear);
        main.addView(header);

        ma.content = new FrameLayout(ma);
        main.addView(ma.content, ma.lp(MP, 0, 1));
        ma.libraryView = ma.libraryScreen.buildLibrary();
        ma.onlineView = ma.onlineScreen.buildOnline();
        ma.queueView = ma.queueScreen.buildQueue();
        ma.content.addView(ma.libraryView);
        ma.content.addView(ma.onlineView);
        ma.content.addView(ma.queueView);

        if (NavIsland.islandOn(ma)) {   // v15.0: mini player + floating nav island float over the bottom of the app
            View mv = ma.miniPlayer.buildMini(), nv = ma.buildNav();
            ma.rootFrame.addView(main);
            try { ma.dock = new NavIsland.Dock(ma, ma.rootFrame, main, mv, nv); }
            catch (Throwable t) { AppLog.w("dock", t); ma.dock = null; if (mv.getParent() == null) main.addView(mv);
                    if (nv.getParent() == null) main.addView(nv); }
        } else {
            main.addView(ma.miniPlayer.buildMini());
            main.addView(ma.buildNav());
            ma.rootFrame.addView(main);
        }
    }
}
