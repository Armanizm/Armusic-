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
// ---------- adapters ----------
class TrackAdapter extends BaseAdapter {
    final MainActivity ma; final UiKit kit;

    final List<PlayerService.Track> data;
    final boolean radio;
    TrackAdapter(MainActivity ma, List<PlayerService.Track> d, boolean radio) { this.ma = ma; this.kit = ma == null ? null : ma.kit; data = d; this.radio = radio; }
    public int getCount() { return data.size(); }
    public Object getItem(int i) { return data.get(i); }
    public long getItemId(int i) { return i; }
    public View getView(int i, View cv, ViewGroup parent) {
        LinearLayout row;
        if (cv == null) {
            row = new LinearLayout(ma);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(kit.dp(8), kit.dp(Ui.ROW_PAD_V), kit.dp(8), kit.dp(Ui.ROW_PAD_V));
            row.setLayoutParams(new AbsListView.LayoutParams(MP, WC));
            ImageView a = kit.art(Ui.MEDIUM);
            row.addView(a, kit.lp(kit.dp(Ui.ROW_ART), kit.dp(Ui.ROW_ART), 0));
            LinearLayout tx = new LinearLayout(ma);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(kit.dp(14), 0, kit.dp(6), 0);
            TextView t1 = kit.text("", Ui.TEXT_LEAD, TXT, true); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            TextView t2 = kit.text("", Ui.TEXT_SMALL, SUB, false); t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            // v20.7: a Persian title among English ones lines up with them (it used to jump to the far side)
            t1.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); t2.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            tx.addView(t1); tx.addView(t2);
            row.addView(tx, kit.lp(0, WC, 1));
            EqBars eq = new EqBars(ma);
            row.addView(eq, kit.lp(kit.dp(22), kit.dp(20), 0));
            ImageView dl = kit.icon(R.drawable.ic_download, 40, SUB);
            dl.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            dl.setFocusable(false);
            row.addView(dl);
            ImageView more = kit.icon(R.drawable.ic_more, 40, SUB);
            more.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            row.addView(more);
            row.setTag(new Object[]{a, t1, t2, eq, dl, more});
            Touch.press(row, 0.97f);
        } else row = (LinearLayout) cv;
        Object[] h = (Object[]) row.getTag();
        PlayerService.Track t = data.get(i);
        PlayerService.Track cur = PlayerService.current();
        boolean on = cur != null && cur.uri.equals(t.uri);
        ImageLoader.load(ma, t.art, (ImageView) h[0], new Depth.Monogram(ma, t.title), R.drawable.art_placeholder, 160);   // v24.5
        Tr.raw((TextView) h[1]).setText(t.title);
        ((TextView) h[1]).setTextColor(on ? ACCENT : TXT);
        Tr.raw((TextView) h[2]).setText(Bidi.iso(t.subtitle));   // v21.8
        ((View) h[3]).setVisibility(on ? View.VISIBLE : View.GONE);
        ((EqBars) h[3]).setPlaying(on && PlayerService.inst != null && PlayerService.inst.isPlaying());
        ImageView dl = (ImageView) h[4];
        boolean d = ma.trackMenu.canDownload(t);
        dl.setVisibility(d ? View.VISIBLE : View.GONE);
        dl.setOnClickListener(d ? x -> ma.trackMenu.download(t, true) : null);
        ((View) h[5]).setOnClickListener(x -> ma.trackMenu.showTrackMenu(x, t));
        row.setBackground(on ? ma.pageKit.nowRowBg() : null);
        if (ma.multiSelect.isSource(data)) {   // v20.1 select mode: ticked rows tinted, row buttons hidden
            boolean picked = ma.multiSelect.has(t);
            row.setBackground(picked ? kit.round((ACCENT & 0x00FFFFFF) | 0x33000000, Ui.MEDIUM) : null);
            dl.setVisibility(View.GONE);
            ((View) h[5]).setVisibility(View.INVISIBLE);
            row.setActivated(picked);
            row.setContentDescription(Tr.t(picked ? "Selected" : "Not selected") + ", " + t.title);
        } else { ((View) h[5]).setVisibility(View.VISIBLE); row.setActivated(false); row.setContentDescription(null); }
        return row;
    }
}
