package com.arman.musicplayer;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.AuxEffectInfo;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.metadata.MetadataRenderer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.video.VideoRendererEventListener;
import androidx.media3.extractor.metadata.icy.IcyInfo;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * v16.2: one Media3 ExoPlayer behind a small MediaPlayer-like face, so PlayerService keeps its shape
 * (one player per song, a second one only while crossfading, gapless = the next song queued inside the same player).
 *
 * Threading: ExoPlayer lives on the main looper. Every method here may be called from any thread:
 * off the main thread, commands are posted to it and getters return the last value seen on it.
 *
 * v16.5 MediaPlayer fallback: files ExoPlayer cannot play are played by android.media.MediaPlayer inside the same
 * Xp, so PlayerService does not notice. MIDI-family/ringtone files go there up front (PlayFormats); any other local
 * file that ExoPlayer fails to read/decode is retried there once (mid-song failures resume at the same spot).
 * The MediaPlayer uses the same fixed audio session id (EQ/bass/visualizer/LoudnessEnhancer keep working), the same
 * wake mode, volume (balance as left/right volume), speed/pitch (PlaybackParams), seek and aux reverb.
 * Network streams never fall back. A MediaPlayer song is never part of gapless: nothing is queued behind it and it
 * is never queued itself, so moving into or out of it is an ordinary track change (no gapless join).
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
class Xp {   // v18.3: not final so tests can stand in a fake player (FakeXp); no subclass in the app
    interface OnPrepared { void onPrepared(Xp p); }
    interface OnCompletion { void onCompletion(Xp p); }
    interface OnError { void onError(Xp p, PlaybackException e); }
    /** The queued next song (gapless) just took over inside this player. */
    interface OnAdvance { void onAdvance(Xp p); }
    /** A radio station sent a new "StreamTitle" inside the audio. */
    interface OnIcy { void onIcy(Xp p, String title); }
    /** v16.5: the queued next song (gapless) failed; this player has stopped. */
    interface OnNextFailed { void onNextFailed(Xp p); }

    static final String UA = "Armusic/16.2 (Android)";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    final ExoPlayer player;
    private OnPrepared onPrepared;
    private OnCompletion onCompletion;
    private OnError onError;
    private OnAdvance onAdvance;
    private OnIcy onIcy;
    private OnNextFailed onNextFailed;

    private boolean prepareFired = false, released = false, hlsRetried = false;
    private int lastState = Player.STATE_IDLE;
    private String sourceUri;           // the song this player is on now (follows gapless advances)
    private String nameHint;            // its file path/name, for content:// uris without an extension
    private boolean nextFailed = false; // the queued song broke: ignore the pending advance

    // v16.5 MediaPlayer fallback (main thread only)
    private final Context app;
    private final int session;
    private android.media.MediaPlayer fb;   // non-null = this player now plays through MediaPlayer
    private boolean fbTried = false, fbPrepared = false, fbStarted = false, fbSilent = false;
    private boolean fbWantPlay = false;
    private int fbResumeAt = 0;
    private float vol = 1f, spd = 1f, pit = 1f;
    private boolean paramsSet = false;
    private int auxId = 0; private float auxLevel = 0f; private boolean auxSet = false;
    private volatile int cPos = 0, cDur = 0;
    private volatile boolean cPlaying = false;

    /** v18.6: true while this player plays through the MediaPlayer fallback (the app EQ then maps to the system EQ). */
    boolean onFallback() { return fb != null; }

    /** v18.3 test seam: a player with no ExoPlayer behind it, for a test subclass that overrides every call. */
    Xp(Context c) { app = c.getApplicationContext(); session = 0; player = null; }

