package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

/** v26.3: the parts of app start that need no screen, moved out of MainActivity.onCreate in the same order. */
final class Boot {
    private Boot() {}

    static void appInit(Context app) {
        GenService.app = app;
        Net.init(app);
        AppExecutors.io().execute(() -> DeadStations.init(app));   // v23.3
        AppLog.init(app);
        ThreadGuard.guardBackgroundThreads(app);
    }

    /** v24.1: the Persian words are read off the main thread; v24.2: the radio alarm is kept set. */
    static void language(Context app, SharedPreferences ui) {
        Tr.on = "fa".equals(ui.getString("lang", "en"));
        if (Tr.on) AppExecutors.io().execute(Tr::ensure);
        AppExecutors.io().execute(() -> RadioAlarm.schedule(app));
    }

    /** Pure: the startup line for App health, phases in ms (v22.5). */
    static String startupLine(long t0, long core, long screens, long player, long now) {
        return "startup " + (now - t0) + " ms (setup " + (core - t0) + ", screens " + (screens - core)
                + ", player " + (player - screens) + ", first frame " + (now - player) + ")";
    }

    static void logStartup(Context c, long t0, long core, long screens, long player, long now) {
        try { AppLog.i(c, startupLine(t0, core, screens, player, now)); } catch (Throwable t) { L.d("Boot/logStartup", t); }
    }
}
