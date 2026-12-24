package com.arman.musicplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

/**
 * v10.1 floating Identify button: a mic bubble over any app (Instagram, YouTube, a game...).
 * Tap it to name the song that's playing around you; the answer pops up next to it and lands in Identify history.
 * Long-press to hide it.
 */
public class IdFloatService extends Service {
    static final String A_LISTEN = "com.arman.musicplayer.ID_LISTEN";
    static volatile boolean busy;

    WindowManager wm;
    FrameLayout root;
    View ring1, ring2;
    ImageView bubble;
    WindowManager.LayoutParams lp;
    LinearLayout card;
    WindowManager.LayoutParams clp;
    final Handler h = new Handler(Looper.getMainLooper());

    static boolean want(Context c) { return c.getSharedPreferences("ui", MODE_PRIVATE).getBoolean("floatIdentify", false); }

    static void sync(Context c) {
        Intent i = new Intent(c, IdFloatService.class);
        if (want(c) && Sections.on(c, Sections.IDENTIFY) && Settings.canDrawOverlays(c)) { try { c.startService(i); } catch (Exception ignored) { AppLog.w("IdFloatService/sync", ignored); } }
        else c.stopService(i);
    }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int a1 = MainActivity.ACCENT, a2 = MainActivity.ACCENT2;
        root = new FrameLayout(this);
        root.setClipChildren(false);
        int box = dp(84), core = dp(54);
        ring1 = ring(a1); ring2 = ring(a2);
        root.addView(ring1, new FrameLayout.LayoutParams(core, core, Gravity.CENTER));
        root.addView(ring2, new FrameLayout.LayoutParams(core, core, Gravity.CENTER));
        bubble = new ImageView(this);
        GradientDrawable bb = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{a1, a2});
        bb.setShape(GradientDrawable.OVAL);
        bb.setStroke(dp(2), 0x55FFFFFF);
        bubble.setBackground(bb);
        bubble.setElevation(dp(8));
        bubble.setImageResource(R.drawable.ic_mic);
        bubble.setContentDescription(Tr.t("Identify the song playing around you"));
        bubble.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        bubble.setPadding(dp(14), dp(14), dp(14), dp(14));
        root.addView(bubble, new FrameLayout.LayoutParams(core, core, Gravity.CENTER));

        lp = new WindowManager.LayoutParams(box, box, FloatService.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        android.content.SharedPreferences p = getSharedPreferences("ui", MODE_PRIVATE);
        int sw = getResources().getDisplayMetrics().widthPixels;
        lp.x = p.getInt("idFloatX", sw - box);
        lp.y = p.getInt("idFloatY", dp(320));

        bubble.setOnClickListener(v -> listen());   // v19.0: a tap is a real click (TalkBack can double-tap it)
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved, longDone;
            final Runnable longPress = () -> {
                longDone = true;
                getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("floatIdentify", false).apply();
                MainActivity.toastStatic(IdFloatService.this, "Floating Identify hidden. Turn it on again in Identify or Settings");
                stopSelf();
            };
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; moved = false; longDone = false;
                        bubble.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start();
                        h.postDelayed(longPress, 900);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) { moved = true; h.removeCallbacks(longPress); }
                        if (moved) { lp.x = ox + (int) dx; lp.y = oy + (int) dy; try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { AppLog.w("IdFloatService/onTouch", ignored); } placeCard(); }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(longPress);
                        bubble.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        if (longDone) return true;
                        if (!moved) { if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick(); } else snap();
                        return true;
                }
                return false;
            }
        });
        try { wm.addView(root, lp); } catch (Exception e) { stopSelf(); return; }
        root.setScaleX(0f); root.setScaleY(0f);
        root.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && A_LISTEN.equals(i.getAction())) h.postDelayed(this::listen, 300);
        return START_NOT_STICKY;
    }

    View ring(int color) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(dp(2), color);
        g.setColor((color & 0xFFFFFF) | 0x22000000);
        v.setBackground(g);
        v.setAlpha(0f);
        return v;
    }

    /** Rings ripple out from the mic and fade, inside the bubble's own box, so nothing gets cut off. */
    void pulse(boolean on) {
        for (int k = 0; k < 2; k++) {
            final View r = k == 0 ? ring1 : ring2;
            r.animate().cancel();
            if (!on) { r.setAlpha(0f); r.setScaleX(1f); r.setScaleY(1f); continue; }
            final long delay = k * 600L;
            final Runnable[] loop = new Runnable[1];
            loop[0] = () -> {
                if (!busy) return;
                r.setScaleX(1f); r.setScaleY(1f); r.setAlpha(0.9f);
                r.animate().scaleX(1.5f).scaleY(1.5f).alpha(0f).setDuration(1200).withEndAction(loop[0]).start();
            };
            h.postDelayed(loop[0], delay);
        }
        if (on) {
            bubble.animate().scaleX(1.06f).scaleY(1.06f).setDuration(600).withEndAction(new Runnable() {
                boolean up = false;
                @Override public void run() {
                    if (!busy) { bubble.animate().scaleX(1f).scaleY(1f).setDuration(150).start(); return; }
                    bubble.animate().scaleX(up ? 1.06f : 0.96f).scaleY(up ? 1.06f : 0.96f).setDuration(600).withEndAction(this).start();
                    up = !up;
                }
            }).start();
        }
    }

    void listen() {
        if (busy) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            MainActivity.toastStatic(this, "Microphone access is needed to identify songs");
            Intent o = new Intent(this, MainActivity.class).putExtra("shortcut", "identify").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(o); } catch (Exception ignored) { AppLog.w("IdFloatService/listen", ignored); }
            return;
        }
        busy = true;
        try {
            Notification n = notif("Listening for a song…");
            if (Build.VERSION.SDK_INT >= 30) startForeground(77, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);   // v17.5: type exists from API 30 (was 29)
            else startForeground(77, n);
        } catch (Exception e) {   // the system refused the mic in the background: do it in the app instead
            busy = false;
            Intent o = Internal.mark(this, new Intent(this, MainActivity.class)).putExtra("shortcut", "identify_now").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(o); } catch (Exception ignored) { AppLog.w("IdFloatService/listen#2", ignored); }
            return;
        }
        pulse(true);
        showCard(Tr.t("Listening…"), null, null);
        final Context app = getApplicationContext();
        AppExecutors.io().execute(() -> {
            JSONObject res = null; String err = null;
            try {
                res = Identify.listen(app, 10);
                if (res == null) err = "Couldn't recognise it. Move closer to the music and try again.";
            } catch (Exception e) { AppLog.w("identify float", e); err = Identify.errText(e); }
            final JSONObject fr = res; final String fe = err;
            h.post(() -> {
                busy = false;
                pulse(false);
                try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) { AppLog.w("IdFloatService/listen#3", ignored); }
                if (fe != null) { showCard(Tr.t(fe), null, null); h.postDelayed(this::hideCard, 5000); return; }
                Identify.remember(app, fr);
                showCard(fr.optString("title"), fr.optString("artist"), fr);
                h.postDelayed(this::hideCard, 12000);
                foundNotif(fr);
            });
        });
    }

    Notification notif(String text) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("identify") == null)
            nm.createNotificationChannel(new NotificationChannel("identify", "Identify a song", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "identify") : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_mic).setContentTitle("Armusic").setContentText(Tr.t(text)).setOngoing(true).build();
    }

    void foundNotif(JSONObject r) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            Intent o = new Intent(this, MainActivity.class).putExtra("shortcut", "identify").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, 78, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "identify") : new Notification.Builder(this);
            nm.notify(78, b.setSmallIcon(R.drawable.ic_mic).setContentTitle(r.optString("title")).setContentText(r.optString("artist"))
                    .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Exception ignored) { AppLog.w("IdFloatService/foundNotif", ignored); }
    }

    void showCard(String title, String sub, JSONObject r) {
        if (card == null) {
            card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xF016121F); bg.setCornerRadius(dp(Ui.LARGE));
            bg.setStroke(dp(1), (MainActivity.ACCENT & 0xFFFFFF) | 0x66000000);
            card.setBackground(bg);
            card.setElevation(dp(10));
            clp = new WindowManager.LayoutParams(dp(230), WindowManager.LayoutParams.WRAP_CONTENT, FloatService.overlayType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            clp.gravity = Gravity.TOP | Gravity.START;
            placeCard();
            try { wm.addView(card, clp); } catch (Exception e) { card = null; return; }
        }
        card.removeAllViews();
        TextView t = new TextView(this);
        t.setText(title); t.setTextColor(0xFFFFFFFF); t.setTextSize(Ui.TEXT_LEAD); Fonts.weight(t, Ui.W_BOLD);
        t.setMaxLines(2);
        card.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(sub); s.setTextColor(0xCCFFFFFF); s.setTextSize(Ui.TEXT_SMALL); s.setMaxLines(1);
            card.addView(s);
        }
        if (r != null) {
            TextView o = new TextView(this);
            Tr.text(o, Tr.t("Open in Armusic") + "  ›");
            o.setTextColor(MainActivity.ACCENT2); o.setTextSize(Ui.TEXT_SMALL); o.setPadding(0, dp(6), 0, 0);
            card.addView(o);
        }
        card.setOnClickListener(v -> {
            hideCard();
            if (r == null) return;
            Intent i = new Intent(this, MainActivity.class).putExtra("shortcut", "identify").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(i); } catch (Exception ignored) { AppLog.w("IdFloatService/showCard", ignored); }
        });
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(200).start();
    }

    void placeCard() {
        if (card == null || clp == null) return;
        int sw = getResources().getDisplayMetrics().widthPixels;
        boolean left = lp.x + dp(42) > sw / 2;
        clp.x = left ? Math.max(0, lp.x - dp(232)) : lp.x + dp(84);
        clp.y = lp.y + dp(12);
        try { wm.updateViewLayout(card, clp); } catch (Exception ignored) { AppLog.w("IdFloatService/placeCard", ignored); }
    }

    void hideCard() {
        if (card == null || busy) return;
        final View c = card; card = null;
        c.animate().alpha(0f).setDuration(180).withEndAction(() -> { try { wm.removeView(c); } catch (Exception ignored) { AppLog.w("IdFloatService/hideCard", ignored); } }).start();
    }

    void snap() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        int w = lp.width;
        final int from = lp.x, to = (lp.x + w / 2 < sw / 2) ? 0 : sw - w;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(260);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(an -> {
            lp.x = (int) (from + (to - from) * (float) an.getAnimatedValue());
            try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { AppLog.w("IdFloatService/snap", ignored); }
            placeCard();
        });
        va.start();
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("idFloatX", to).putInt("idFloatY", lp.y).apply();
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (wm != null) {
            if (card != null) try { wm.removeView(card); } catch (Exception ignored) { AppLog.w("IdFloatService/onDestroy", ignored); }
            if (root != null) try { wm.removeView(root); } catch (Exception ignored) { AppLog.w("IdFloatService/onDestroy#2", ignored); }
        }
        super.onDestroy();
    }
}
