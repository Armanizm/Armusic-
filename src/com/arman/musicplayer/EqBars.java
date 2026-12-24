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

/** Moved out of MainActivity in v17.9 (was an inner class; code unchanged, outer fields now read through ma). */
/** Animated "now playing" bars: bounce while playing, settle low when paused. */
class EqBars extends View {
    final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    final android.graphics.RectF r = new android.graphics.RectF();
    final float[] h = {0.3f, 0.3f, 0.3f, 0.3f};
    final float[] target = {0.6f, 0.9f, 0.4f, 0.7f};
    final java.util.Random rnd = new java.util.Random();
    boolean playing;
    EqBars(Context c) { super(c); p.setColor(ACCENT); }
    private long paceAt;
    void setPlaying(boolean pl) { if (pl != playing) { playing = pl; postInvalidateOnAnimation(); } }
    @Override protected void onDraw(android.graphics.Canvas c) {
        int n = h.length;
        float w = getWidth(), H = getHeight();
        float gap = w * 0.08f, bw = (w - gap * (n - 1)) / n;
        boolean moving = false;
        for (int i = 0; i < n; i++) {
            float goal = playing ? target[i] : 0.22f;
            h[i] += (goal - h[i]) * (playing ? 0.22f : 0.15f);
            if (Math.abs(goal - h[i]) < 0.03f) { if (playing) target[i] = 0.2f + rnd.nextFloat() * 0.8f; }
            else moving = true;
            float bh = Math.max(bw, H * h[i]);
            float x = i * (bw + gap);
            r.set(x, H - bh, x + bw, H);
            c.drawRoundRect(r, bw / 2, bw / 2, p);
        }
        if ((playing || moving) && isShown()) paceAt = FramePace.next(this, paceAt);   // v26.0
    }
    @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) postInvalidateOnAnimation(); }
}
