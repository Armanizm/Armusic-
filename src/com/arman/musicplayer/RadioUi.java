package com.arman.musicplayer;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Build;

/** v24.2: menu actions for recording a station and the wake-up alarm. */
final class RadioUi {
    final MainActivity ma; final UiKit kit;
    RadioUi(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    void record(PlayerService.Track t) {
        if (RadioRecorder.recording(t)) { RadioRecorder.stop(); return; }   // the thread reports where it saved
        if (RadioRecorder.recording()) RadioRecorder.stop();
        if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            ma.toast("Allow storage, then try again");
            ma.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 9);
            return;
        }
        ma.toast("Recording… open the menu again to stop");
        RadioRecorder.start(ma, t, msg -> kit.ui.post(() -> ma.toast(msg)));
    }

    void alarm(final PlayerService.Track t) {
        if (RadioAlarm.isSet(ma)) {
            ma.new SBuilder(ma).setTitle(Tr.t("Alarm") + " " + RadioAlarm.clock(RadioAlarm.hour(ma), RadioAlarm.minute(ma)))
                    .setMessage(RadioAlarm.title(ma))
                    .setPositiveButton(Tr.t("Turn off"), (d, w) -> { RadioAlarm.off(ma); ma.toast("Alarm off"); })
                    .setNeutralButton(Tr.t("Change"), (d, w) -> pickTime(t))
                    .setNegativeButton(Tr.t("Close"), null).show();
            return;
        }
        pickTime(t);
    }

    void pickTime(final PlayerService.Track t) {
        new TimePickerDialog(ma, (v, h, m) -> pickDays(t, h, m), RadioAlarm.hour(ma), RadioAlarm.minute(ma), true).show();
    }

    void pickDays(final PlayerService.Track t, final int h, final int m) {
        // Calendar order Sun..Sat, shown starting Saturday (Persian week) or Monday
        final int[] order = Tr.on ? new int[]{6, 0, 1, 2, 3, 4, 5} : new int[]{1, 2, 3, 4, 5, 6, 0};
        final String[] en = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
        final String[] fa = {"یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه"};
        final String[] labels = new String[7];
        final boolean[] on = new boolean[7];
        int prev = RadioAlarm.days(ma);
        for (int i = 0; i < 7; i++) { labels[i] = Tr.on ? fa[order[i]] : en[order[i]]; on[i] = (prev & (1 << order[i])) != 0; }
        ma.new SBuilder(ma).setTitle(Tr.t("Repeat on (none = once)"))
                .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                .setPositiveButton(Tr.t("Set alarm"), (d, w) -> {
                    int mask = 0;
                    for (int i = 0; i < 7; i++) if (on[i]) mask |= 1 << order[i];
                    RadioAlarm.set(ma, t, h, m, mask);
                    if (!RadioAlarm.canExact(ma)) askExact();
                    ma.toast((Tr.on ? "زنگ برای " : "Alarm set for ") + RadioAlarm.clock(h, m) + " (" + RadioAlarm.inText(RadioAlarm.nextAt(ma) - System.currentTimeMillis()) + ")");
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }

    /** Android 12 only: exact alarms need a switch in Settings, or the alarm may ring a few minutes late. */
    void askExact() {
        if (Build.VERSION.SDK_INT < 31) return;
        ma.toast("Allow alarms for Armusic so it rings on time");
        try { ma.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ma.getPackageName()))); }
        catch (Throwable e) { AppLog.w("alarm exact", e); }
    }
}
