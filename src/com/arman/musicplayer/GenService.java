package com.arman.musicplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Keeps Focus sounds and the Focus timer alive in the background, with a Stop button in the notification. */
public class GenService extends Service {
    static final String CH = "focus2", STOP = "com.arman.musicplayer.FOCUS_STOP", SKIP = "com.arman.musicplayer.FOCUS_SKIP";
    static final int NID = 4207;
    @android.annotation.SuppressLint("StaticFieldLeak")   // v17.5: always the application context, never an Activity
    static Context app;
    static boolean on = false;
    android.media.session.MediaSession ms;

    void ensureSession(String title, String text) {
        try {
            if (ms == null) {
                ms = new android.media.session.MediaSession(this, "ArmusicFocus");
                ms.setCallback(new android.media.session.MediaSession.Callback() {
                    @Override public void onPause() { stopAll(); }
                    @Override public void onStop() { stopAll(); }
                    @Override public void onPlay() { if (!Generator.running && !Pomodoro.running) { Generator.start(); } }
                    // v17.5: this is the Focus-sounds session; it does not advertise ACTION_PLAY_FROM_SEARCH, so a search
                    // that still lands here is ignored. Music voice search is handled by SessionHolder / MainActivity.
                    @Override public void onPlayFromSearch(String query, android.os.Bundle extras) { }
                });
            }
            ms.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, text)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, "Armusic Focus")
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, -1).build());
            ms.setPlaybackState(new android.media.session.PlaybackState.Builder()
                    .setActions(android.media.session.PlaybackState.ACTION_PAUSE | android.media.session.PlaybackState.ACTION_STOP | android.media.session.PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(android.media.session.PlaybackState.STATE_PLAYING, android.media.session.PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
            ms.setActive(true);
        } catch (Exception ignored) { AppLog.w("GenService/ensureSession", ignored); }
    }

    void stopAll() {
        Pomodoro.stop(); Generator.stop();
        on = false;
        try { if (ms != null) { ms.setActive(false); ms.release(); ms = null; } } catch (Exception ignored) { AppLog.w("GenService/stopAll", ignored); }
        stopForeground(true); stopSelf();
    }

    /** Start, update or stop the notification to match what is running. */
    public static void refresh() {
        Context c = app;
        if (c == null) return;
        try { android.service.quicksettings.TileService.requestListeningState(c, new android.content.ComponentName(c, FocusTile.class)); } catch (Exception ignored) { AppLog.w("GenService/refresh", ignored); }
        try {
            if (Generator.running || Pomodoro.running) {
                Intent i = new Intent(c, GenService.class);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            } else if (on) c.stopService(new Intent(c, GenService.class));
        } catch (Exception ignored) { AppLog.w("GenService/refresh#2", ignored); }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && SKIP.equals(intent.getAction())) { Pomodoro.skip(); }
        else if (intent != null && STOP.equals(intent.getAction())) {
            stopAll();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "Focus sounds", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setShowBadge(false); ch.setSound(null, null); ch.enableVibration(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        Notification n = build();
        on = true;
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NID, n);
        if (!Generator.running && !Pomodoro.running) { on = false; stopForeground(true); stopSelf(); }
        return START_NOT_STICKY;
    }

    Notification build() {
        String[] nn = {"", "white noise", "pink noise", "brown noise", "rain", "ocean"};
        String title, text;
        if (Pomodoro.running) {
            title = Pomodoro.onBreak ? "Break" : "Focus";
            title += " • round " + Pomodoro.round + " of " + Pomodoro.rounds;
        } else title = "Focus sounds";
        StringBuilder sb = new StringBuilder();
        if (Generator.running) {
            if (Generator.toneVol > 0) sb.append(String.format(java.util.Locale.US, "%.0f Hz %s", Generator.beat, Generator.iso ? "pulses" : "binaural"));
            if (Generator.noise > 0 && Generator.noiseVol > 0) { if (sb.length() > 0) sb.append(" + "); sb.append(nn[Generator.noise]); }
        } else sb.append(Pomodoro.onBreak ? "Take a breath, stretch" : "Sounds off");
        text = sb.toString();
        ensureSession(title, text);
        Intent open = new Intent(this, MainActivity.class).putExtra("shortcut", "focus").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 71, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 72, new Intent(this, GenService.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_timer).setContentTitle(title).setContentText(text).setContentIntent(pi).setOngoing(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_close), "Stop", stop).build());
        if (Pomodoro.running) {
            PendingIntent skip = PendingIntent.getService(this, 73, new Intent(this, GenService.class).setAction(SKIP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_next), Pomodoro.onBreak ? "Skip break" : "Skip", skip).build());
        }
        if (Pomodoro.running && Pomodoro.phaseEnd > System.currentTimeMillis()) {
            b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(Pomodoro.phaseEnd).setShowWhen(true);
        }
        Notification.MediaStyle st = new Notification.MediaStyle().setShowActionsInCompactView(Pomodoro.running ? new int[]{0, 1} : new int[]{0});
        if (ms != null) st.setMediaSession(ms.getSessionToken());
        b.setStyle(st).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT);
        return b.build();
    }

    @Override public void onDestroy() { on = false; try { if (ms != null) { ms.setActive(false); ms.release(); ms = null; } } catch (Exception ignored) { AppLog.w("GenService/onDestroy", ignored); } super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
