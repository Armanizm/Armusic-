package com.arman.musicplayer;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Environment;
import android.widget.PopupMenu;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.arman.musicplayer.MainActivity.*;

import static com.arman.musicplayer.MainActivity.*;

/** Offline sync of saved online songs, single offline downloads, and Autoplay queue feeding. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class OfflineSync {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    OfflineSync(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void offlineSync() {
        try {
            if (!ma.prefs.getBoolean("offSync", false)) return;
            if (System.currentTimeMillis() - ma.prefs.getLong("offSyncAt", 0) < 20 * 3600 * 1000L) return;
            if (lib.allLocal.isEmpty()) return;
            ma.prefs.edit().putLong("offSyncAt", System.currentTimeMillis()).apply();
            final int limit = ma.prefs.getInt("offSyncN", 10);
            final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
            final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
            ma.net.execute(() -> {
                final List<PlayerService.Track> pick = new ArrayList<>();
                try {
                    Taste.Model m = Taste.build(ma, lib, fv);
                    JSONObject cache = Taste.cache(ma), skips = Stats.obj(ma, "skips");
                    List<String> tags = Taste.topTags(Taste.profile(cache, m, lib), 3);
                    java.util.Set<String> done = new java.util.HashSet<>(ma.prefs.getStringSet("offSyncDone", new java.util.HashSet<>()));
                    Map<String, PlayerService.Track> local = Taste.localIndex(lib);
                    for (String tg : tags) {
                        List<PlayerService.Track> f = ma.onlineSources.jamendoTracks("tags=" + enc(tg));
                        f.addAll(ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + enc(tg) + "&limit=25&app_name=Armusic"));
                        for (PlayerService.Track t : Taste.allowed(ma, f)) {
                            if (pick.size() >= limit) break;
                            if (!ma.trackMenu.canDownload(t) || t.duration < 90000 || Taste.junkTrack(t) || skips.optInt(t.uri) >= 2) continue;
                            String id = Taste.songId(t.artist, t.title);
                            if (local.containsKey(id) || done.contains(id)) continue;
                            done.add(id); pick.add(t);
                        }
                    }
                    if (done.size() > 800) done.clear();
                    ma.prefs.edit().putStringSet("offSyncDone", done).apply();
                } catch (Exception ignored) { AppLog.w("OfflineSync/offlineSync", ignored); }
                kit.ui.post(() -> { for (PlayerService.Track t : pick) offlineDownload(t); });
            });
        } catch (Exception ignored) { AppLog.w("OfflineSync/offlineSync#2", ignored); }
    }
    void offlineDownload(PlayerService.Track t) {
        try {
            if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) return;
            String ext = t.downloadUrl.toLowerCase(java.util.Locale.ROOT).contains(".ogg") ? ".ogg" : ".mp3";
            String name = safeName((TextUtils.isEmpty(t.artist) ? "" : t.artist + " - ") + t.title) + ext;
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(t.downloadUrl));
            r.setTitle(t.title);
            r.setDescription("Armusic offline mix");
            r.addRequestHeader("User-Agent", "Armusic/10.0 (Android)");
            r.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI);
            r.setAllowedOverMetered(false);
            r.setAllowedOverRoaming(false);
            r.setRequiresCharging(ma.prefs.getBoolean("offSyncCharge", true));
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "Armusic/Offline mix/" + name);
            r.allowScanningByMediaScanner();
            ((DownloadManager) ma.getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
        } catch (Exception ignored) { AppLog.w("OfflineSync/offlineDownload", ignored); }
    }
    /** v8.7 Autoplay: when a queue is about to run out, add songs from his library and online that fit what was just playing. */
    void autoFeed(List<PlayerService.Track> recent) {
        final List<PlayerService.Track> lib = ma.smartMixes.tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(this.lib.favs);
        ma.net.execute(() -> {
            List<PlayerService.Track> add = new ArrayList<>();
            try {
                Taste.Model m = Taste.build(ma, lib, fv);
                java.util.Set<String> inQ = new java.util.HashSet<>();
                for (PlayerService.Track t : PlaybackState.get().snapshot()) if (t.uri != null) { inQ.add(t.uri);
                        inQ.add(Taste.songId(t.artist, t.title)); }
                int onlineN = 0; PlayerService.Track seedLocal = null;
                for (PlayerService.Track t : recent) { if (Taste.isOnline(t)) onlineN++; else if (t.uri != null && !t.live) seedLocal = t; }
                boolean onlineMode = onlineN * 2 > recent.size();
                List<PlayerService.Track> local = new ArrayList<>();
                if (seedLocal != null) local.addAll(Taste.similar(ma, m, lib, seedLocal));
                local.addAll(Taste.mix(ma, m, lib, System.currentTimeMillis(), Stats.bucket(System.currentTimeMillis())));
                boolean sess = ma.prefs.getBoolean("sessionAuto", true);   // v10.0: follow the mood of this session
                if (sess) local = Learn.rankForSession(ma, Taste.allowed(ma, local), recent);
                List<PlayerService.Track> lk = new ArrayList<>();
                for (PlayerService.Track t : Taste.allowed(ma, local)) {
                    if (lk.size() >= (onlineMode ? 4 : 10)) break;
                    if (inQ.add(t.uri) && inQ.add(Taste.songId(t.artist, t.title))) lk.add(t);
                }
                // online: his sound for this time of day, full-length only
                JSONObject cache = Taste.cache(ma), skips = Stats.obj(ma, "skips");
                List<String> tags = sess ? Learn.sessionTags(ma, recent, 2) : new ArrayList<>();
                if (tags.isEmpty()) tags = Taste.topTags(Taste.hourProfile(ma, cache, lib, Stats.bucket(System.currentTimeMillis())), 2);
                if (tags.isEmpty()) tags = Taste.topTags(Taste.profile(cache, m, lib), 2);
                List<PlayerService.Track> on = new ArrayList<>();
                java.util.Random r = new java.util.Random();
                for (String tg : tags) {
                    List<PlayerService.Track> f = ma.onlineSources.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + enc(tg) + "&limit=25&app_name=Armusic");
                    f.addAll(ma.onlineSources.archiveTracks(tg, 2, 1, r));
                    java.util.Collections.shuffle(f, r);
                    for (PlayerService.Track t : f) {
                        if (on.size() >= (onlineMode ? 8 : 3)) break;
                        if (t.duration < 90000 || Taste.junkTrack(t) || skips.optInt(t.uri) >= 3) continue;
                        if (!inQ.add(t.uri) || !inQ.add(Taste.songId(t.artist, t.title))) continue;
                        t.desc = "Autoplay • " + tg;
                        on.add(t);
                    }
                }
                on = Taste.allowed(ma, on);
                int i = 0, j = 0;
                while (i < lk.size() || j < on.size()) {
                    if (onlineMode) { if (j < on.size()) add.add(on.get(j++)); if (j < on.size()) add.add(on.get(j++));
                            if (i < lk.size()) add.add(lk.get(i++)); }
                    else { if (i < lk.size()) add.add(lk.get(i++)); if (i < lk.size()) add.add(lk.get(i++));
                            if (i < lk.size()) add.add(lk.get(i++)); if (j < on.size()) add.add(on.get(j++)); }
                }
            } catch (Exception ignored) { AppLog.w("OfflineSync/autoFeed", ignored); }
            kit.ui.post(() -> {
                PlayerService.feeding = false;
                if (add.isEmpty()) return;
                List<PlayerService.Track> uniq = Taste.dedupe(add, null);
                add.clear(); add.addAll(uniq);
                PlaybackState.get().queue().addAll(add);
                ma.toast("Autoplay: " + add.size() + " more songs you'll like");
                ma.onPlayerChanged();
            });
        });
    }
}
