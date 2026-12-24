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
/** Bottom-sheet menu styled like the rest of the app; same small API as PopupMenu. */
class SheetMenu {
    final MainActivity ma; final UiKit kit;

    class Item { final int id, order; final String title; Item(int i, int o, String t) { id = i; order = o; title = t; } int getItemId() { return id; } }
    final List<Item> items = new ArrayList<>();
    SheetClick listener;
    PlayerService.Track header;
    String title, headerArt;
    SheetMenu(MainActivity ma, View anchor) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }
    SheetMenu getMenu() { return this; }
    Item add(int group, int id, int order, CharSequence t) {
        Item it = new Item(id, order, String.valueOf(t));
        int i = 0;
        while (i < items.size() && items.get(i).order <= order) i++;
        items.add(i, it);
        return it;
    }
    void setOnMenuItemClickListener(SheetClick l) { listener = l; }

    int iconFor(String t) {
        String l = t.toLowerCase(java.util.Locale.ROOT);
        if (l.contains("delete") || l.startsWith("remove from this")) return R.drawable.ic_delete;
        if (l.contains("favorite")) return l.startsWith("remove") ? R.drawable.ic_heart : R.drawable.ic_heart_outline;
        if (l.contains("playlist")) return R.drawable.ic_playlist_add;
        if (l.contains("play next")) return R.drawable.ic_next;
        if (l.contains("queue")) return R.drawable.ic_queue;
        if (l.contains("full song") || l.contains("find on") || l.contains("youtube")) return R.drawable.ic_globe;
        if (l.contains("lyrics")) return R.drawable.ic_note;
        if (l.contains("go to album")) return R.drawable.ic_album;
        if (l.contains("artist")) return R.drawable.ic_person;
        if (l.contains("info") || l.contains("notes")) return R.drawable.ic_info;
        if (l.contains("note") || l.contains("tag") || l.contains("rename")) return R.drawable.ic_edit;
        if (l.contains("cover")) return R.drawable.ic_image;
        if (l.contains("download")) return R.drawable.ic_download;
        if (l.contains("share")) return R.drawable.ic_share;
        if (l.contains("ringtone")) return R.drawable.ic_bell;
        if (l.contains("unplayed")) return R.drawable.ic_close;
        if (l.contains("played")) return R.drawable.ic_check;
        if (l.contains("move up")) return R.drawable.ic_up;
        if (l.contains("move down")) return R.drawable.ic_dn;
        if (l.contains("export") || l.contains("save")) return R.drawable.ic_download;
        if (l.contains("sort") || l.contains("order")) return R.drawable.ic_sort;
        if (l.contains("shuffle")) return R.drawable.ic_shuffle;
        if (l.contains("play")) return R.drawable.ic_play;
        return R.drawable.ic_more;
    }

    void show() {
        final android.app.Dialog d = new android.app.Dialog(ma);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(ma);
        LinearLayout card = new LinearLayout(ma);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = GlassStyle.glassOn(ma) ? GlassStyle.glassTop(ma, CARD, Ui.LARGE) : new GradientDrawable();
        if (!(bg instanceof GlassStyle.Glass)) {
            bg.setColor(CARD);
            float r = kit.dp(Ui.LARGE);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        }
        card.setBackground(bg);
        card.setPadding(kit.dp(14), kit.dp(10), kit.dp(14), kit.dp(20));
        View handle = new View(ma);
        handle.setBackground(kit.round((SUB & 0x00FFFFFF) | 0x66000000, Ui.PILL));
        LinearLayout.LayoutParams hl = kit.lp(kit.dp(40), kit.dp(5), 0); hl.gravity = Gravity.CENTER_HORIZONTAL; hl.bottomMargin = kit.dp(12);
        card.addView(handle, hl);

        if (header != null || title != null) {
            LinearLayout hr = new LinearLayout(ma);
            hr.setGravity(Gravity.CENTER_VERTICAL);
            hr.setPadding(kit.dp(6), 0, kit.dp(6), kit.dp(12));
            String artUrl = header != null ? header.art : headerArt;
            if (header != null || headerArt != null) {
                ImageView a = kit.art(Ui.MEDIUM);
                ImageLoader.load(ma, artUrl, a, R.drawable.art_placeholder, 160);
                hr.addView(a, kit.lp(kit.dp(54), kit.dp(54), 0));
            }
            LinearLayout tx = new LinearLayout(ma);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(kit.dp(14), 0, 0, 0);
            TextView t1 = kit.text(header != null ? header.title : title, Ui.TEXT_SUBTITLE, TXT, true);
            t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1);
            if (header != null && !TextUtils.isEmpty(header.subtitle)) {
                TextView t2 = kit.text(header.subtitle, Ui.TEXT_SMALL, SUB, false);
                t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
                tx.addView(t2);
            }
            hr.addView(tx, kit.lp(0, WC, 1));
            card.addView(hr);
            View div = new View(ma);
            div.setBackgroundColor((SUB & 0x00FFFFFF) | 0x22000000);
            LinearLayout.LayoutParams dl = kit.lp(MP, Math.max(1, kit.dp(1) / 2), 0); dl.bottomMargin = kit.dp(6);
            card.addView(div, dl);
        }

        LinearLayout list = new LinearLayout(ma);
        list.setOrientation(LinearLayout.VERTICAL);
        int idx = 0;
        for (Item it : items) {
            String label = it.title.trim();
            boolean checked = label.startsWith("✓");
            if (checked) label = label.substring(1).trim();
            boolean danger = label.toLowerCase(java.util.Locale.ROOT).startsWith("delete") || label.toLowerCase(java.util.Locale.ROOT).startsWith("remove from this");
            int tint = danger ? DANGER : ACCENT;
            LinearLayout row = new LinearLayout(ma);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            row.setForeground(Touch.bounded(Touch.colorFor(null), null, kit.dp(16)));   // v16.9: theme-coloured ripple
            row.setBackground(checked ? kit.round(CARD2, Ui.MEDIUM) : null);
            ImageView ic = kit.icon(iconFor(label), 38, tint);
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // v18.3: the row's text names it
            ic.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
            ic.setBackground(kit.round((tint & 0x00FFFFFF) | 0x26000000, 13));
            row.addView(ic);
            TextView tv = kit.text(label, Ui.TEXT_LEAD, danger ? DANGER : TXT, checked);
            tv.setPadding(kit.dp(14), 0, kit.dp(8), 0);
            row.addView(tv, kit.lp(0, WC, 1));
            if (checked) row.addView(kit.icon(R.drawable.ic_check, Ui.ICON_M, ACCENT));
            final Item fi = it;
            row.setOnClickListener(v -> {
                d.dismiss();
                if (listener != null) kit.ui.postDelayed(() -> listener.onMenuItemClick(fi), 120);
            });
            row.setAlpha(0f); row.setTranslationY(kit.dp(14));
            row.animate().alpha(1f).translationY(0).setStartDelay(60 + idx * 22L).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            list.addView(row);
            idx++;
        }
        ScrollView sv = new ScrollView(ma);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        card.addView(sv, kit.lp(MP, WC, 0));
        int sheetW = Rotation.sheetWidthPx(ma);   // v16.8: centred, at most ~560 dp, in landscape / on tablets
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(sheetW > 0 ? sheetW : MP, WC, Gravity.BOTTOM | (sheetW > 0 ? Gravity.CENTER_HORIZONTAL : 0));
        root.addView(card, cl);
        root.setOnClickListener(v -> d.dismiss());
        card.setClickable(true);
        d.setContentView(root);
        Edge.fitDialog(root);   // v17.6: Android 15+ keeps the sheet above the navigation bar
        if (d.getWindow() != null) Touch.watch(d.getWindow().getDecorView());
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setLayout(MP, MP);
            w.setDimAmount(0.55f);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.BOTTOM);
            GlassStyle.blurBehind(ma, w);
        }
        int maxH = (int) (ma.getResources().getDisplayMetrics().heightPixels * 0.62f);
        sv.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (sv.getHeight() > maxH) { ViewGroup.LayoutParams l = sv.getLayoutParams(); l.height = maxH; sv.setLayoutParams(l); }
        });
        card.setTranslationY(ma.getResources().getDisplayMetrics().heightPixels);
        d.setOnShowListener(x -> {
            card.animate().translationY(0).setDuration(300)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
            Depth.swingUp(card);   // v24.8
        });
        d.show();
    }
}
