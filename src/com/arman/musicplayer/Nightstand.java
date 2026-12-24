package com.arman.musicplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** Nightstand: full-screen clock over a dim visualizer. (Moved from V12 in v17.9, code unchanged.) */
final class Nightstand {
    private Nightstand() {}

    // ---------------- 14. nightstand ----------------
    static void nightstand(final MainActivity a) {
        try {
            final FrameLayout root = (FrameLayout) a.rootFrame;
            final FrameLayout f = new FrameLayout(a);
            f.setBackgroundColor(0xFF000000);
            f.setClickable(true);
            final VisualizerView v = new VisualizerView(a);
            v.setColors(a.liveA, a.liveB);
            v.mode = MainActivity.VIS.length - 2;   // Breathe
            v.setAlpha(0.55f);
            f.addView(v, new FrameLayout.LayoutParams(MP, MP));
            final TextView clock = a.text("", 72, 0xCCFFFFFF, false);
            clock.setGravity(Gravity.CENTER);
            final TextView sub = a.text("", Ui.TEXT_BODY, 0x99FFFFFF, false);
            sub.setGravity(Gravity.CENTER);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setGravity(Gravity.CENTER);
            mid.addView(clock); mid.addView(sub);
            f.addView(mid, new FrameLayout.LayoutParams(MP, MP));
            TextView hint = a.text(Tr.t("Tap to close"), Ui.TEXT_SMALL, 0x66FFFFFF, false);
            FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            hl.bottomMargin = a.dp(32);
            f.addView(hint, hl);
            final WindowManager.LayoutParams wl = a.getWindow().getAttributes();
            final float oldB = wl.screenBrightness;
            wl.screenBrightness = 0.04f;
            a.getWindow().setAttributes(wl);
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            final Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                if (f.getParent() == null) return;
                String hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date());
                clock.setText(Tr.on ? Tr.faDigits(hm) : hm);   // v24.3 Persian digits
                PlayerService.Track t = PlayerService.current();
                PlayerService s = PlayerService.inst;
                v.playing = s != null && s.isPlaying();
                sub.setText(t == null ? "" : t.title + (t.artist == null || t.artist.isEmpty() ? "" : " — " + t.artist));
                a.ui.postDelayed(tick[0], 5000);
            };
            f.setOnClickListener(x -> {
                try {
                    v.release();
                    root.removeView(f);
                    wl.screenBrightness = oldB;
                    a.getWindow().setAttributes(wl);
                    a.applyKeepOn();
                } catch (Throwable t) { AppLog.w("nightstand close", t); }
            });
            root.addView(f, new FrameLayout.LayoutParams(MP, MP));
            tick[0].run();
        } catch (Throwable t) { AppLog.w("nightstand", t); }
    }
}
