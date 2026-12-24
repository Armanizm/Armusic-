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

/** Catches crashes on background threads so they are logged instead of killing the app. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class ThreadGuard {
    private ThreadGuard() {}

    static void guardBackgroundThreads(Context app) {
        if (guarded) return;
        guarded = true;
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            try {
                app.getSharedPreferences("crash", MODE_PRIVATE).edit()
                        .putString("last", System.currentTimeMillis() + " " + th.getName() + ": " + android.util.Log.getStackTraceString(ex).substring(0, Math.min(3000, android.util.Log.getStackTraceString(ex).length())))
                        .putInt("n", app.getSharedPreferences("crash", MODE_PRIVATE).getInt("n", 0) + 1).apply();
                AppLog.w(app, "crash in " + th.getName(), ex);
                // v18.8: the full trace (last 3 kept, app-private); a main-thread crash closes the app, so mark it for the next-launch prompt
                boolean main = th == android.os.Looper.getMainLooper().getThread();
                long now = System.currentTimeMillis();
                CrashStore.record(CrashStore.dir(app), now, th.getName(), android.util.Log.getStackTraceString(ex), main);
                // v19.0: a background-thread crash is now a crash entry too, so the next launch offers the report
                if (!main) CrashStore.markBackground(CrashStore.dir(app), now);
            } catch (Throwable ignored) { AppLog.w("ThreadGuard/guardBackgroundThreads", ignored); }
            if (th == android.os.Looper.getMainLooper().getThread() && def != null) def.uncaughtException(th, ex);
        });
    }
}