    Xp(Context c, int sessionId) {
        app = c.getApplicationContext();
        session = sessionId;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(UA)
                .setAllowCrossProtocolRedirects(true)   // http -> https (and back) like MediaPlayer did
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000);
        DefaultDataSource.Factory data = new DefaultDataSource.Factory(app, http);   // content://, file://, /path, http(s)
        player = new ExoPlayer.Builder(app, new AudioOnlyRenderers(app))
                .setLooper(Looper.getMainLooper())
                // constant-bitrate seeking: files without a seek table (ADTS .aac, AMR, header-less MP3) stay seekable
                .setMediaSourceFactory(new DefaultMediaSourceFactory(data,
                        new androidx.media3.extractor.DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                        false)                          // audio focus stays in PlayerService (its own listener)
                .setHandleAudioBecomingNoisy(false)     // PlayerService has its own becoming-noisy receiver
                .setWakeMode(C.WAKE_MODE_LOCAL)         // CPU awake; Wi-Fi is held by PlayerService.netLock
                .setPauseAtEndOfMediaItems(false)
                .build();
        // v17.5: these calls check the player's thread (main looper); built off the main thread they used to throw
        // IllegalStateException, so they go through run() like every other call. Posted calls keep their order.
        run(() -> {
            if (released) return;
            if (sessionId != 0) player.setAudioSessionId(sessionId);   // fixed id: EQ/bass/visualizer stay attached
            player.setRepeatMode(Player.REPEAT_MODE_OFF);
        });
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                int prev = lastState; lastState = state;
                refresh();
                if (released || fb != null) return;
                if (state == Player.STATE_READY && !prepareFired) {
                    prepareFired = true;
                    if (onPrepared != null) onPrepared.onPrepared(Xp.this);
                } else if (state == Player.STATE_ENDED && prev != Player.STATE_ENDED && prepareFired) {
                    if (onCompletion != null) onCompletion.onCompletion(Xp.this);
                }
            }
            @Override public void onIsPlayingChanged(boolean isPlaying) { refresh(); }
            @Override public void onPlayerError(@NonNull PlaybackException e) {
                if (released || fb != null) return;
                // Station URL without ".m3u8" that turns out to be HLS: try once more as HLS.
                if (!hlsRetried && !prepareFired && sourceUri != null && sourceUri.startsWith("http")
                        && e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) {
                    hlsRetried = true;
                    boolean pwr = player.getPlayWhenReady();
                    player.setMediaItem(new MediaItem.Builder().setUri(sourceUri).setMimeType(MimeTypes.APPLICATION_M3U8).build());
                    player.setPlayWhenReady(pwr);
                    player.prepare();
                    return;
                }
                // Live HLS fell behind its window (e.g. after a long pause): jump to live and carry on.
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    return;
                }
                AppLog.w("ExoPlayer " + e.getErrorCodeName() + " " + Icy.host(String.valueOf(sourceUri)), e);
                // v16.5: the queued gapless song broke (not the one playing): stop here, let PlayerService skip it.
                if (prepareFired && onNextFailed != null && errorInQueuedSong(e)) {
                    nextFailed = true;
                    try { player.stop(); player.clearMediaItems(); } catch (Throwable t) { AppLog.w("Xp stop after next failed", t); }
                    refresh();
                    MAIN.post(() -> { if (!released && onNextFailed != null) onNextFailed.onNextFailed(Xp.this); });
                    return;
                }
                // v16.5: a local file ExoPlayer cannot read or decode: try once with MediaPlayer.
                if (!fbTried && PlayFormats.retryWithMediaPlayer(sourceUri, e.errorCode)) {
                    int at = 0;
                    if (prepareFired) try { at = (int) Math.max(0, Math.min(Integer.MAX_VALUE, player.getCurrentPosition())); } catch (Throwable t) { at = cPos; }
                    boolean play = prepareFired && player.getPlayWhenReady();
                    AppLog.i(app, "Xp: MediaPlayer fallback after " + e.getErrorCodeName());
                    startFallback(sourceUri, at, play, prepareFired);
                    return;
                }
                if (onError != null) onError.onError(Xp.this, e);
            }
            @Override public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
                if (released || fb != null || reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return;
                int idx = player.getCurrentMediaItemIndex();
                if (idx <= 0) return;
                MAIN.post(() -> {
                    if (released || nextFailed || fb != null) return;
                    try { String u = player.getCurrentMediaItem() == null ? null : player.getCurrentMediaItem().mediaId; if (u != null && !u.isEmpty()) { sourceUri = u; nameHint = null; } }
                    catch (Throwable t) { AppLog.w("Xp current uri", t); }
                    try { int i = player.getCurrentMediaItemIndex(); if (i > 0) player.removeMediaItems(0, i); }
                    catch (Throwable t) { AppLog.w("Xp drop finished item", t); }
                    refresh();
                    if (onAdvance != null) onAdvance.onAdvance(Xp.this);
                });
            }
            @Override public void onMetadata(@NonNull Metadata m) {
                if (released || fb != null || onIcy == null) return;
                for (int i = 0; i < m.length(); i++) {
                    Metadata.Entry e = m.get(i);
                    if (e instanceof IcyInfo) {
                        String t = ((IcyInfo) e).title;
                        if (t != null) onIcy.onIcy(Xp.this, t.trim());
                    }
                }
            }
        });
    }

    static boolean onMain() { return Looper.myLooper() == Looper.getMainLooper(); }
    private static void run(Runnable r) { if (onMain()) r.run(); else MAIN.post(r); }

    private void refresh() {
        if (released) return;
        if (fb != null) {
            try {
                cPlaying = fbStarted;
                if (fbPrepared) {
                    cPos = Math.max(0, fb.getCurrentPosition());
                    int d = fb.getDuration();
                    cDur = d > 0 ? d : 0;
                }
            } catch (Throwable ignored) { L.d("Xp/refresh", ignored); }
            return;
        }
        try {
            cPlaying = isPlayingNow();
            long p = player.getCurrentPosition();
            cPos = (int) Math.max(0, Math.min(Integer.MAX_VALUE, p));
            long d = player.getDuration();
            cDur = d == C.TIME_UNSET || d <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, d);
        } catch (Throwable ignored) { L.d("Xp/refresh#2", ignored); }
    }

    /** MediaPlayer "started" semantics: asked to play and not stopped/finished (true while re-buffering too). */
    private boolean isPlayingNow() {
        int s = player.getPlaybackState();
        return player.getPlayWhenReady() && s != Player.STATE_IDLE && s != Player.STATE_ENDED;
    }

    void setOnPreparedListener(OnPrepared l) { onPrepared = l; }
    void setOnCompletionListener(OnCompletion l) { onCompletion = l; }
    void setOnErrorListener(OnError l) { onError = l; }
    void setOnAdvanceListener(OnAdvance l) { onAdvance = l; }
    void setOnIcyListener(OnIcy l) { onIcy = l; }
    void setOnNextFailedListener(OnNextFailed l) { onNextFailed = l; }

    static MediaItem item(String uri) {
        MediaItem.Builder b = new MediaItem.Builder()
                .setUri(uri.startsWith("/") ? Uri.fromFile(new java.io.File(uri)) : Uri.parse(uri))
                .setMediaId(uri);   // v16.5: tells which song a gapless advance or error is about
        String low = uri.toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("http") && (low.contains(".m3u8"))) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        return b.build();
    }

    /** setDataSource + prepareAsync: OnPrepared fires once the first frame can play. Does not start playback. */
    void prepare(String uri) { prepare(uri, null); }

    /** [hint] = the song's file path/name (used when a content:// uri has no extension), may be null. */
    void prepare(String uri, String hint) {
        run(() -> {
            if (released) return;
            if (uri == null || uri.isEmpty()) {   // v17.5: no media item -> report an error instead of an NPE on the main thread
                final PlaybackException e = new PlaybackException("No source", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND);
                MAIN.post(() -> { if (!released && onError != null) onError.onError(Xp.this, e); });
                return;
            }
            sourceUri = uri; nameHint = hint; prepareFired = false; hlsRetried = false; nextFailed = false;
            if (fb == null && !fbTried && PlayFormats.mediaPlayerOnly(uri, hint)) {   // MIDI & co.: MediaPlayer up front
                AppLog.i(app, "Xp: MediaPlayer for ." + PlayFormats.ext(PlayFormats.ext(uri).isEmpty() ? hint : uri));
                startFallback(uri, 0, false, false);
                return;
            }
            if (fb != null) return;   // prepare() is called once per Xp; a second call on a fallback player is ignored
            player.setPlayWhenReady(false);
            player.setMediaItem(item(uri));
            player.prepare();
        });
    }

    void start() {
        run(() -> {
            if (released) return;
            if (fb != null) {
                fbWantPlay = true;
                if (fbPrepared && !fbStarted) {
                    try { fb.start(); fbStarted = true; applyFbParams(); } catch (Throwable t) { AppLog.w("Xp fallback start", t); }
                }
                refresh();
                return;
            }
            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare(); player.play(); refresh();
        });
    }
    void pause() {
        run(() -> {
            if (released) return;
            if (fb != null) {
                fbWantPlay = false;
                if (fbPrepared && fbStarted) { try { fb.pause(); } catch (Throwable t) { AppLog.w("Xp fallback pause", t); } }
                fbStarted = false; refresh();
                return;
            }
            player.pause(); refresh();
        });
    }
    void seekTo(int ms) {
        run(() -> {
            if (released) return;
            if (fb != null) {
                if (fbPrepared) { try { fb.seekTo(Math.max(0, ms)); } catch (Throwable t) { AppLog.w("Xp fallback seek", t); } }
                else fbResumeAt = Math.max(0, ms);
                refresh();
                return;
            }
            player.seekTo(Math.max(0, ms)); refresh();
        });
    }
    void setVolume(float v) {
        run(() -> {
            if (released) return;
            vol = Math.max(0f, Math.min(1f, v));
            if (fb != null) applyFbVolume(); else player.setVolume(vol);
        });
    }
    void setSpeedPitch(float speed, float pitch) {
        run(() -> {
            if (released) return;
            spd = speed; pit = pitch; paramsSet = true;
            if (fb != null) applyFbParams(); else player.setPlaybackParameters(new PlaybackParameters(speed, pitch));
        });
    }
    void setAux(int effectId, float level) {
        run(() -> {
            if (released) return;
            auxId = effectId; auxLevel = level; auxSet = true;
            if (fb != null) applyFbAux(); else player.setAuxEffectInfo(new AuxEffectInfo(effectId, level));
        });
    }

    /** v16.5: may [uri] be queued behind the current song (gapless)? Not when either side plays through MediaPlayer. */
    boolean canQueueNext(String uri, String hint) {
        return !released && fb == null && !PlayFormats.mediaPlayerOnly(sourceUri, nameHint) && PlayFormats.canQueueGapless(uri, hint);
    }

    /** v22.9: an http(s) song can follow inside this player (ExoPlayer pre-loads it near the end of this one). */
    boolean canQueueOnline(String uri) {
        return !released && fb == null && uri != null && (uri.startsWith("https://") || uri.startsWith("http://"))
                && !PlayFormats.mediaPlayerOnly(sourceUri, nameHint);
    }

    /** Gapless: queue [uri] to follow the current song inside this player. */
    void setNext(String uri) {
        run(() -> {
            if (released || fb != null || uri == null || uri.isEmpty()) return;   // a MediaPlayer song has no gapless follow-up
            clearNextNow();
            player.addMediaItem(item(uri));
        });
    }

    void clearNext() { run(this::clearNextNow); }

    private void clearNextNow() {
        if (released || fb != null) return;
        try {
            int n = player.getMediaItemCount(), cur = player.getCurrentMediaItemIndex();
            if (n > cur + 1) player.removeMediaItems(cur + 1, n);
        } catch (Throwable t) { AppLog.w("Xp clearNext", t); }
    }

    boolean isPlaying() { if (released) return false; if (onMain()) refresh(); return cPlaying; }
    int getCurrentPosition() { if (released) return 0; if (onMain()) refresh(); return cPos; }
    int getDuration() { if (released) return 0; if (onMain()) refresh(); return cDur; }

    void release() {
        run(() -> {
            if (released) return;
            released = true;
            onPrepared = null; onCompletion = null; onError = null; onAdvance = null; onIcy = null; onNextFailed = null;
            if (fb != null) { try { fb.release(); } catch (Throwable t) { AppLog.w("Xp fallback release", t); } fb = null; Eq10.syncFallback(); }
            try { player.release(); } catch (Throwable t) { AppLog.w("Xp release", t); }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // v16.5 gapless error attribution

    /** Did [e] come from the song queued behind the current one (not from the one playing)? */
    private boolean errorInQueuedSong(PlaybackException e) {
        try {
            int count = player.getMediaItemCount();
            if (count < 2 && player.getCurrentMediaItemIndex() <= 0) return false;
            int idx = player.getCurrentMediaItemIndex();
            if (e instanceof ExoPlaybackException && ((ExoPlaybackException) e).mediaPeriodId != null) {
                Timeline tl = player.getCurrentTimeline();
                int pi = tl.getIndexOfPeriod(((ExoPlaybackException) e).mediaPeriodId.periodUid);
                if (pi != C.INDEX_UNSET) idx = tl.getPeriod(pi, new Timeline.Period()).windowIndex;
            }
            if (idx > 0) return true;
            // Some source errors of the queued song surface while the finished one is still "current":
            // count it as the next song's when the current one had (nearly) played out.
            return count >= 2 && cDur > 0 && cPos >= cDur - 3000;
        } catch (Throwable t) { AppLog.w("Xp error attribution", t); return false; }
    }

    // ---------------------------------------------------------------------------------------------
    // v16.5 MediaPlayer fallback

    /**
     * Switch this player to MediaPlayer for [uri]. [silent] = the song was already playing in ExoPlayer, so resume at
     * [at] (playing if [play]) without firing OnPrepared again; otherwise OnPrepared fires as usual.
     */
    private void startFallback(String uri, int at, boolean play, boolean silent) {
        fbTried = true;
        try { player.stop(); player.clearMediaItems(); } catch (Throwable t) { AppLog.w("Xp stop for fallback", t); }
        android.media.MediaPlayer m = new android.media.MediaPlayer();
        fb = m; Eq10.syncFallback();   // v18.6: the app EQ moves to the system Equalizer for MediaPlayer
        fbPrepared = false; fbStarted = false; fbSilent = silent; fbWantPlay = play; fbResumeAt = Math.max(0, at);
        try {
            if (session != 0) m.setAudioSessionId(session);   // same fixed id: EQ/bass/visualizer stay attached
            m.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
            m.setWakeMode(app, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            m.setOnPreparedListener(mp -> onFbPrepared(m));
            m.setOnCompletionListener(mp -> {
                if (released || fb != m) return;
                fbStarted = false; fbWantPlay = false; refresh();
                if (onCompletion != null) onCompletion.onCompletion(Xp.this);
            });
            m.setOnErrorListener((mp, what, extra) -> {
                if (released || fb != m) return true;
                fbFailed("MediaPlayer error " + what + "/" + extra, null);
                return true;
            });
            if (uri.startsWith("/")) m.setDataSource(uri);
            else m.setDataSource(app, Uri.parse(uri));
            applyFbAux();
            applyFbVolume();
            m.prepareAsync();
        } catch (Throwable t) {
            fbFailed("MediaPlayer setDataSource/prepare", t);
        }
    }

    private void onFbPrepared(android.media.MediaPlayer m) {
        if (released || fb != m) return;
        fbPrepared = true;
        applyFbAux();
        try { if (fbResumeAt > 0) m.seekTo(fbResumeAt); } catch (Throwable t) { AppLog.w("Xp fallback resume", t); }
        fbResumeAt = 0;
        refresh();
        if (!fbSilent) {   // first start of this song: PlayerService.onPrepared seeks/starts it as with ExoPlayer
            prepareFired = true;
            if (onPrepared != null) onPrepared.onPrepared(Xp.this);
            return;
        }
        prepareFired = true;
        if (fbWantPlay) {
            try { m.start(); fbStarted = true; applyFbParams(); } catch (Throwable t) { AppLog.w("Xp fallback start", t); }
        }
        refresh();
    }

    private void fbFailed(String what, Throwable t) {
        AppLog.w("Xp fallback failed: " + what + " " + Icy.host(String.valueOf(sourceUri)), t);
        fbStarted = false; fbPrepared = false; fbWantPlay = false;
        cPlaying = false;
        final PlaybackException e = new PlaybackException("MediaPlayer fallback failed: " + what, t,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED);
        // posted: PlayerService may rebuild the player from its error handler
        MAIN.post(() -> { if (!released && onError != null) onError.onError(Xp.this, e); });
    }

    /** Volume times left/right balance (same curve as the old MediaPlayer setVolume(l, r) and BalanceProcessor). */
    private void applyFbVolume() {
        if (fb == null) return;
        float b = PlayerSettings.balance;
        float gl = Math.min(1f, 1f - b), gr = Math.min(1f, 1f + b);
        try { fb.setVolume(vol * gl, vol * gr); } catch (Throwable t) { AppLog.w("Xp fallback volume", t); }
    }

    /** Speed/pitch only once set (normal speed never touches PlaybackParams), and only while playing: on a paused
     *  MediaPlayer, setting a speed would start playback. */
    private void applyFbParams() {
        if (fb == null || !paramsSet || !fbPrepared || !fbStarted) return;
        try { fb.setPlaybackParams(new android.media.PlaybackParams().setSpeed(spd).setPitch(pit)); }
        catch (Throwable t) { AppLog.w("Xp fallback speed/pitch", t); }   // e.g. MIDI: plays at normal speed
    }

    private void applyFbAux() {
        if (fb == null || !auxSet) return;
        try { fb.attachAuxEffect(auxId); fb.setAuxEffectSendLevel(auxLevel); }
        catch (Throwable t) { AppLog.w("Xp fallback reverb", t); }
    }

    // ---------------------------------------------------------------------------------------------

    /** Audio + ICY metadata only: no video/text renderers, so R8 can drop them and the APK stays small. */
    static final class AudioOnlyRenderers implements RenderersFactory {
        private final Context c;
        AudioOnlyRenderers(Context c) { this.c = c; }

        @NonNull @Override
        public Renderer[] createRenderers(@NonNull Handler eventHandler, @NonNull VideoRendererEventListener video,
                                         @NonNull AudioRendererEventListener audio, @NonNull TextOutput text,
                                         @NonNull MetadataOutput metadata) {
            boolean hiRes = Eq10.hiRes;   // v20.6: read when the song's player is made, so a change applies from the next song
            AudioSink sink = new DefaultAudioSink.Builder(c)
                    .setAudioProcessors(new AudioProcessor[]{ new EqProcessor(), new BalanceProcessor() })   // v18.6 app EQ, then balance
                    .setEnableFloatOutput(hiRes)   // v20.6: 24/32-bit/float played at full resolution...
                    .build();
            if (hiRes) sink = new HiResSink(sink);   // ...with the EQ and balance applied by the wrapper
            return new Renderer[]{
                    new MediaCodecAudioRenderer(c, MediaCodecSelector.DEFAULT, eventHandler, audio, sink),
                    new MetadataRenderer(metadata, eventHandler.getLooper())
            };
        }
    }

    /**
     * Left/right balance (ExoPlayer has one volume, MediaPlayer had two). Reads PlayerSettings.balance live:
     * -1 = left only, +1 = right only, same curve as the old setVolume(l, r). Mono is spread to both sides.
     */
    static final class BalanceProcessor extends BaseAudioProcessor {
        private int channels;

        @NonNull @Override
        protected AudioFormat onConfigure(@NonNull AudioFormat in) throws UnhandledAudioFormatException {
            if (in.encoding != C.ENCODING_PCM_16BIT || in.channelCount > 2) return AudioFormat.NOT_SET;   // pass through
            channels = in.channelCount;
            return new AudioFormat(in.sampleRate, 2, C.ENCODING_PCM_16BIT);
        }

        @Override public void queueInput(@NonNull ByteBuffer in) {
            int pos = in.position(), lim = in.limit();
            int frames = (lim - pos) / (2 * channels);
            ByteBuffer out = replaceOutputBuffer(frames * 4);
            float b = PlayerSettings.balance;
            float gl = Math.min(1f, 1f - b), gr = Math.min(1f, 1f + b);
            boolean flat = gl >= 0.999f && gr >= 0.999f;
            in.order(ByteOrder.nativeOrder());
            for (int i = 0; i < frames; i++) {
                short l = in.getShort(), r = channels == 2 ? in.getShort() : l;
                if (flat) { out.putShort(l); out.putShort(r); }
                else { out.putShort((short) Math.round(l * gl)); out.putShort((short) Math.round(r * gr)); }
            }
            in.position(lim);
            out.flip();
        }
    }
}
