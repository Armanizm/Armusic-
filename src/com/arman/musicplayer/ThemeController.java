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

/** Theme table, applying a theme's colours, and the wallpaper-theme check. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class ThemeController {
    final MainActivity ma; final UiKit kit;

    ThemeController(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // name, accent, accent2, bg, card, card2, text, sub, onAccent
    static final Object[][] THEMES = {
            {"Coral Night", 0xFFFF4F6D, 0xFFFFA24C, 0xFF0D0D10, 0xFF19191E, 0xFF24242B, 0xFFFFFFFF, 0xFF9A9AA8, 0xFFFFFFFF},
            {"Purple Haze", 0xFF7B2FF7, 0xFFF107A3, 0xFF0E0B14, 0xFF1A1524, 0xFF241D31, 0xFFFFFFFF, 0xFFA197B5, 0xFFFFFFFF},
            {"Ocean", 0xFF2F80ED, 0xFF56CCF2, 0xFF0B1018, 0xFF141C27, 0xFF1C2633, 0xFFFFFFFF, 0xFF8FA0B5, 0xFFFFFFFF},
            {"Emerald", 0xFF11998E, 0xFF38EF7D, 0xFF0A110E, 0xFF131D18, 0xFF1B2922, 0xFFFFFFFF, 0xFF8DA898, 0xFFFFFFFF},
            {"Sunset Gold", 0xFFF7971E, 0xFFFFD200, 0xFF110E09, 0xFF1E1912, 0xFF2A2318, 0xFFFFFFFF, 0xFFB0A48E, 0xFF1A1206},
            {"Cherry", 0xFFE52D27, 0xFFB31217, 0xFF100A0A, 0xFF1D1414, 0xFF2A1C1C, 0xFFFFFFFF, 0xFFB09494, 0xFFFFFFFF},
            {"AMOLED", 0xFFFFFFFF, 0xFFBDBDBD, 0xFF000000, 0xFF101010, 0xFF1C1C1C, 0xFFFFFFFF, 0xFF8A8A8A, 0xFF000000},
            // v17.4 contrast: accent FF4F6D -> D81E45 (4.6:1 on the page, white on it 5.0:1), accent2 FF7A59 -> D9502E, sub 6B6B78 -> 60606C (>= 4.5:1 on every surface)
            {"Light", 0xFFD81E45, 0xFFD9502E, 0xFFF4F4F7, 0xFFFFFFFF, 0xFFE9E9EF, 0xFF111114, 0xFF60606C, 0xFFFFFFFF},
            // v6.7: the workout app's «مرجانی شب» look: glass edges, coral → orange headings, rising embers
            {"Coral Ember", 0xFFFF4F6D, 0xFFFFA24C, 0xFF0D0D10, 0xFF19191E, 0xFF24242B, 0xFFFFFFFF, 0xFFB4B4C0, 0xFFFFFFFF},
            // v17.4: «رنگ والپیپر», Android 12+ only. These are placeholders (Coral Night); applyTheme reads the phone's palette.
            {MaterialYou.NAME, 0xFFFF4F6D, 0xFFFFA24C, 0xFF0D0D10, 0xFF19191E, 0xFF24242B, 0xFFFFFFFF, 0xFF9A9AA8, 0xFFFFFFFF},
    };
    /** v17.4: with a Context the Wallpaper theme reads the phone's palette; without one (or below Android 12) it falls back to the default. */
    static void applyTheme(int i, Context c) {
        if (i < 0 || i >= THEMES.length) i = 0;
        Object[] t = THEMES[i];
        wallpaperStamp = 0;
        if (i == WALLPAPER) {
            Object[] w = MaterialYou.read(c);
            if (w != null) { t = w; wallpaperStamp = MaterialYou.stamp(w); } else t = THEMES[0];
        }
        ACCENT = (int) t[1]; ACCENT2 = (int) t[2]; BG = (int) t[3]; CARD = (int) t[4]; CARD2 = (int) t[5];
        TXT = (int) t[6]; SUB = (int) t[7]; ON_ACC = (int) t[8];
        LIGHT = Palette.isLight(BG);   // v17.4: the Light theme, or the wallpaper theme in light mode
        DANGER = LIGHT ? 0xFFC62A30 : 0xFFFF5A5F;
        EMBER = "Coral Ember".equals(t[0]);
    }
    /** v17.4: the Wallpaper theme follows the phone: a new wallpaper palette or dark / light switch rebuilds the screen. */
    void wallpaperCheck() {
        try {
            if (ma.prefs == null || ma.prefs.getInt("theme", 0) != WALLPAPER || !MaterialYou.available() || ma.isFinishing()) return;
            Object[] w = MaterialYou.read(ma);
            if (w != null && MaterialYou.stamp(w) != wallpaperStamp) kit.ui.post(() -> { if (!ma.isFinishing()) ma.recreate(); });
        } catch (Throwable t) { AppLog.w("wallpaper check", t); }
    }
}
