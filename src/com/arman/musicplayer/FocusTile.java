package com.arman.musicplayer;

import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: start or stop Focus sounds with your last settings. */
public class FocusTile extends TileService {
    @Override public void onStartListening() { refresh(); }

    void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Generator.running;
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setIcon(Icon.createWithResource(this, R.drawable.ic_timer));
        t.setLabel("Focus sounds");
        if (android.os.Build.VERSION.SDK_INT >= 29) t.setSubtitle(on ? "On" : "Off");
        t.updateTile();
    }

    @Override public void onClick() {
        GenService.app = getApplicationContext();
        if (Generator.running) { Pomodoro.stop(); Generator.stop(); }
        else { Generator.loadPrefs(this); Generator.stopAt = 0; Generator.start(); }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::refresh, 400);
    }
}
