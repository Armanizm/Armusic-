package com.arman.musicplayer;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.text.TextUtils;
import android.widget.RemoteViews;

public class PlayerWidget extends AppWidgetProvider {

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        push(c, PlayerService.current(), false, null);
    }

    /**
     * v20.2 (review: old widgets): right after the app is updated, rewrite every widget's buttons. A widget placed
     * by a version before 19.0 keeps button intents without the control token until its first refresh, and before
     * this its first refresh only came when a song played. Same push as onUpdate; nothing else changes.
     */
    @Override public void onReceive(Context c, Intent i) {
        if (i != null && Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            try { push(c, PlayerService.current(), false, null); } catch (Throwable t) { AppLog.w("widget refresh", t); }
            return;
        }
        super.onReceive(c, i);
    }

    static PendingIntent svc(Context c, String action, int code) {
        Intent it = PlayerService.control(c, action);   // v19.0: with the token
        int f = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 26) return PendingIntent.getForegroundService(c, 100 + code, it, f);
        return PendingIntent.getService(c, 100 + code, it, f);
    }

    /** v25.7: a deep, readable shade of the cover's main colour; the usual dark card without a cover. */
    static int tint(Bitmap art) {
        if (art == null) return 0xFF19191E;
        try { return shade(ColorUtil.dominantColor(art)); } catch (Throwable t) { return 0xFF19191E; }
    }

    /** Mix [c] 60% toward near-black so white text stays readable. Pure. */
    static int shade(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r = r * 2 / 5 + 0x10 * 3 / 5; g = g * 2 / 5 + 0x10 * 3 / 5; b = b * 2 / 5 + 0x14 * 3 / 5;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static void push(Context c, PlayerService.Track t, boolean playing, Bitmap art) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, PlayerWidget.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_player);
            if (t != null) {
                v.setTextViewText(R.id.w_title, t.title);
                v.setTextViewText(R.id.w_sub, TextUtils.isEmpty(t.artist) ? t.subtitle : t.artist);
            } else {
                v.setTextViewText(R.id.w_title, c.getString(R.string.app_name));
                v.setTextViewText(R.id.w_sub, c.getString(R.string.w_resume));
            }
            v.setInt(R.id.w_bg, "setColorFilter", tint(art));   // v25.7 cover colour
            if (art != null) v.setImageViewBitmap(R.id.w_art, art);
            else v.setImageViewResource(R.id.w_art, R.drawable.art_placeholder);
            v.setImageViewResource(R.id.w_play, playing ? R.drawable.ic_pause : R.drawable.ic_play);
            v.setContentDescription(R.id.w_play, playing ? "Pause" : "Play");   // v11.0 accessibility
            v.setContentDescription(R.id.w_prev, "Previous");
            v.setContentDescription(R.id.w_next, "Next");
            v.setContentDescription(R.id.w_art, "Open Armusic");
            v.setOnClickPendingIntent(R.id.w_prev, svc(c, PlayerService.A_PREV, 1));
            v.setOnClickPendingIntent(R.id.w_play, svc(c, PlayerService.A_TOGGLE, 2));
            v.setOnClickPendingIntent(R.id.w_next, svc(c, PlayerService.A_NEXT, 3));
            Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent op = PendingIntent.getActivity(c, 110, open, PendingIntent.FLAG_IMMUTABLE);
            v.setOnClickPendingIntent(R.id.w_art, op);
            v.setOnClickPendingIntent(R.id.w_title, op);
            v.setOnClickPendingIntent(R.id.w_sub, op);
            m.updateAppWidget(ids, v);
        } catch (Throwable ignored) { AppLog.w("PlayerWidget/push", ignored); }
    }
}
