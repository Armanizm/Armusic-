package com.arman.musicplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** Visualizer changes with each song. (Moved from V12 in v17.9, code unchanged.) */
final class VisCycle {
    private VisCycle() {}

    // ---------------- 16. visualizer changes with each song ----------------
    static final int[] CYCLE = {6, 9, 10, 12, 14, 15, 17, 18};   // Kaleidoscope, Plasma, Mandala, Bloom, Hyperspace, Vortex, Ribbons, Breathe
    static String cycledFor = null;
    static void maybeCycle(MainActivity a, PlayerService.Track t) {
        try {
            if (t == null || t.uri == null || t.uri.equals(cycledFor)) return;
            boolean first = cycledFor == null;
            cycledFor = t.uri;
            if (first || !a.prefs.getBoolean("visCycle", false) || a.visMode == 0) return;
            int cur = 0; for (int i = 0; i < CYCLE.length; i++) if (CYCLE[i] == a.visMode) cur = i;
            int nx = CYCLE[(cur + 1 + (int) (Math.random() * (CYCLE.length - 1))) % CYCLE.length];
            if (nx >= MainActivity.VIS.length) return;
            final View vv = a.npVis;
            if (vv != null && vv.getVisibility() == View.VISIBLE) {
                final int target = nx;
                vv.animate().alpha(0f).setDuration(400).withEndAction(() -> { a.setVis(target); vv.animate().alpha(1f).setDuration(600).start(); }).start();
            } else a.setVis(nx);
        } catch (Throwable e) { AppLog.w("maybeCycle", e); }
    }
}
