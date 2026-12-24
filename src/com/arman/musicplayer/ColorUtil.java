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

/** Colour blending and dominant colour of a cover. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class ColorUtil {
    private ColorUtil() {}

    static int blend(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int gg = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bb = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, gg, bb);
    }
    static int dominantColor(android.graphics.Bitmap src) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createScaledBitmap(src, 24, 24, true);
        float[] best = null; float bestScore = -1; long sr = 0, sg = 0, sb = 0; int n = 0;
        java.util.Map<Integer, float[]> buckets = new java.util.HashMap<>();
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
            int px = b.getPixel(x, y);
            sr += Color.red(px); sg += Color.green(px); sb += Color.blue(px); n++;
            float[] hsv = new float[3];
            Color.colorToHSV(px, hsv);
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue;
            int key = (int) (hsv[0] / 20);
            float[] acc = buckets.get(key);
            if (acc == null) { acc = new float[4]; buckets.put(key, acc); }
            acc[0] += Color.red(px); acc[1] += Color.green(px); acc[2] += Color.blue(px); acc[3] += 1 + hsv[1];
        }
        for (float[] acc : buckets.values()) if (acc[3] > bestScore) { bestScore = acc[3]; best = acc; }
        if (best != null && bestScore > 20) {
            float cnt = 0;
            // acc[3] is weighted; recompute plain average from rgb sums using weight-free count approximation
            float w = bestScore;
            int r = 0, g = 0, bl = 0;
            r = (int) Math.min(255, best[0] / Math.max(1, w / 1.5f));
            g = (int) Math.min(255, best[1] / Math.max(1, w / 1.5f));
            bl = (int) Math.min(255, best[2] / Math.max(1, w / 1.5f));
            float[] hsv = new float[3];
            Color.colorToHSV(Color.rgb(r, g, bl), hsv);
            hsv[1] = Math.max(hsv[1], 0.45f); hsv[2] = Math.max(0.55f, Math.min(hsv[2], 0.85f));
            return Color.HSVToColor(hsv);
        }
        return Color.rgb((int) (sr / n), (int) (sg / n), (int) (sb / n));
    }
}
