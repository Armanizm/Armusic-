package com.arman.musicplayer;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaLibraryService.MediaLibrarySession;
import androidx.media3.session.MediaSession;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.SettableFuture;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.List;

/**
 * One media session shared by the player, the notification, the lock screen, headsets and Android Auto.
 * v17.8: a Media3 {@link MediaSession} over {@link SessionPlayer} (was a platform android.media.session.MediaSession).
 * The notification (PlayerService) use its platform token; v18.5 Android Auto browses it directly (PlayerService is a MediaLibraryService), so they look
 * and work as before. The Focus-sounds session (GenService) is separate and unchanged.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)   // Media3 session + SimpleBasePlayer are marked unstable
public class SessionHolder {
    static MediaLibrarySession session;
    static SessionPlayer player;
    static final Handler main = new Handler(Looper.getMainLooper());

    /** Creates the session on first use. Call on the main thread (services' onCreate). */
    static synchronized MediaLibrarySession get(Context c) {
        if (session != null) return session;
        final Context app = c.getApplicationContext();
        try {
            player = new SessionPlayer(Looper.getMainLooper(), new ServiceTarget(app));
            Intent open = new Intent(app, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            AutoCatalog.artAuthority = ArtProvider.authority(app);
            // v18.5: a MediaLibrarySession (same single session; adds the Android Auto browse tree, was AutoService)
            session = new MediaLibrarySession.Builder(app, player, new Callback(app))
                    .setId("Armusic")
                    .setSessionActivity(PendingIntent.getActivity(app, 9, open, PendingIntent.FLAG_IMMUTABLE))
                    .build();
        } catch (Throwable e) {
            AppLog.w("SessionHolder", e);
            session = null; player = null;
        }
        return session;
    }

    /** Platform token for Notification.MediaStyle and MediaBrowserService, or null. */
    static android.media.session.MediaSession.Token token(Context c) {
        MediaSession s = get(c);
        try { return s == null ? null : s.getPlatformToken(); } catch (Throwable e) { AppLog.w("SessionHolder.token", e); return null; }
    }

    /** Session callback: v18.5 Android Auto browse tree (AutoCatalog, trusted callers only), browsed ids resolved
     *  to real URIs; v18.1 playback resumption from the saved queue. */
    static class Callback implements MediaLibrarySession.Callback {
        final Context app;
        Callback(Context app) { this.app = app; }

        boolean trusted(MediaSession.ControllerInfo ci) {
            try { return AutoCallers.trusted(app, ci.getPackageName(), ci.getUid()); } catch (Throwable e) { return false; }
        }

        /** Runs the catalogue work off the main thread (MediaStore query). */
        static <T> ListenableFuture<T> io(java.util.concurrent.Callable<T> work, T fallback) {
            SettableFuture<T> f = SettableFuture.create();
            try {
                AppExecutors.io().execute(() -> {
                    try { f.set(work.call()); } catch (Throwable e) { AppLog.w("SessionHolder/io", e); f.set(fallback); }
                });
            } catch (Throwable e) { f.set(fallback); }
            return f;
        }

        /** Lets the car read content:// artwork from ArtProvider (not exported). */
        void grantArt(MediaSession.ControllerInfo ci, List<MediaItem> items) {
            String pkg = ci.getPackageName();
            if (pkg == null || pkg.equals(app.getPackageName()) || AutoCatalog.artAuthority == null) return;
            for (MediaItem m : items) {
                android.net.Uri u = m.mediaMetadata.artworkUri;
                if (u == null || !AutoCatalog.artAuthority.equals(u.getAuthority())) continue;
                try { app.grantUriPermission(pkg, u, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (Throwable e) { AppLog.w("SessionHolder/grantArt", e); return; }
            }
        }

        @Override public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(MediaLibrarySession s,
                MediaSession.ControllerInfo ci, MediaLibraryService.LibraryParams params) {
            boolean ok = trusted(ci);
            if (!ok) android.util.Log.i("SessionHolder/root", "empty root for " + ci.getPackageName());
            return Futures.immediateFuture(LibraryResult.ofItem(
                    AutoCatalog.folder(ok ? AutoCatalog.ROOT : AutoCatalog.EMPTY_ROOT, "Armusic", null), params));
        }

        @Override public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(MediaLibrarySession s,
                MediaSession.ControllerInfo ci, String parentId, int page, int pageSize, MediaLibraryService.LibraryParams params) {
            LibraryResult<ImmutableList<MediaItem>> empty = LibraryResult.ofItemList(ImmutableList.of(), params);
            if (!trusted(ci) || AutoCatalog.EMPTY_ROOT.equals(parentId)) return Futures.immediateFuture(empty);
            return io(() -> {
                List<MediaItem> l = AutoCatalog.page(AutoCatalog.children(app, parentId), page, pageSize);
                grantArt(ci, l);
                return LibraryResult.ofItemList(ImmutableList.copyOf(l), params);
            }, empty);
        }

        @Override public ListenableFuture<LibraryResult<MediaItem>> onGetItem(MediaLibrarySession s,
                MediaSession.ControllerInfo ci, String mediaId) {
            LibraryResult<MediaItem> bad = LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE);
            if (!trusted(ci)) return Futures.immediateFuture(bad);
            return io(() -> {
                MediaItem m = AutoCatalog.item(AutoCatalog.source(app), mediaId);
                if (m == null) return bad;
                grantArt(ci, java.util.Collections.singletonList(m));
                return LibraryResult.ofItem(m, null);
            }, bad);
        }

        @Override public ListenableFuture<LibraryResult<Void>> onSearch(MediaLibrarySession s,
                MediaSession.ControllerInfo ci, String query, MediaLibraryService.LibraryParams params) {
            if (!trusted(ci)) return Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED));
            AppExecutors.io().execute(() -> {
                int n;
                try { n = AutoCatalog.searchItems(AutoCatalog.source(app), query).size(); } catch (Throwable e) { n = 0; }
                final int count = n;
                main.post(() -> { try { s.notifySearchResultChanged(ci, query, count, params); } catch (Throwable e) { AppLog.w("SessionHolder/search", e); } });
            });
            return Futures.immediateFuture(LibraryResult.ofVoid());
        }

        @Override public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetSearchResult(MediaLibrarySession s,
                MediaSession.ControllerInfo ci, String query, int page, int pageSize, MediaLibraryService.LibraryParams params) {
            LibraryResult<ImmutableList<MediaItem>> empty = LibraryResult.ofItemList(ImmutableList.of(), params);
            if (!trusted(ci)) return Futures.immediateFuture(empty);
            return io(() -> {
                List<MediaItem> l = AutoCatalog.page(AutoCatalog.searchItems(AutoCatalog.source(app), query), page, pageSize);
                grantArt(ci, l);
                return LibraryResult.ofItemList(ImmutableList.copyOf(l), params);
            }, empty);
        }

        // Auto / voice send a bare media id or a search query. v18.5: browsed ids get the real track URI and metadata
        // (media id kept, so SessionPlayer plays the whole list it came from); resume/search items pass through.
        // onSetMediaItems uses Media3's default, which calls this.
        @Override public ListenableFuture<List<MediaItem>> onAddMediaItems(MediaSession s, MediaSession.ControllerInfo ci, List<MediaItem> items) {
            if (!trusted(ci)) return Futures.immediateFuture(items);
            return io(() -> resolveAll(AutoCatalog.source(app), items), items);
        }
        // v18.1: Bluetooth/car "play" or the system resume card with nothing loaded (app was killed):
        // the last saved song and position. SessionPlayer restores the full queue on RESUME_ID.
        @Override public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                MediaSession s, MediaSession.ControllerInfo ci) {
            Resumption.Saved r = Resumption.load(app.getSharedPreferences("ui", Context.MODE_PRIVATE), ResumePos.prefs(app));
            if (r == null) return Futures.immediateFailedFuture(new UnsupportedOperationException("nothing to resume"));
            return Futures.immediateFuture(new MediaSession.MediaItemsWithStartPosition(
                    java.util.Collections.singletonList(Resumption.item(r)), 0, r.positionMs));
        }
    }

    static List<MediaItem> resolveAll(AutoCatalog.Source src, List<MediaItem> items) {
        List<MediaItem> out = new java.util.ArrayList<>(items.size());
        for (MediaItem m : items) out.add(AutoCatalog.resolveItem(src, m));
        return out;
    }

    /** PlayerService changed: let the session re-read it (main thread). */
    static void invalidate() {
        final SessionPlayer p = player;
        if (p == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) safeRefresh(p);
        else main.post(() -> safeRefresh(p));
    }

    static void safeRefresh(SessionPlayer p) {
        try { p.refresh(); } catch (Throwable e) { AppLog.w("SessionHolder.invalidate", e); }
    }

    /** The real player behind the session: the same calls the old platform session callback made. */
    static class ServiceTarget implements SessionPlayer.Target {
        final Context app;
        byte[] artBytes; String artKey;
        ServiceTarget(Context app) { this.app = app; }

        @Override public PlayerService.Track track() { return PlayerService.current(); }
        @Override public boolean alive() { return PlayerService.inst != null; }
        @Override public boolean playing() { PlayerService s = PlayerService.inst; return s != null && s.isPlaying(); }
        @Override public boolean preparing() { PlayerService s = PlayerService.inst; return s != null && s.mp != null && !s.prepared; }
        @Override public long positionMs() { PlayerService s = PlayerService.inst; return s == null ? 0 : s.position(); }
        @Override public long durationMs() { PlayerService s = PlayerService.inst; return s == null ? 0 : s.duration(); }
        @Override public float speed() { return PlayerSettings.speed; }
        @Override public String nowOnAir(PlayerService.Track t) { return Icy.now(t); }
        @Override public byte[] art(PlayerService.Track t) {
            PlayerService s = PlayerService.inst;
            if (s == null || s.artBmp == null || !String.valueOf(t.art).equals(s.artFor)) return null;
            String key = s.artFor + "@" + System.identityHashCode(s.artBmp);
            if (!key.equals(artKey)) {
                artKey = key; artBytes = null;
                try {
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    s.artBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o);
                    artBytes = o.toByteArray();
                } catch (Throwable e) { AppLog.w("SessionHolder.art", e); }
            }
            return artBytes;
        }
        @Override public void play() {
            if (PlayerService.current() == null) {
                PlaybackState.get().setQueue(new java.util.ArrayList<>());
                PlayerService.restore(app);
            }
            if (PlayerService.current() == null) {
                List<PlayerService.Track> all = AutoCatalog.songs(app);
                if (all.isEmpty()) return;
                PlaybackState.get().setShuffle(true);
                PlayerService.playQueue(app, all, new java.util.Random().nextInt(all.size()));
                return;
            }
            PlayerService.direct(app, PlayerService.A_TOGGLE);   // v19.4: in-process call when the service runs
        }
        @Override public void pause() { if (PlayerService.inst != null) PlayerService.inst.pause(); }
        @Override public void next() { PlayerService.direct(app, PlayerService.A_NEXT); }
        @Override public void prev() { PlayerService.direct(app, PlayerService.A_PREV); }
        @Override public void stop() { if (PlayerService.inst != null) PlayerService.direct(app, PlayerService.A_STOP); }
        @Override public void seek(long ms) {
            PlayerService s = PlayerService.inst;
            if (s != null) { s.seekTo((int) ms); s.changed(); }
        }
        @Override public void playFromId(String id) {
            AutoCatalog.Pick p = AutoCatalog.resolve(app, id);
            if (p == null || p.list.isEmpty()) return;
            if (p.shuffle) PlaybackState.get().setShuffle(true);
            PlayerService.playQueue(app, p.list, p.index);
        }
        @Override public void playFromSearch(String query) {
            AutoCatalog.Pick p = AutoCatalog.search(app, query);
            if (p == null || p.list.isEmpty()) return;
            if (p.shuffle) PlaybackState.get().setShuffle(true);
            PlayerService.playQueue(app, p.list, p.index);
        }
    }
}
