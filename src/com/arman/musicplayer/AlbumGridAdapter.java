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
class AlbumGridAdapter extends BaseAdapter {
    final MainActivity ma; final UiKit kit;

    final List<Album> data;
    AlbumGridAdapter(MainActivity ma, List<Album> d) { this.ma = ma; this.kit = ma == null ? null : ma.kit; data = d; }
    public int getCount() { return data.size(); }
    public Object getItem(int i) { return data.get(i); }
    public long getItemId(int i) { return i; }
    public View getView(int i, View cv, ViewGroup parent) {
        LinearLayout cell;
        if (cv == null) {
            cell = new LinearLayout(ma);
            cell.setOrientation(LinearLayout.VERTICAL);
            ImageView a = new ImageView(ma) {
                @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }
            };
            a.setScaleType(ImageView.ScaleType.CENTER_CROP);
            a.setBackground(kit.round(CARD2, Ui.GRID_ART));
            a.setClipToOutline(true);
            cell.addView(a, kit.lp(MP, WC, 0));
            TextView t1 = kit.text("", Ui.TEXT_BODY, TXT, true); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            t1.setPadding(kit.dp(4), kit.dp(8), kit.dp(4), 0);
            TextView t2 = kit.text("", Ui.TEXT_SMALL, SUB, false); t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            t2.setPadding(kit.dp(4), 0, kit.dp(4), 0);
            cell.addView(t1); cell.addView(t2);
            cell.setTag(new Object[]{a, t1, t2});
            Touch.press(cell, 0.94f);
        } else cell = (LinearLayout) cv;
        Object[] h = (Object[]) cell.getTag();
        Album a = data.get(i);
        ImageLoader.load(ma, a.art, (ImageView) h[0], new Depth.Monogram(ma, a.name), R.drawable.art_placeholder, 400);
        Tr.raw((TextView) h[1]).setText(a.name);
        String sub = a.artist == null ? "" : a.artist;
        if (!a.tracks.isEmpty()) sub += (sub.isEmpty() ? "" : " • ") + Tr.count(a.tracks.size(), "song", "songs");
        if (a.year > 0) sub += " • " + (Tr.on ? Tr.faDigits(String.valueOf(a.year)) : String.valueOf(a.year));   // v20.0
        ((TextView) h[2]).setText(sub);
        return cell;
    }
}
