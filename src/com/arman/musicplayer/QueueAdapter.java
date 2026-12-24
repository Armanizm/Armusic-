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
class QueueAdapter extends BaseAdapter {
    final MainActivity ma; final UiKit kit;

    QueueAdapter(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    public int getCount() { return PlaybackState.get().queue().size(); }
    public Object getItem(int i) { return PlaybackState.get().queue().get(i); }
    public long getItemId(int i) { return i; }
    public View getView(int i, View cv, ViewGroup parent) {
        LinearLayout row;
        if (cv == null) {
            row = new LinearLayout(ma);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(kit.dp(8), kit.dp(Ui.ROW_PAD_V), kit.dp(4), kit.dp(Ui.ROW_PAD_V));
            TextView num = kit.text("", Ui.TEXT_SMALL, SUB, true);
            num.setGravity(Gravity.CENTER);
            row.addView(num, kit.lp(kit.dp(28), WC, 0));
            ImageView a = kit.art(Ui.MEDIUM);
            row.addView(a, kit.lp(kit.dp(Ui.ROW_ART), kit.dp(Ui.ROW_ART), 0));
            LinearLayout tx = new LinearLayout(ma);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(kit.dp(12), 0, kit.dp(6), 0);
            TextView t1 = kit.text("", Ui.TEXT_LEAD, TXT, true); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            TextView t2 = kit.text("", Ui.TEXT_SMALL, SUB, false); t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1); tx.addView(t2);
            row.addView(tx, kit.lp(0, WC, 1));
            ImageView more = kit.icon(R.drawable.ic_more, 40, SUB);
            more.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            row.addView(more);
            row.setTag(new Object[]{num, a, t1, t2, more});
        } else row = (LinearLayout) cv;
        Object[] h = (Object[]) row.getTag();
        if (i >= PlaybackState.get().queue().size()) return row;
        PlayerService.Track t = PlaybackState.get().queue().get(i);
        boolean on = i == PlaybackState.get().index();
        ((TextView) h[0]).setText(on ? "▶" : String.valueOf(i + 1));
        ((TextView) h[0]).setTextColor(on ? ACCENT : SUB);
        ImageLoader.load(ma, t.art, (ImageView) h[1], new Depth.Monogram(ma, t.title), R.drawable.art_placeholder, 160);
        Tr.raw((TextView) h[2]).setText(t.title);
        ((TextView) h[2]).setTextColor(on ? ACCENT : TXT);
        Tr.raw((TextView) h[3]).setText(Bidi.iso(t.subtitle));   // v21.8
        row.setBackground(on ? kit.round(CARD, Ui.MEDIUM) : null);
        final int pos = i;
        ((View) h[4]).setOnClickListener(x -> ma.queueScreen.showQueueMenu(x, pos));
        return row;
    }
}
