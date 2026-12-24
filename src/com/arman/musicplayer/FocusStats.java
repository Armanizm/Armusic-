package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

/** Minutes of Focus sounds, focus rounds finished and the daily streak. */
public class FocusStats {
    static String day(long t) { return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(new java.util.Date(t)); }
    static SharedPreferences sp() { return GenService.app == null ? null : GenService.app.getSharedPreferences("focusstats", Context.MODE_PRIVATE); }

    public static void addSoundMs(long ms) {
        SharedPreferences s = sp(); if (s == null || ms < 30000 || Pomodoro.running) return;
        String k = "s" + day(System.currentTimeMillis());
        s.edit().putLong(k, s.getLong(k, 0) + ms).apply();
    }
    public static void addRound(int minutes) {
        SharedPreferences s = sp(); if (s == null) return;
        String d = day(System.currentTimeMillis());
        s.edit().putInt("r" + d, s.getInt("r" + d, 0) + 1).putInt("m" + d, s.getInt("m" + d, 0) + minutes).apply();
    }
    static boolean active(SharedPreferences s, String d) { return s.getLong("s" + d, 0) >= 60000 || s.getInt("r" + d, 0) > 0; }

    /** e.g. "Today 42 min • 2 rounds • 5-day streak • this week 3 h 10 min" */
    public static String summary() {
        SharedPreferences s = sp(); if (s == null) return "";
        long now = System.currentTimeMillis(), day = 86400000L;
        String d = day(now);
        long todayMin = s.getLong("s" + d, 0) / 60000 + s.getInt("m" + d, 0);
        int rounds = s.getInt("r" + d, 0);
        int streak = 0;
        for (int i = active(s, d) ? 0 : 1; i < 400; i++) { if (active(s, day(now - i * day))) streak++; else break; }
        long week = 0;
        for (int i = 0; i < 7; i++) { String q = day(now - i * day); week += s.getLong("s" + q, 0) / 60000 + s.getInt("m" + q, 0); }
        StringBuilder b = new StringBuilder("Today " + todayMin + " min");
        if (rounds > 0) b.append(" • ").append(rounds).append(rounds == 1 ? " round" : " rounds");
        if (streak > 1) b.append(" • ").append(streak).append("-day streak");
        b.append(" • this week ").append(week >= 60 ? (week / 60) + " h " + (week % 60) + " min" : week + " min");
        return b.toString();
    }
}
