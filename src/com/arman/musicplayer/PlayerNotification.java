package com.arman.musicplayer;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.text.TextUtils;

/** v24.2/24.3: the playback notification's look, moved out of PlayerService (unchanged). */
final class PlayerNotification {
    private PlayerNotification() {}

    static Notification build(PlayerService s, PlayerService.Track t, boolean playing) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(s, PlayerService.CH) : new Notification.Builder(s);
        Intent open = new Intent(s, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        android.graphics.drawable.Icon ip = android.graphics.drawable.Icon.createWithResource(s, R.drawable.ic_prev);
        android.graphics.drawable.Icon ipp = android.graphics.drawable.Icon.createWithResource(s, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        android.graphics.drawable.Icon in = android.graphics.drawable.Icon.createWithResource(s, R.drawable.ic_next);
        android.graphics.drawable.Icon ic = android.graphics.drawable.Icon.createWithResource(s, R.drawable.ic_close);
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(t != null ? t.title : "Armusic")
                .setContentText(s.status.isEmpty() ? (t != null ? (Icy.now(t) != null ? "♪ " + Icy.now(t) : TextUtils.isEmpty(t.artist) ? t.subtitle : t.artist) : "") : s.status)
                .setContentIntent(PendingIntent.getActivity(s, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .setDeleteIntent(s.pi(PlayerService.A_STOP, 5))
                .setOngoing(playing)
                .setShowWhen(false)
                .setColor(0xFFFF4F6D)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(ip, "Previous", s.pi(PlayerService.A_PREV, 1)).build())
                .addAction(new Notification.Action.Builder(ipp, playing ? "Pause" : "Play", s.pi(PlayerService.A_TOGGLE, 2)).build())
                .addAction(new Notification.Action.Builder(in, "Next", s.pi(PlayerService.A_NEXT, 3)).build())
                .addAction(new Notification.Action.Builder(ic, "Close", s.pi(PlayerService.A_STOP, 4)).build());
        if (s.artBmp != null && t != null && String.valueOf(t.art).equals(s.artFor)) b.setLargeIcon(s.artBmp);
        Notification.MediaStyle style = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
        if (s.session != null) style.setMediaSession(s.session);
        b.setStyle(style);
        Notification n = b.build();
        return n;
    }
}
