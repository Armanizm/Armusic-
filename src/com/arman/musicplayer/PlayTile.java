package com.arman.musicplayer;

import android.content.Intent;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: play / pause Armusic from the notification shade. */
public class PlayTile extends TileService {
    @Override public void onStartListening() { refresh(); }

    void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean playing = PlayerService.inst != null && PlayerService.inst.isPlaying();
        PlayerService.Track cur = PlayerService.current();
        t.setState(playing ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setIcon(Icon.createWithResource(this, playing ? R.drawable.ic_pause : R.drawable.ic_play));
        t.setLabel(cur != null ? cur.title : "Armusic");
        if (android.os.Build.VERSION.SDK_INT >= 29) t.setSubtitle(playing ? "Playing" : "Paused");
        t.updateTile();
    }

    // v17.5: the deprecated Intent overload is only reached below API 34; 34+ uses the PendingIntent overload
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Override public void onClick() {
        try {
            if (PlayerService.current() == null && PlayerService.inst == null) throw new Exception("open");
            PlayerService.send(this, PlayerService.A_TOGGLE);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::refresh, 500);
        } catch (Exception e) {
            Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(android.app.PendingIntent.getActivity(this, 7, i, android.app.PendingIntent.FLAG_IMMUTABLE));
                } else startActivityAndCollapse(i);
            } catch (Exception ignored) { AppLog.w("PlayTile/onClick", ignored); }
        }
    }
}
