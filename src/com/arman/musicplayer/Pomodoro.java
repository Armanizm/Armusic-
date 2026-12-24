package com.arman.musicplayer;

import android.os.Handler;
import android.os.Looper;

/** Focus / break cycles. Lives outside any page so it keeps going when you leave the screen. */
public class Pomodoro {
    public static volatile boolean running = false, onBreak = false, withSounds = true, pauseMusic = false, withMix = false;
    public static Runnable startMix;    // plays the Focus mix from his library
    public static int workMin = 25, breakMin = 5, longMin = 15, rounds = 4, round = 1;
    public static long phaseEnd = 0;
    static boolean wasPlaying = false;
    public static Runnable onChange;      // UI refresh hook
    public static Runnable startSounds;   // set by the activity: loads saved Focus sounds settings and starts them
    static final Handler h = new Handler(Looper.getMainLooper());
    static final Runnable tick = new Runnable() {
        public void run() {
            if (!running) return;
            if (System.currentTimeMillis() >= phaseEnd) next();
            if (onChange != null) onChange.run();
            h.postDelayed(this, 1000);
        }
    };

    public static void start() {
        running = true; onBreak = false; round = 1;
        phaseEnd = System.currentTimeMillis() + workMin * 60000L;
        if (withSounds && startSounds != null) startSounds.run();
        if (withMix && startMix != null) startMix.run();
        Chime.play(1);
        h.removeCallbacks(tick); h.post(tick);
        GenService.refresh();
    }

    public static void stop() {
        running = false; h.removeCallbacks(tick);
        if (withSounds) Generator.stop();
        if (onChange != null) onChange.run();
        GenService.refresh();
    }

    public static void skip() { phaseEnd = 0; }

    static void next() {
        long now = System.currentTimeMillis();
        if (!onBreak) {
            if (phaseEnd > 0) FocusStats.addRound(workMin);
            onBreak = true;
            boolean lng = round >= rounds;
            phaseEnd = now + (lng ? longMin : breakMin) * 60000L;
            if (withSounds) Generator.stop();
            wasPlaying = false;
            if (pauseMusic && PlayerService.inst != null) try { wasPlaying = PlayerService.inst.isPlaying(); if (wasPlaying) PlayerService.inst.pause(); } catch (Exception ignored) { AppLog.w("Pomodoro/next", ignored); }
            Chime.play(2);
        } else {
            if (round >= rounds) { round = 1; } else round++;
            onBreak = false;
            phaseEnd = now + workMin * 60000L;
            if (withSounds && startSounds != null) startSounds.run();
            if (pauseMusic && wasPlaying && PlayerService.inst != null) try { if (!PlayerService.inst.isPlaying()) PlayerService.inst.toggle(); } catch (Exception ignored) { AppLog.w("Pomodoro/next#2", ignored); }
            Chime.play(1);
        }
        h.postDelayed(GenService::refresh, 300);
    }
}
