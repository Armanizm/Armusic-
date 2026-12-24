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

/** Opens what a launch intent, shortcut, tile or widget asked for. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class IntentRouter {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    IntentRouter(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void handleIntent(Intent i) {
        if (i == null) return;
        try {
            if (android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.equals(i.getAction())) {
                // v17.5: "play X on Armusic" from the voice assistant; same library search Android Auto already uses
                final String q = i.getStringExtra(android.app.SearchManager.QUERY);
                i.setAction(null);
                final android.content.Context app = ma.getApplicationContext();
                AppExecutors.io().execute(() -> {
                    AutoCatalog.Pick p = AutoCatalog.search(app, q);
                    if (p == null || p.list.isEmpty()) return;
                    kit.ui.post(() -> {
                        if (p.shuffle) PlaybackState.get().setShuffle(true);
                        PlayerService.playQueue(app, p.list, p.index);
                    });
                });
                return;
            }
            if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
                Uri u = i.getData();
                String name = null;
                try (android.database.Cursor c = ma.getContentResolver().query(u,
                        new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst()) name = c.getString(0);
                } catch (Exception ignored) { AppLog.w("IntentRouter/handleIntent", ignored); }
                if (name == null) name = u.getLastPathSegment();
                if (name == null) name = "Audio file";
                int dot = name.lastIndexOf('.');
                if (dot > 0) name = name.substring(0, dot);
                PlayerService.Track t = new PlayerService.Track(name, "Opened file", u.toString(), false);
                t.source = "File";
                PlayerService.playQueue(ma, java.util.Collections.singletonList(t), 0);
                i.setData(null);
                return;
            }
            String sc = i.getStringExtra("shortcut");
            if (sc == null) return;
            final boolean ours = Internal.isOurs(ma, i);   // v26.2
            i.removeExtra("shortcut"); i.removeExtra(Internal.EXTRA);
            if (!Sections.on(ma, Sections.forShortcut(sc))) {   // v16.7: the section is hidden -> open Library instead
                ma.showTab(0);
                ma.toast("This section is hidden. Turn it on in Settings › Interface › Show / hide sections");
                return;
            }
            if ("favorites".equals(sc)) { ma.showTab(0); ma.libraryScreen.setLibTab(1); }
            else if ("online".equals(sc)) {
                ma.showTab(1); ma.onlineScreen.setOnlineMode(false);
                kit.ui.postDelayed(() -> { if (ma.musicInput != null) { ma.musicInput.requestFocus(); ma.showKeyboard(ma.musicInput); } }, 300);
            } else if ("podcasts".equals(sc)) { ma.showTab(1); ma.onlineScreen.setOnlineMode(2); }
            else if ("focus".equals(sc)) { ma.showTab(1); ma.onlineScreen.setOnlineMode(3); }
            else if ("shuffle".equals(sc)) shuffleWhenReady(0);
            else if ("stats".equals(sc)) { ma.showTab(0); ma.libraryScreen.setLibTab(2); ma.statsScreen.showStats(); }
            else if ("identify".equals(sc) || "identify_now".equals(sc)) {   // v10.1: from the floating mic, the tile, or its notification
                final boolean now = "identify_now".equals(sc) && ours;   // v26.2: other apps can't start the mic
                ma.showTab(1);
                kit.ui.postDelayed(() -> {
                    ma.identifyScreen.openIdentify();
                    if (now) kit.ui.postDelayed(() -> {
                        if (ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) ma.identifyScreen.startListening();
                        else ma.askMic(7);
                    }, 350);
                }, 250);
            }
        } catch (Exception ignored) { AppLog.w("IntentRouter/handleIntent#2", ignored); }
    }
    void shuffleWhenReady(int tries) {
        if (!lib.allLocal.isEmpty()) {
            PlaybackState.get().setShuffle(true);
            PlayerService.playQueue(ma, lib.allLocal, ma.rnd.nextInt(lib.allLocal.size()));
            ma.toast("Shuffling all songs");
        } else if (tries < 10) kit.ui.postDelayed(() -> shuffleWhenReady(tries + 1), 500);
    }
}
