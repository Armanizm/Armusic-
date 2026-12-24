package com.arman.musicplayer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * v24.2: wake up to a radio station or a song. One alarm, at a time of day, once or on chosen weekdays.
 * It plays through the normal player, starting quiet and rising over a minute; if the station can't be
 * reached, a chime rings instead so the alarm never stays silent.
 */
final class RadioAlarm {
    private RadioAlarm() {}

    static SharedPreferences p(Context c) { return c.getSharedPreferences("alarm", Context.MODE_PRIVATE); }

    static boolean isSet(Context c) { return p(c).getBoolean("on", false); }
    static int hour(Context c) { return p(c).getInt("h", 7); }
    static int minute(Context c) { return p(c).getInt("m", 0); }
    /** Bit 0 = Sunday ... bit 6 = Saturday (Calendar.DAY_OF_WEEK - 1); 0 = once. */
    static int days(Context c) { return p(c).getInt("d", 0); }
    static String title(Context c) {
        List<PlayerService.Track> l = TrackJson.fromJson(p(c).getString("t", "[]"));
        return l.isEmpty() ? "" : l.get(0).title;
    }

    static void set(Context c, PlayerService.Track t, int h, int m, int days) {
        List<PlayerService.Track> l = new ArrayList<>(); l.add(t);
        p(c).edit().putBoolean("on", true).putInt("h", h).putInt("m", m).putInt("d", days)
                .putString("t", TrackJson.toJson(l).toString()).apply();
        schedule(c);
    }

    static void off(Context c) {
        p(c).edit().putBoolean("on", false).apply();
        try { am(c).cancel(fireIntent(c)); } catch (Throwable e) { AppLog.w("alarm off", e); }
    }

    static AlarmManager am(Context c) { return (AlarmManager) c.getSystemService(Context.ALARM_SERVICE); }

    static PendingIntent fireIntent(Context c) {
        Intent it = PlayerService.control(c, PlayerService.A_ALARM);
        int f = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        return Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(c, 77, it, f) : PendingIntent.getService(c, 77, it, f);
    }

    /** May this app set exact alarms (Android 12 needs a switch in Settings; 13+ grants it to alarm apps). */
    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        try { return am(c).canScheduleExactAlarms(); } catch (Throwable e) { return false; }
    }

    /** Pure: the next time (ms) at h:m on one of [days] (0 = any day, once), strictly after [now]. */
    static long next(long now, int h, int m, int days, java.util.TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
        if (days != 0) for (int i = 0; i < 8 && (days & (1 << (c.get(Calendar.DAY_OF_WEEK) - 1))) == 0; i++) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    static long nextAt(Context c) { return next(System.currentTimeMillis(), hour(c), minute(c), days(c), java.util.TimeZone.getDefault()); }

    static void schedule(Context c) {
        if (!isSet(c)) return;
        long at = nextAt(c);
        try {
            Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent show = PendingIntent.getActivity(c, 78, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            if (canExact(c)) am(c).setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), fireIntent(c));
            else am(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(c));
        } catch (Throwable e) { AppLog.w(c, "alarm schedule", e); }
    }

    /** "in 7 h 25 min" */
    static String inText(long ms) {
        long min = Math.max(1, (ms + 59999) / 60000), h = min / 60; min %= 60;
        String s = Tr.on ? (h > 0 ? h + " ساعت و " : "") + min + " دقیقه‌ی دیگر" : "in " + (h > 0 ? h + " h " : "") + min + " min";
        return Tr.on ? Tr.faDigits(s) : s;
    }

    static String clock(int h, int m) {
        String s = String.format(java.util.Locale.US, "%02d:%02d", h, m);
        return Tr.on ? Tr.faDigits(s) : s;
    }

    // ---------- ringing (inside PlayerService, main thread) ----------
    static int lastSet = -1;

    static void fire(PlayerService s) {
        List<PlayerService.Track> l = TrackJson.fromJson(p(s).getString("t", "[]"));
        if (days(s) == 0) p(s).edit().putBoolean("on", false).apply(); else schedule(s);   // the next one
        if (!l.isEmpty()) {
            PlayerService.PS.setQueue(new ArrayList<>(l));
            PlayerService.PS.setIndex(0);
            PlayerService.PS.setResumePos(0);
        } else if (PlayerService.current() == null) { PlayerService.PS.setQueue(new ArrayList<>()); PlayerService.restore(s); }
        s.showNotification(true);
        if (PlayerService.current() == null) { Chime.play(6); s.stopAll(); return; }
        ramp(s);
        s.playCurrent();
        final PlayerService.Track want = PlayerService.current();
        s.h.postDelayed(() -> {   // couldn't play (no internet, station down): ring a chime instead
            if (!s.isPlaying() && PlayerService.current() == want) Chime.play(6);
        }, 25000);
    }

    /** Media volume to at least 40%, rising from a third of it over about a minute; stops if he touches the volume. */
    static void ramp(PlayerService s) {
        try {
            final AudioManager a = (AudioManager) s.getSystemService(Context.AUDIO_SERVICE);
            int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            final int target = Math.max(a.getStreamVolume(AudioManager.STREAM_MUSIC), (int) Math.ceil(max * 0.4));
            final int start = Math.max(1, target / 3);
            a.setStreamVolume(AudioManager.STREAM_MUSIC, start, 0);
            lastSet = start;
            final int steps = Math.max(1, target - start);
            final long every = Math.max(1500, 60000 / steps);
            s.h.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        int now = a.getStreamVolume(AudioManager.STREAM_MUSIC);
                        if (now != lastSet || now >= target) return;   // he changed it, or done
                        lastSet = now + 1;
                        a.setStreamVolume(AudioManager.STREAM_MUSIC, lastSet, 0);
                        s.h.postDelayed(this, every);
                    } catch (Throwable e) { AppLog.w("alarm ramp", e); }
                }
            }, every);
        } catch (Throwable e) { AppLog.w("alarm volume", e); }
    }

    /** Alarms are forgotten when the phone restarts; set it again. */
    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String a = i == null ? null : i.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                    || "android.intent.action.TIME_SET".equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) schedule(c);
        }
    }
}
