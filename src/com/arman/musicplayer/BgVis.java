package com.arman.musicplayer;

import android.Manifest;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

/**
 * v11.1: the visualizer as a soft, heavily blurred background behind the whole app (Library, Online, Queue...).
 * Fades in while a song plays, fades out on pause, and steps aside while Now Playing has its own visualizer.
 */
public class BgVis {
    static final float[] LEVELS = {0.28f, 0.45f, 0.65f};      // Soft, Medium, Strong
    static final String[] LEVEL_NAMES = {"Soft", "Medium", "Strong"};

    static boolean enabled(MainActivity a) { return a.prefs.getBoolean("bgVis", true); }

    static VisualizerView create(MainActivity a, FrameLayout root, int index) {
        VisualizerView v = new VisualizerView(a);
        v.background = true;   // v20.7: 30 fps, rests while a list scrolls
        VisualizerView.BACKGROUND.add(v);
        v.setColors(MainActivity.ACCENT, MainActivity.ACCENT2);
        v.setAlpha(0f);
        v.setVisibility(View.GONE);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        applyBlur(a, v);
        root.addView(v, index, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return v;
    }

    static void applyBlur(MainActivity a, View v) {
        if (Build.VERSION.SDK_INT >= 31) {
            float r = a.dp(a.prefs.getInt("bgVisBlur", 60));
            v.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.MIRROR));
        }
    }

    static int mode(MainActivity a) {
        int m = a.prefs.getInt("bgVisMode", -1);          // -1 = follow the Now Playing choice
        if (m >= 0) return m;
        return a.visMode > 0 ? a.visMode - 1 : 5;           // Artwork chosen -> Kaleidoscope
    }

    static float target(MainActivity a) {
        float t = LEVELS[Math.max(0, Math.min(2, a.prefs.getInt("bgVisLevel", 1)))];
        return Build.VERSION.SDK_INT >= 31 ? t : t * 0.6f;   // no real blur on old Android: keep it fainter
    }

    /** Called from the 250 ms ticker. */
    static void tick(MainActivity a, VisualizerView v, boolean resumed) {
        if (v == null) return;
        PlayerService s = PlayerService.inst;
        boolean playing = s != null && s.isPlaying();
        boolean npOpen = a.nowPlaying != null && a.nowPlaying.getVisibility() == View.VISIBLE;
        boolean want = resumed && enabled(a) && playing && !npOpen && !SafeMode.powerSave(a);
        v.playing = playing;
        if (want) {
            v.mode = mode(a);
            if (v.getVisibility() != View.VISIBLE) { v.setVisibility(View.VISIBLE); v.setAlpha(0f); }
            v.attach(PlayerService.sessionId, a.has(Manifest.permission.RECORD_AUDIO));
            float t = target(a);
            if (Math.abs(v.getAlpha() - t) > 0.01f && !Boolean.TRUE.equals(v.getTag()))
                { v.setTag(Boolean.TRUE); v.animate().alpha(t).setDuration(900).withEndAction(() -> v.setTag(null)).start(); }
        } else if (v.getVisibility() == View.VISIBLE && !Boolean.FALSE.equals(v.getTag())) {
            v.setTag(Boolean.FALSE);
            v.animate().alpha(0f).setDuration(npOpen ? 200 : 900).withEndAction(() -> {
                v.setTag(null);
                v.release();
                v.setVisibility(View.GONE);
            }).start();
            if (npOpen) v.release();   // Now Playing's own visualizer needs the audio session
        }
    }

    static void stop(VisualizerView v) {
        if (v == null) return;
        v.animate().cancel();
        v.setTag(null);
        v.release();
        v.setAlpha(0f);
        v.setVisibility(View.GONE);
    }
}
