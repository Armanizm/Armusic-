package com.arman.musicplayer;

import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

/**
 * v11.0 live wallpaper: the app's Kaleidoscope or Breathe visualizer on the home screen.
 * It reuses VisualizerView's drawing code. While Armusic plays it follows the energy the in-app visualizer
 * last measured (when that is fresh), otherwise a gentle synthetic pulse; when nothing plays it slows to a calm drift.
 * Mode: prefs ui/wpMode (0 Kaleidoscope, 1 Breathe). Colours follow the visualizer colour scheme (vizPal).
 */
public class ArmusicWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine() { return new Eng(); }

    class Eng extends Engine {
        final Handler h = new Handler(Looper.getMainLooper());
        VisualizerView v;
        boolean visible;
        int w, hgt;
        final Runnable frame = this::draw;

        @Override public void onCreate(SurfaceHolder s) {
            super.onCreate(s);
            v = new VisualizerView(ArmusicWallpaper.this);
            VisualizerView.palette = getSharedPreferences("ui", MODE_PRIVATE).getInt("vizPal", 0);
        }

        @Override public void onVisibilityChanged(boolean vis) {
            visible = vis;
            h.removeCallbacks(frame);
            if (vis) {
                VisualizerView.palette = getSharedPreferences("ui", MODE_PRIVATE).getInt("vizPal", 0);
                h.post(frame);
            }
        }

        @Override public void onSurfaceChanged(SurfaceHolder s, int f, int width, int height) {
            super.onSurfaceChanged(s, f, width, height);
            w = width; hgt = height;
            if (visible) { h.removeCallbacks(frame); h.post(frame); }
        }

        @Override public void onSurfaceDestroyed(SurfaceHolder s) { visible = false; h.removeCallbacks(frame); super.onSurfaceDestroyed(s); }
        @Override public void onDestroy() { h.removeCallbacks(frame); super.onDestroy(); }

        android.os.PowerManager pm;
        boolean saver() {
            try { if (pm == null) pm = (android.os.PowerManager) getSystemService(POWER_SERVICE); return pm != null && pm.isPowerSaveMode(); }
            catch (Throwable t) { return false; }
        }

        void draw() {
            if (!visible) return;
            SurfaceHolder sh = getSurfaceHolder();
            Canvas c = null;
            boolean playing = false;
            try {
                PlayerService ps = PlayerService.inst;
                playing = ps != null && ps.isPlaying();
                int mode = getSharedPreferences("ui", MODE_PRIVATE).getInt("wpMode", 0);
                v.mode = mode == 1 ? 17 : 5;
                v.playing = true;   // keep drifting even when paused, just slower
                boolean fresh = System.currentTimeMillis() - VisualizerView.liveAt < 2000;
                v.extEnergy = playing ? (fresh ? VisualizerView.liveEnergy : 0.35f) : 0.08f;
                c = sh.lockCanvas();
                if (c != null) {
                    c.drawColor(0xFF07060C);
                    v.renderTo(c, w > 0 ? w : c.getWidth(), hgt > 0 ? hgt : c.getHeight());
                }
            } catch (Throwable e) {
                AppLog.w(ArmusicWallpaper.this, "Wallpaper draw", e);
            } finally {
                if (c != null) try { sh.unlockCanvasAndPost(c); } catch (Throwable ignored) { AppLog.w("ArmusicWallpaper/draw", ignored); }
            }
            h.postDelayed(frame, frameDelay(playing, saver()));   // ~30 fps with music, ~15 fps idle; half that in Battery saver
        }
    }

    /** v23.8: time to the next wallpaper frame. */
    static long frameDelay(boolean playing, boolean saver) {
        long d = playing ? 33 : 66;
        return saver ? d * 2 : d;
    }
}
