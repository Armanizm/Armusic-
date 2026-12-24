package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared helpers for the look-and-motion features: calm mode, feature switches, clamp. (Moved from V15 in v17.9, code unchanged.) */
final class LookPrefs {
    private LookPrefs() {}

    static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** Battery saver or the system "remove animations" switch: keep motion to a minimum. */
    static boolean calm(Context c) {
        if (SafeMode.powerSave(c)) return true;
        try {
            return android.provider.Settings.Global.getFloat(c.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Throwable t) { return false; }
    }

    static boolean pref(MainActivity a, String k, boolean def) {
        try { return a.prefs.getBoolean(k, def); } catch (Throwable t) { return def; }
    }

    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
}
