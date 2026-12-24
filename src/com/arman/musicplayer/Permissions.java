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

/** Runtime permission asks (mic, notifications) and their results. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class Permissions {
    final MainActivity ma;

    Permissions(MainActivity ma) { this.ma = ma; }

    /** Microphone for Identify: a one-line reason, then Android's own prompt. */
    void askMic(int code) {
        ma.toast("Identify listens through the microphone for a few seconds and sends the clip to a song-recognition service");
        ma.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, code);
    }
    void micDenied() {
        if (!ma.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
            ma.toast("Microphone access is off for Armusic. You can turn it on in Android Settings › Apps › Armusic › Permissions");
        else ma.toast("Microphone access is needed to identify songs");
    }
    /** Android 13+: ask for notifications once, the first time music starts while the app is on screen. */
    void maybeAskNotifications(boolean playing) {
        if (!playing || !ma.resumedNow || Build.VERSION.SDK_INT < 33) return;
        if (ma.libraryLoader.has(Manifest.permission.POST_NOTIFICATIONS) || ma.prefs.getBoolean("askedNotif", false)) return;
        ma.prefs.edit().putBoolean("askedNotif", true).apply();
        ma.toast("Armusic shows the player controls in a notification while music plays");
        ma.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
    }
    void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 2) { ma.nowPlayingUi.attachVisualizer(); return; }
        if (code == 8) { if (!ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) micDenied(); return; }
        if (code == 7) { if (ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) ma.identifyScreen.startListening(); else micDenied(); return; }
        if (code == 9) {   // v16.4: notifications, asked once when playback first starts; an interrupted request is retried later
            if (perms == null || perms.length == 0) ma.prefs.edit().putBoolean("askedNotif", false).apply();
            return;
        }
        if (code == 4 && ma.tagEditor.pendingDeletes != null) { if (ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) ma.tagEditor.requestDeleteMany(ma.tagEditor.pendingDeletes); else ma.tagEditor.pendingDeletes = null; return; }   // v20.1
        if (code == 4) { if (ma.pendingDelete != null && ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) ma.tagEditor.requestDelete(ma.pendingDelete); return; }
        if (code == 5) { if (ma.pendingEdit != null && ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) ma.tagEditor.performEdit(ma.pendingEdit, ma.pendingEditValues); return; }
        if (code == REQ_FIX_PERM) {   // v17.7: tag-fix review on Android 9 and below
            if (ma.pendingFix != null && ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) ma.tagEditor.performFix(ma.pendingFix, ma.pendingFixDone);
            else if (ma.pendingFix != null) ma.toast("Allow storage, then try again");
            ma.pendingFix = null; return;
        }
        if (code == 3) {
            if (ma.pendingDownload != null && ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) ma.trackMenu.download(ma.pendingDownload, true);
            ma.pendingDownload = null; return;
        }
        if (ma.libraryLoader.has(ma.libraryLoader.audioPerm())) ma.libraryLoader.loadLocal();
        else {
            ma.pageKit.fillEmpty(ma.libraryEmpty, R.drawable.ic_library, "Allow access to your audio files to see your music here",
                    "Allow access", () -> ma.libraryLoader.askPermissions());
            ma.libraryEmpty.setVisibility(View.VISIBLE);
        }
    }
}
