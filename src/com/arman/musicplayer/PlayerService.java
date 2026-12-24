package com.arman.musicplayer;

import android.net.ConnectivityManager;

import static com.arman.musicplayer.PlayerSettings.*;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * v16.2: playback runs on AndroidX Media3 ExoPlayer (through {@link Xp}) instead of android.media.MediaPlayer.
 * Same model as before: one player per song, a second one only during a crossfade, gapless = next song queued
 * inside the current player. All players share one fixed audio session id, so EQ / bass / virtualizer /
 * loudness / visualizer stay attached across songs and crossfades.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
// v18.1: a Media3 MediaSessionService (for MediaButtonReceiver playback resumption); notification stays app-built.
public class PlayerService extends androidx.media3.session.MediaLibraryService {   // v18.5: + Auto browse

    public static class Track {
        public String title, subtitle, uri, art;
        public boolean live;
        public long albumId = -1, duration = 0, dateAdded = 0;
        public String source = "", downloadUrl = null;
        public String album = "", artist = "", folder = "";
        public String desc = null;
        public String path = null;
        /** v20.0 album data from MediaStore (disc/track 0 = unknown, year 0 = unknown). */
        public int disc = 0, track = 0, year = 0;
        public String albumArtist = "", genre = "";
        /** v24.2 podcast chapters: a Podcasting 2.0 chapters file, and chapters found in the feed or the notes ("ms\ttitle" lines). */
        public String chapUrl = null, chapIn = null;
        /** v20.0 normalized search text, built on first search (SearchNorm.key). */
        transient String nk;
        /** v20.4 cached search fields (split nk) and Persian sort keys (SortKey). */
        transient String[] nf, sk;
        public Track(String title, String subtitle, String uri, boolean live) {
            this.title = title; this.subtitle = subtitle; this.uri = uri; this.live = live;
        }
    }

    public interface Listener { void onPlayerChanged(); }

    // v24.2: the queue <-> JSON code and the recent-stations list moved to TrackJson; these stay as the old entry points.
    public static org.json.JSONArray tracksToJson(List<Track> list) { return TrackJson.toJson(list); }
    static void rememberStation(android.content.Context c, Track t) { TrackJson.rememberStation(c, t); }
    public static List<Track> tracksFromJson(String json) { return TrackJson.fromJson(json); }

    /** Restores the last session (queue, song and position) without playing. */
    public static boolean restore(Context c) {
        SharedPreferences p = c.getSharedPreferences("ui", MODE_PRIVATE);
        if (!p.getBoolean("resume", true) || !PS.queue().isEmpty()) return false;
        List<Track> q = tracksFromJson(p.getString("resQueue", "[]"));
        int i = p.getInt("resIndex", -1);
        if (q.isEmpty() || i < 0 || i >= q.size()) return false;
        PS.setQueue(q); PS.setIndex(i);
        PS.setResumePos(q.get(i).live ? 0 : ResumePos.read(p, ResumePos.prefs(c), q.get(i).uri));
        return true;
    }


    // v19.2: crossfade, A-B repeat, sleep timer, speed, pitch and balance moved to PlayerSettings (static import)
    static final String CH = "player";
    static final int NID = 7;
    static final String A_PLAY = "play", A_TOGGLE = "toggle", A_NEXT = "next", A_PREV = "prev", A_STOP = "stop";
    static final String A_ALARM = "alarm";   // v24.2 RadioAlarm

    public static PlayerService inst;
    /** v18.2 Queue, index, position, shuffle and repeat live in one owner. */
    static final PlaybackState PS = PlaybackState.get();
    public static Listener listener;
    public static String status = "";
    public static int sessionId = 0;

    boolean sleepDucked = false;
    boolean paramsTouched;

    /** v26.3: player loudness (song gain, ducking, sleep fade) lives in Mix. */
    static void setVol(Xp p, float v) { Mix.setVol(p, v); }
    static void reVol(Xp p) { Mix.reVol(p); }
    void reVolAll() { reVol(mp); reVol(fadeOut); }

    public void applyBalance() { try { if (isPrepared() && fadeOut == null && !sleepDucked) setVol(mp, 1f); } catch (Exception ignored) { AppLog.w("PlayerService/applyBalance", ignored); } }

    Xp mp;
    boolean prepared = false;
    Xp fadeOut;
    long fadeStart = 0;
    boolean fadePending = false;
    long lastSave = 0;
    AudioManager am;
    AudioFocusRequest focusReq;
    final Random rnd = new Random();
    final Handler h = new Handler(Looper.getMainLooper());

    /** v17.8: platform token of the Media3 session (SessionHolder), for the notification. */
    android.media.session.MediaSession.Token session;
    android.graphics.Bitmap artBmp;
    String artFor = null;

    /** v26.3: the phone's Equalizer, bass boost and 3D surround live in SysEq. */
    final SysEq fx = new SysEq(this);
    public android.media.audiofx.LoudnessEnhancer boost;
    public android.media.audiofx.PresetReverb reverb;   // v11.0, aux effect on the output mix
    int normMb = 0;            // v11.0: current song's positive normalisation gain, in millibels, added to Volume boost
    double normPeak = Double.NaN;   // v18.9: that song's tagged peak (linear), NaN when unknown
    android.net.wifi.WifiManager.WifiLock wifiLock;
    boolean cacheAsked = false;   // v11.0: this song was handed to the online cache
    int xfadeMs = 0;              // v11.0: smart crossfade length for the transition in progress
    final AudioFx.Stillness still = new AudioFx.Stillness();

    final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (isPlaying()) pause(); }
    };

    boolean focusPaused = false;   // v16.1: paused by a call or another app, resume when it ends
    final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        try {
            if (mp == null || !prepared) return;
            if (change == AudioManager.AUDIOFOCUS_LOSS) { focusPaused = false; pause(); }
            else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { if (isPlaying()) { focusPaused = true; pause(); } }
            else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { Mix.duckF = 0.3f; reVolAll(); }
            else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                Mix.duckF = 1f; reVolAll();
                if (focusPaused) {
                    focusPaused = false;
                    if (!isPlaying()) { mp.start(); applySpeed(); changed(); }
                }
            }
        } catch (Throwable e) { AppLog.w("focus change", e); }
    };

    // gapless: the next song is queued inside mp (ExoPlayer playlist); these say which one
    Track nextTrack;
    int nextIndex = -1;
    boolean nextReady = false;
    int nextSkip = 0;   // silent-intro skip to apply when the queued song takes over

    static boolean isLocalUri(String u) { return u != null && (u.startsWith("content:") || u.startsWith("file:") || u.startsWith("/")); }

    boolean gaplessOn() { return getSharedPreferences("ui", MODE_PRIVATE).getBoolean("gapless", true); }

    void cancelNext() {
        if (nextTrack != null) {
            try { if (mp != null) mp.clearNext(); } catch (Throwable ignored) { AppLog.w("PlayerService/cancelNext", ignored); }
        }
        nextTrack = null; nextIndex = -1; nextReady = false; nextSkip = 0; nextOnline = false;
    }
    boolean nextOnline;   // v22.9: the queued next song streams from the internet

    void prepareGaplessNext() { Gapless.prepare(this); }   // v27.4: lives in Gapless

    boolean counted = false;
    long playedMs = 0, listenMs = 0;

    /** v23.5: 10 times a second only while something needs it; paused with nothing pending, once a second. */
    static long tickDelay(boolean playing, boolean sleepSet, boolean fading, boolean abSet) {
        return (playing || sleepSet || fading || abSet) ? 100 : 1000;
    }

    final Runnable abLoop = new Runnable() {
        @Override public void run() {
            if (abA >= 0 && abB > abA && isPlaying() && abLoopDue(abA, abB, mp.getCurrentPosition())) mp.seekTo(abA);
            SleepTimer.tick(PlayerService.this);   // v27.2: the sleep timer lives in SleepTimer
            crossfadeTick();
            outroTick();
            if (nextTrack != null && Gapless.stale(PlayerService.this)) cancelNext();
            PlayCount.tick(PlayerService.this);   // v27.3: play counting, listening time and the online cache hand-off
            if (isPlaying() && System.currentTimeMillis() - lastSave > 5000) saveState();
            h.postDelayed(this, tickDelay(isPlaying(), sleepAt > 0, fadeOut != null, abA >= 0));
        }
    };

    // v27.2: the recent-queues history lives in RecentQueues
    static boolean sameList(List<Track> a, List<Track> b) { return RecentQueues.sameList(a, b); }
    static String queueName(List<Track> q) { return RecentQueues.name(q); }
    static void rememberQueue(Context c) { RecentQueues.remember(c); }

    public static void playQueue(Context c, List<Track> q, int i) {
        if (!sameList(PS.queue(), q)) rememberQueue(c);
        PS.setQueue(new ArrayList<>(q));
        PS.setIndex(i);
        PS.setResumePos(0);
        send(c, A_PLAY);
    }

    // ---------- v19.0: only this app may send play/pause/next/previous/stop (v26.3: Control) ----------
    static final String EXTRA_TOKEN = Control.EXTRA_TOKEN;
    static String token(Context c) { return Control.token(c); }
    static Intent control(Context c, String action) { return Control.control(c, action); }
    static boolean isControl(String a) { return Control.isControl(a); }
    static boolean tokenMatches(String given, String mine) { return Control.tokenMatches(given, mine); }
    static boolean trusted(Context c, Intent i) { return Control.trusted(c, i); }
    public static void send(Context c, String action) { Control.send(c, action); }

    // v26.9: the crossfade itself (ramp, when to start, hand-over to the next song) lives in Crossfade
    void crossfadeTick() { Crossfade.tick(this); }
    void endFade() { Crossfade.end(this); }

    /** Smart shuffle: a random song that is not the current one, avoiding the same artist and the last few songs when it can. */
    final java.util.ArrayDeque<String> recentShuffle = new java.util.ArrayDeque<>();

    int pickShuffle() { return pickShuffle(PS.queue(), PS.index(), recentShuffle, rnd); }

    /** v16.6 (same logic, static for tests). Needs at least 2 songs in the queue. */
    static int pickShuffle(List<Track> queue, int index, java.util.ArrayDeque<String> recentShuffle, java.util.Random rnd) {
        int n = queue.size();
        Track cur = index < 0 || index >= n ? null : queue.get(index);
        String ca = cur == null || cur.artist == null ? "" : cur.artist.toLowerCase(java.util.Locale.ROOT);
        if (cur != null) { recentShuffle.remove(cur.uri); recentShuffle.addLast(cur.uri); while (recentShuffle.size() > Math.min(20, n / 2)) recentShuffle.pollFirst(); }
        int best = -1;
        for (int tries = 0; tries < 24; tries++) {
            int c = rnd.nextInt(n);
            if (c == index) continue;
            Track t = queue.get(c);
            String a = t.artist == null ? "" : t.artist.toLowerCase(java.util.Locale.ROOT);
            boolean sameArtist = !ca.isEmpty() && !ca.startsWith("unknown") && a.equals(ca);
            boolean recent = recentShuffle.contains(t.uri);
            if (!sameArtist && !recent) return c;
            if (best < 0 || (!sameArtist && recent)) best = c;
        }
        if (best >= 0) return best;
        int c; do { c = rnd.nextInt(n); } while (c == index);
        return c;
    }

    void advanceIndex() {
        if (PS.shuffle() && PS.queue().size() > 1) {
            int n = plannedShuffle();
            clearShufflePlan();
            PS.setIndex(n);
        } else PS.setIndex(PS.nextInOrder());
    }

    // ---------- v19.4: the next shuffle song is chosen ahead, so its tags can be read before it starts ----------
    private Track planFor, planNext;
    private int planIdx = -1;

    /** The shuffle pick that will follow the current song; picked once per current song and kept until used. */
    int plannedShuffle() {
        List<Track> q = PS.queue();
        if (planValid(q, PS.index(), planFor, planIdx, planNext)) return planIdx;
        int n = pickShuffle();
        planFor = current(); planIdx = n; planNext = q.get(n);
        return n;
    }

    void clearShufflePlan() { planFor = null; planNext = null; planIdx = -1; }

    /** Pure: is the saved pick still for the song now playing, and still at that place in the queue? */
    static boolean planValid(List<Track> q, int index, Track planFor, int planIdx, Track planNext) {
        if (q == null || planFor == null || planNext == null || index < 0 || index >= q.size()) return false;
        if (planIdx < 0 || planIdx >= q.size() || planIdx == index) return false;
        return q.get(index) == planFor && q.get(planIdx) == planNext;
    }

    void saveState() {
        lastSave = System.currentTimeMillis();
        savePodPos();
        if (isPrepared()) LongResume.saveLongPos(this, current(), position(), duration());
        if (PS.queue().isEmpty() || PS.index() < 0) return;
        int from = Math.max(0, PS.index() - 150), to = Math.min(PS.queue().size(), PS.index() + 150);
        Track cur = current();
        int pos = position();
        ResumePos.write(this, cur == null ? null : cur.uri, pos);   // v23.2: the tick goes to the small file
        int idx = PS.index() - from;
        List<Track> part = new ArrayList<>(PS.queue().subList(from, to));
        if (savedPart != null && idx == savedIdx && sameList(part, savedPart)) return;   // queue unchanged: skip the big file
        getSharedPreferences("ui", MODE_PRIVATE).edit()
                .putString("resQueue", tracksToJson(part).toString())
                .putInt("resIndex", idx)
                .putInt("resPos", pos)
                .apply();
        savedPart = part; savedIdx = idx;
    }
    private List<Track> savedPart; private int savedIdx = -1;

    public static Track current() {
        if (PS.index() < 0 || PS.index() >= PS.queue().size()) return null;
        return PS.queue().get(PS.index());
    }

    @Override public void onCreate() {
        super.onCreate();
        inst = this;
        AppLog.init(this);
        watchNetwork();   // v22.8
        DeadStations.init(this);   // v23.3
        SongCache.warm(this);   // v20.2: recent gains into memory off the main thread (Rg.gainFor asks memory only there)
        crossfade = getSharedPreferences("ui", MODE_PRIVATE).getInt("xfade", 0);
        balance = getSharedPreferences("fx", MODE_PRIVATE).getFloat("balance", 0f);
        Eq10.load(this);   // v18.6 app EQ (read live by EqProcessor)
        SongCache.migrate(this);   // v18.9: old per-song "rg"/"fx2" prefs into the database, in the background
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        sessionId = am.generateAudioSessionId();
        setupEffects();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "Playback", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisy, f);
        h.post(abLoop);
        setupSession();
        setupDeviceWatch();
        updateShake();
    }

    // ---- auto-play on headphones / Bluetooth, shake to skip (v26.3: Hands) ----
    final Hands hands = new Hands(this);
    static boolean isHeadphone(int type) { return Hands.isHeadphone(type); }
    void setupDeviceWatch() { hands.watchDevices(); }
    void updateShake() { hands.updateShake(); }

    void setupSession() {
        session = SessionHolder.token(this);
        // v18.1: register with this MediaSessionService so Media3 can ask for the foreground on a play request
        try { MediaLibrarySession ms = SessionHolder.get(this); if (ms != null) addSession(ms); } catch (Throwable e) { AppLog.w("PlayerService/setupSession", e); }
    }

    void toggleIfPaused(boolean wantPlay) {
        if (wantPlay && isPlaying()) return;
        toggle();
    }

    /** v17.8: the Media3 session (SessionHolder/SessionPlayer) re-reads this service; cover art still loads here. */
    void updateSession() {
        SessionHolder.invalidate();
        try { Track t = current(); if (t != null) loadArt(t); } catch (Throwable ignored) { AppLog.w("PlayerService/updateSession", ignored); }
    }

    void loadArt(Track t) {
        final String key = String.valueOf(t.art);
        if (key.equals(artFor)) return;
        artFor = key; artBmp = null;
        if (t.art == null) return;
        AppExecutors.io().execute(() -> {
            android.graphics.Bitmap b = null;
            try {
                b = ImageLoader.decode(getApplicationContext(), key, 600);
                if (b != null && b.getWidth() > 600) b = android.graphics.Bitmap.createScaledBitmap(b, 600, 600 * b.getHeight() / b.getWidth(), true);
            } catch (Throwable ignored) { AppLog.w("PlayerService/loadArt", ignored); }
            final android.graphics.Bitmap fb = b;
            h.post(() -> { if (key.equals(artFor) && fb != null) { artBmp = fb; changed(); } });
        });
    }

    // ---------- v11.0 streaming survives screen-off ----------
    /** Holds Wi-Fi awake (high-performance) while a stream or online song plays; the CPU is kept awake by setWakeMode. */
    void netLock(boolean on) {
        try {
            if (on) {
                if (wifiLock == null) {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                    if (wm == null) return;
                    wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Armusic:stream");
                    wifiLock.setReferenceCounted(false);
                }
                if (!wifiLock.isHeld()) wifiLock.acquire();
            } else if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        } catch (Throwable e) { AppLog.w(this, "WifiLock", e); }
    }

    /** Is the current player reading from the network (not a local or cached file)? */
    boolean streaming = false;

    // ---------- v11.0 reverb, loudness ----------
    void setupReverb() {
        if (reverb != null) return;
        try {
            reverb = new android.media.audiofx.PresetReverb(0, 0);   // aux effect: lives on the output mix, players send to it
            applyReverbPreset();
        } catch (Throwable e) { rel(reverb); reverb = null; AppLog.w(this, "PresetReverb", e); }
    }

    void applyReverbPreset() {
        if (reverb == null) return;
        int i = AudioFx.reverbPref(this);
        try {
            reverb.setPreset(AudioFx.REVERB_PRESETS[Math.max(0, Math.min(AudioFx.REVERB_PRESETS.length - 1, i))]);
            reverb.setEnabled(i > 0);
        } catch (Throwable e) { AppLog.w(this, "Reverb preset", e); }
    }

    /** Sends [p] into the reverb. With reverb Off it only detaches when [detach] (the user just turned it off). */
    void attachReverb(Xp p, boolean detach) {
        if (p == null) return;
        int i = AudioFx.reverbPref(this);
        if (i <= 0 && !detach) return;
        if (i > 0) setupReverb();
        try {
            if (i > 0 && reverb != null) p.setAux(reverb.getId(), AudioFx.REVERB_SEND);
            else p.setAux(0, 0f);
        } catch (Throwable e) { AppLog.w(this, "Reverb attach", e); }
    }

    public void setReverb(int i) {
        prefs().edit().putInt("reverb", i).apply();
        if (i > 0) setupReverb();
        applyReverbPreset();
        if (isPrepared() || (mp != null && !prepared)) attachReverb(mp, true);
        attachReverb(fadeOut, true);
    }

    /** Gain for the song [p] plays: quieter goes through the player volume, louder through LoudnessEnhancer. */
    void applyGain(Xp p, Track t) {
        // v18.4: ReplayGain tags first, then the measured loudness, with pre-amp and peak protection (Rg).
        // v18.9: never reads the file here; when the tags aren't cached yet they are read in the background and
        // this runs again (if [p] still plays [t]). Until then the gain is cut-only.
        Cue.attachAsync(this, t);   // v25.7: an album in one file gets its songs as chapters
        applyGenreEq(t);            // v25.7
        Rg.Result r = Rg.NONE;
        try { r = Rg.gainFor(this, t, Rg.albumContext(PS.queue(), PS.queue().indexOf(t), PS.shuffle())); } catch (Throwable e) { AppLog.w(this, "Rg.gain", e); }
        float lin = Rg.volume(r.db);
        Mix.setGain(p, lin);
        if (p == mp) {
            normMb = Rg.boostMb(r.db);
            normPeak = r.peak;
            applyBoost();
        }
        if (!r.known) {
            final Xp target = p;
            Rg.prefetch(this, t, () -> h.post(() -> {
                if (target != mp || current() != t) return;   // moved on meanwhile
                float g0 = Mix.gain(target);
                int b0 = Rg.totalBoostMb(prefs().getInt("boost", 0), normMb, normPeak);
                applyGain(target, t);
                if (!Mix.bases.containsKey(target)) return;   // not sounding yet: it simply starts at the new gain
                float g1 = Mix.gain(target);
                int b1 = Rg.totalBoostMb(prefs().getInt("boost", 0), normMb, normPeak);
                rampGain(target, t, g0, g1, b0, b1);   // v19.4: glide to the new gain instead of a step
            }));
        }
    }

    static final int GAIN_RAMP_MS = Mix.GAIN_RAMP_MS;

    void rampGain(final Xp target, final Track t, final float g0, final float g1, final int b0, final int b1) {
        if (Math.abs(g1 - g0) < 0.001f && b0 == b1) { reVol(target); return; }
        final long start = android.os.SystemClock.uptimeMillis();
        h.post(new Runnable() {
            @Override public void run() {
                if (target != mp || current() != t) return;   // moved on: the next song set its own gain
                float f = rampFraction(android.os.SystemClock.uptimeMillis() - start, GAIN_RAMP_MS);
                float g = rampValue(g0, g1, f);
                Mix.setGain(target, g);
                try { reVol(target); } catch (Throwable e) { AppLog.w("PlayerService/rampGain", e); }
                if (boost != null && b0 != b1) {
                    int v = Math.round(rampValue(b0, b1, f));
                    try { boost.setTargetGain(v); boost.setEnabled(v > 0); } catch (Throwable e) { AppLog.w("PlayerService/rampBoost", e); }
                }
                if (f < 1f) h.postDelayed(this, 16);
                else applyBoost();   // land exactly on the computed value
            }
        });
    }

    static float rampFraction(long elapsedMs, int durMs) { return Mix.rampFraction(elapsedMs, durMs); }
    static float rampValue(float a, float b, float f) { return Mix.rampValue(a, b, f); }

    /** v18.9: reads the next queued song's tags ahead of time, so its gain is ready when it starts. */
    void prefetchNextTags() {
        try {
            if (PS.queue().size() < 2 || current() == null) return;
            // v19.4: in shuffle, the song that will really come next (picked now and kept, see plannedShuffle)
            int n = PS.shuffle() ? plannedShuffle() : PS.nextInOrder();
            Rg.prefetch(this, PS.queue().get(n), null);
        } catch (Throwable e) { AppLog.w("PlayerService/prefetchNextTags", e); }
    }

    void applyBoost() {
        if (boost == null) return;
        // v18.9: Volume boost + automatic boost under one ceiling, and the automatic part within the song's peak
        int v = Rg.totalBoostMb(prefs().getInt("boost", 0), normMb, normPeak);
        try { boost.setTargetGain(v); boost.setEnabled(v > 0); } catch (Throwable e) { AppLog.w(this, "LoudnessEnhancer", e); }
    }

    // ---------- audio effects ----------
    SharedPreferences prefs() { return getSharedPreferences("fx", MODE_PRIVATE); }

    /** v22.1: release an audio effect, never throwing. A half-built effect is released too, so it can't leak. */
    static void rel(android.media.audiofx.AudioEffect fx) {
        if (fx == null) return;
        try { fx.release(); } catch (Throwable e) { AppLog.w("PlayerService/release", e); }
    }

    void setupEffects() {
        fx.setup(sessionId);
        try {
            boost = new android.media.audiofx.LoudnessEnhancer(sessionId);
            int g = prefs().getInt("boost", 0);
            boost.setTargetGain(g);
            boost.setEnabled(g > 0);
        } catch (Throwable e) { AppLog.w(this, "LoudnessEnhancer init", e); rel(boost); boost = null; }
        if (AudioFx.reverbPref(this) > 0) setupReverb();
    }

    void eqSync() { fx.sync(); }

    public void setBoost(int v) {
        prefs().edit().putInt("boost", v).apply();
        applyBoost();
    }

    public int getBoostPref() { return prefs().getInt("boost", 0); }

    void applyGenreEq(Track t) { fx.genre(t); }
    public void saveBand(short band, short level) { fx.saveBand(band, level); }
    public void usePreset(short preset) { fx.usePreset(preset); }
    public void setEqEnabled(boolean on) { fx.setEnabled(on); }
    public void setBass(int v) { fx.setBass(v); }
    public void setVirt(int v) { fx.setVirt(v); }

    public int getBassPref() { return prefs().getInt("bass", 0); }
    public int getVirtPref() { return prefs().getInt("virt", 0); }
    public boolean getEqOn() { return prefs().getBoolean("eqOn", true); }

    // ---------- v18.1 Media3 service glue ----------
    /** Media3 asks which session serves a controller or a media-button intent: the one shared session. */
    @Override public MediaLibrarySession onGetSession(androidx.media3.session.MediaSession.ControllerInfo ci) {
        return SessionHolder.get(this);
    }

    /** Media3 would build its own notification here; ours is app-built (showNotification). Only honour "go
     *  foreground now" (a play request from a media button / controller while not in the foreground). */
    @Override public void onUpdateNotification(androidx.media3.session.MediaSession s, boolean startInForegroundRequired) {
        if (!startInForegroundRequired || fg) return;
        try {
            Intent it = new Intent(this, PlayerService.class).putExtra(EXTRA_TOKEN, token(this));   // v19.4: trusted, no action
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(it); else startService(it);
        } catch (Throwable e) { AppLog.w("PlayerService/onUpdateNotification", e); }
        showNotification(true);
    }

    /** Swiping the app away keeps playing (as before v18.1); Media3's default would stop the service. */
    @Override public void onTaskRemoved(Intent rootIntent) {}

    /** True while this service runs in the foreground with the playback notification. */
    boolean fg = false;

    // ---------- playback ----------
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (Intent.ACTION_MEDIA_BUTTON.equals(a)) {
            // v18.1: Bluetooth/car "play" while the app was dead (MediaButtonReceiver started us with
            // startForegroundService). Load the saved song, go foreground at once, then let Media3 deliver the key
            // to the session (SessionPlayer -> play, or onPlaybackResumption when nothing could be loaded).
            if (current() == null) { PS.setQueue(new ArrayList<>()); restore(this); }
            showNotification(true);
            if (current() == null) { stopAll(); return START_NOT_STICKY; }
            try { super.onStartCommand(intent, flags, startId); } catch (Throwable e) { AppLog.w("PlayerService/mediaButton", e); }
            return START_NOT_STICKY;
        }
        if (!acceptStart(a, intent != null && trusted(this, intent))) {
            // v19.0: a control command from another app (no token): do nothing with it.
            // v19.4: the same for every other action, and for no action at all (only media buttons and our own
            // token-carrying intents get through). We may have been started
            // with startForegroundService, so Android still wants startForeground: go foreground, then straight
            // back to the normal state (detached when paused, or stopped when nothing is loaded).
            AppLog.w(this, "PlayerService: ignored \"" + a + "\" from another app", null);
            showNotification(true);
            if (current() == null && !isPlaying()) { stopAll(); return START_NOT_STICKY; }
            showNotification(false);
            return START_NOT_STICKY;
        }
        if (A_ALARM.equals(a)) { RadioAlarm.fire(this); return START_NOT_STICKY; }   // v24.2
        if (a != null && current() == null) { PS.setQueue(new ArrayList<>()); restore(this); }
        showNotification(true);   // started with startForegroundService: must call startForeground
        if (a != null && !A_STOP.equals(a) && current() == null) { stopAll(); return START_NOT_STICKY; }
        runAction(a);
        return START_NOT_STICKY;
    }

    /** v19.4 Pure: may a start intent with action [a] do anything? Media buttons always (Media3 checks them);
     *  everything else, including no action, only with this install's token. */
    static boolean acceptStart(String a, boolean trusted) {
        return Intent.ACTION_MEDIA_BUTTON.equals(a) || trusted;
    }

    /** One control action on this (running) service. Main thread. */
    void runAction(String a) {
        if (A_PLAY.equals(a)) playCurrent();
        else if (A_TOGGLE.equals(a)) toggle();
        else if (A_NEXT.equals(a)) next(true);
        else if (A_PREV.equals(a)) prev();
        else if (A_STOP.equals(a)) stopAll();
    }

    /**
     * v19.4 For senders in this process (the Media3 session: Bluetooth, Auto, lock screen): when the service is
     * running, call it directly instead of going through startForegroundService, which Android 12+ may refuse
     * from the background. A playing service then goes foreground by itself (changed -> showNotification), and
     * Media3 asks for it too (onUpdateNotification). Only when it isn't running is the usual intent sent.
     */
    static void direct(Context c, String action) {
        PlayerService s = inst;
        if (s == null) { send(c, action); return; }
        Runnable r = () -> {
            PlayerService x = inst;
            if (x == null) { send(c, action); return; }
            try {
                if (!A_STOP.equals(action) && current() == null) { PS.setQueue(new ArrayList<>()); restore(x); }
                if (!A_STOP.equals(action) && current() == null) return;   // nothing to play
                x.runAction(action);
            } catch (Throwable e) { AppLog.w("service direct " + action, e); }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) r.run(); else s.h.post(r);
    }

    /** v8.7 Autoplay: MainActivity hands this a few recent songs and appends more he'll like. */
    public static java.util.function.Consumer<List<Track>> autoFeed;
    static boolean feeding;
    static long fedAt;
    void maybeAutoFeed() {
        try {
            if (feeding && System.currentTimeMillis() - fedAt > 120000) feeding = false;
            if (autoFeed == null || feeding || PS.shuffle() || PS.repeatMode() == 1 || PS.queue().isEmpty() || PS.queue().size() > 400) return;
            if (!getSharedPreferences("ui", MODE_PRIVATE).getBoolean("autoplay", true)) return;
            if (PS.index() < PS.queue().size() - 2) return;
            Track t = current();
            if (t == null || t.live || "Podcast".equals(t.source) || "Audiobook".equals(t.source)) return;
            if (System.currentTimeMillis() - fedAt < 60000) return;
            feeding = true; fedAt = System.currentTimeMillis();
            List<Track> recent = new ArrayList<>(PS.queue().subList(Math.max(0, PS.queue().size() - 6), PS.queue().size()));
            autoFeed.accept(recent);
        } catch (Exception e) { feeding = false; }
    }

    void playCurrent() {
        Track t = current();
        if (t == null) return;
        if (t.uri == null) { status = "Can't play this item"; changed(); return; }   // v17.5: was an NPE below
        maybeAutoFeed();
        if (t.live) rememberStation(this, t);
        if (!fadePending) endFade();
        releasePlayer();
        prepared = false;
        abA = -1; abB = -1;
        counted = false; playedMs = 0; cacheAsked = false;
        if (!t.live || !t.uri.equals(Icy.forUri)) Icy.stop();
        if (!t.live && Icy.forUri != null) { Icy.title = null; Icy.forUri = null; }
        status = t.live ? "Connecting..." : "Loading...";
        // v16.2: Media3 ExoPlayer (v12.1 had dropped an earlier ExoPlayer attempt after a crash; see Xp for the
        // main-thread rule that keeps this one safe). Fixed session id, own focus/noisy handling, wake lock.
        mp = newPlayer(); paramsTouched = false;
        mp.setOnPreparedListener(this::onPrepared);
        mp.setOnCompletionListener(this::onCompletion);
        mp.setOnErrorListener(this::onError);
        mp.setOnAdvanceListener(this::onAdvance);
        mp.setOnIcyListener(this::onIcyMeta);
        mp.setOnNextFailedListener(this::onNextFailed);
        armLoadGuard(t);   // v24.4: a song that never finishes opening is retried or skipped, not left spinning
        if (skipIfBroken != t) skipIfBroken = null;
        applyGain(mp, t);
        prefetchNextTags();
        final Xp measuring = mp;
        AudioFx.measure(this, t, () -> h.post(() -> {
            // first play of this song: the measurement just arrived, apply what still makes sense
            if (mp != measuring || !isPrepared() || current() != t) return;
            int sk = AudioFx.skipTo(this, t);
            if (sk > 0 && position() < sk - 300 && position() < 4000) try { mp.seekTo(sk); } catch (Throwable ignored) { AppLog.w("PlayerService/playCurrent", ignored); }
        }));
        if (t.uri.startsWith("deezer:")) {
            final Xp target = mp;
            AppExecutors.io().execute(() -> {
                String url = null;
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://api.deezer.com/track/" + t.uri.substring(7)).openConnection();
                    c.setConnectTimeout(12000); c.setReadTimeout(12000);
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = c.getInputStream()) {   // v17.5: closed on error too
                        byte[] buf = new byte[8192]; int n;
                        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    } finally { c.disconnect(); }
                    url = new org.json.JSONObject(bo.toString("UTF-8")).optString("preview", null);
                } catch (Exception x11) { AppLog.w("playCurrent", x11); }
                final String u = url;
                h.post(() -> {
                    if (mp != target) return; // user moved on
                    if (u == null || u.isEmpty()) { status = "Preview not available"; changed(); return; }
                    startSource(u);
                });
            });
            changed();
            return;
        }
        java.io.File lf = epFile(t);
        if (lf == null || lf.length() <= 10000) lf = OnlineCache.cached(this, t);   // v11.0: played in full before = plays offline
        if (lf != null && OnlineCache.eligible(t)) cacheAsked = true;
        startSource(lf != null && lf.length() > 10000 ? Uri.fromFile(lf).toString() : Net.audiusStream(t.uri));
    }

    /** v11.0: read song titles from a radio station while it plays. */
    /** v18.3 test seam: the one place a player is made (tests return a fake). */
    Xp newPlayer() { return new Xp(this, sessionId); }

    // v23.9: the player itself reads the station's song titles from the stream. The second connection (Icy) used to
    // open right away too, downloading the whole station twice; now it only starts if no title came in-band in 12 s.
    static final long ICY_FALLBACK_MS = 12000;
    volatile String icyInbandFor;
    final Runnable icyLate = () -> {
        Track c = current();
        if (!needIcyFallback(c == null ? null : c.uri, c != null && c.live, isPlaying(), icyInbandFor)) return;
        Icy.start(c.uri, (u, title) -> h.post(() -> { Track cc = current(); if (cc != null && u.equals(cc.uri)) changed(); }));
    };

    static boolean needIcyFallback(String uri, boolean live, boolean playing, String inbandFor) {
        return uri != null && live && playing && !uri.equals(inbandFor);
    }

    void startIcy(Track t) {
        if (t == null || !t.live || t.uri == null) return;
        if (!getSharedPreferences("ui", MODE_PRIVATE).getBoolean("icy", true)) return;
        h.removeCallbacks(icyLate);
        h.postDelayed(icyLate, ICY_FALLBACK_MS);
    }

    /** Where a podcast episode or audiobook chapter is saved for offline listening. */
    public static java.io.File epFile(Track t) {
        if (t == null || !("Podcast".equals(t.source) || "Audiobook".equals(t.source))) return null;
        try {
            java.io.File d = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PODCASTS);
            return new java.io.File(d, epRel(t));
        } catch (Throwable e) { return null; }
    }

    public static String epRel(Track t) {
        return "Armusic/" + MainActivity.safeName(TextUtils.isEmpty(t.album) ? "Podcast" : t.album) + "/" + MainActivity.safeName(t.title) + ".mp3";
    }

    void startSource(String uri) {
        try {
            streaming = uri.startsWith("http");
            netLock(streaming);
            Track cur = current();
            attachReverb(mp, false);
            mp.prepare(uri, cur != null ? cur.path : null);   // http(s) with the Armusic User-Agent, content://, file:// or a plain path; path = format hint (v16.5)
        } catch (Exception e) {
            status = "Can't play this item";
            netLock(false);
            AppLog.w(this, "startSource", e);
        }
        changed();
    }

    boolean requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusReq == null) {
                focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setOnAudioFocusChangeListener(focusListener).build();
            }
            return am.requestAudioFocus(focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
        return am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    // v22.8: reconnect after a dropped connection (see NetRecover)
    Track netTrack;
    int netTries;
    ConnectivityManager.NetworkCallback netCb;
    final Runnable netRetry = new Runnable() { public void run() {
        Track ct = current();
        if (netTrack == null || ct != netTrack) { netTrack = null; netTries = 0; return; }
        if (!NetRecover.online(PlayerService.this)) { h.postDelayed(this, 30000); return; }   // the network callback wakes us sooner
        netTries++;
        if (!ct.live) try { PS.setResumePos(ResumePos.read(PlayerService.this, ct.uri)); } catch (Throwable t) { AppLog.w("reconnect spot", t); }
        playCurrent();
    } };

    // ---------- v24.4: load guard ----------
    static final long LOAD_LOCAL_MS = 20_000L, LOAD_ONLINE_MS = 45_000L;
    int loadStuckTries;
    Track loadStuckFor;

    /** Pure: how long a song may stay "Loading..."/"Connecting..." before we act. */
    static long loadLimitMs(boolean live, String uri) {
        boolean net = uri != null && (uri.startsWith("http://") || uri.startsWith("https://"));
        return live || net ? LOAD_ONLINE_MS : LOAD_LOCAL_MS;
    }

    /** Pure: what to do with a stuck load. 0 = nothing, 1 = open it again, 2 = go to the next song. */
    static int loadStuckAction(boolean net, int triesSoFar, boolean online) {
        if (!net) return 2;                 // a local file that hangs is broken: skip it
        if (!online) return 0;              // the reconnect logic waits for the network
        return triesSoFar < 2 ? 1 : 2;
    }

    void armLoadGuard(final Track t) {
        final Xp guarded = mp;
        if (t != loadStuckFor) { loadStuckFor = t; loadStuckTries = 0; }
        h.postDelayed(() -> {
            if (mp != guarded || prepared || current() != t || !loadingNow()) return;
            boolean net = t.live || (t.uri != null && t.uri.startsWith("http"));
            int act = loadStuckAction(net, loadStuckTries, NetRecover.online(this));
            AppLog.i(this, "load stuck (" + act + "): " + t.title);
            if (act == 1) { loadStuckTries++; playCurrent(); }
            else if (act == 2) {
                loadStuckTries = 0;
                int i = PS.index();
                if (i >= 0 && i + 1 < PS.queue().size()) next(false);
                else { releasePlayer(); status = "This one won't open, try another"; changed(); showNotification(); }
            }
        }, loadLimitMs(t.live, t.uri));
    }

    void watchNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(@androidx.annotation.NonNull android.net.Network n) {
                    h.post(() -> { if (netTrack != null && current() == netTrack && !prepared) { h.removeCallbacks(netRetry); h.postDelayed(netRetry, 700); } });
                }
            };
            cm.registerDefaultNetworkCallback(netCb);
        } catch (Throwable t) { AppLog.w("watchNetwork", t); netCb = null; }
    }

    void onPrepared(Xp p) {
        if (p != mp) return;
        if (netTrack != null) { AppLog.i(this, "reconnected after " + netTries + " tries"); netTrack = null; netTries = 0; }
        try { Track pt = current(); if (pt != null && pt.live) DeadStations.forget(pt.uri); } catch (Throwable t) { AppLog.w("DeadStations.forget", t); }   // v23.3: it plays again
        prepared = true;
        skipIfBroken = null;
        status = "";
        requestFocus();
        if (fadePending && fadeOut != null) { setVol(p, 0f); fadeStart = System.currentTimeMillis(); }
        else setVol(p, 1f);
        fadePending = false;
        Track pt = current();
        boolean spoken = pt != null && ("Podcast".equals(pt.source) || "Audiobook".equals(pt.source));
        podUri = spoken ? pt.uri : null;
        if (pt != null && !pt.live) {
            float want = getSharedPreferences("ui", MODE_PRIVATE).getFloat(spoken ? "spSpeed" : "muSpeed", -1f);
            if (want > 0) speed = want;
            float own = PodSettings.speed(this, PodSettings.key(pt));   // v24.2: this podcast's own speed
            if (own > 0) speed = own;
        }
        outroDone = null;
        if (spoken) {
            SharedPreferences up = getSharedPreferences("ui", MODE_PRIVATE);
            List<Track> rs = tracksFromJson(up.getString("recentSpoken", "[]"));
            for (int k = rs.size() - 1; k >= 0; k--) if (rs.get(k).uri.equals(pt.uri)) rs.remove(k);
            rs.add(0, pt);
            while (rs.size() > 12) rs.remove(rs.size() - 1);
            up.edit().putString("recentSpoken", tracksToJson(rs).toString()).apply();
            getSharedPreferences("played", MODE_PRIVATE).edit().remove(pt.uri).apply();
        }
        if (pt != null && "Audiobook".equals(pt.source) && pt.album != null)
            getSharedPreferences("bookch", MODE_PRIVATE).edit().putString(pt.album, pt.uri).apply();
        if (PS.resumePos() <= 0 && spoken) {
            int sp = getSharedPreferences("podpos", MODE_PRIVATE).getInt(pt.uri, 0);
            if (sp > 0 && (p.getDuration() <= 0 || sp < p.getDuration() - 30000)) PS.setResumePos(sp);
        }
        if (PS.resumePos() <= 0 && spoken) PS.setResumePos(PodSettings.introStart(PodSettings.introSec(this, PodSettings.key(pt)), p.getDuration()));   // v24.2 skip intro
        if (PS.resumePos() <= 0 && !spoken) PS.setResumePos(LongResume.longPos(this, pt, p.getDuration()));   // v12 long tracks resume
        fx.outputChanged(current());   // v25.8: the genre curve follows the new output's bands
        if (PS.resumePos() <= 0 && !spoken) PS.setResumePos(AudioFx.skipTo(this, pt));   // v11.0 skip a silent intro
        if (pt != null && pt.live && streaming) startIcy(pt);
        if (PS.resumePos() > 0) { try { p.seekTo(PS.resumePos()); } catch (Exception x11) { AppLog.w("onPrepared", x11); } PS.setResumePos(0); }
        p.start();
        applySpeed();
        changed();
        saveState();
        h.postDelayed(this::prepareGaplessNext, 1500);
    }

    /** The song that just finished, before the player moved on. */
    void finishedSong(Track done) {
        if (!cacheAsked && streaming && OnlineCache.eligible(done)) { cacheAsked = true; OnlineCache.save(this, done); }
        if (podUri != null) {
            getSharedPreferences("podpos", MODE_PRIVATE).edit().remove(podUri).apply();
            getSharedPreferences("played", MODE_PRIVATE).edit().putBoolean(podUri, true).apply();
            podUri = null;
        }
    }

    /** Gapless: the queued song took over inside the same player (replaces MediaPlayer.setNextMediaPlayer). */
    void onAdvance(Xp p) {
        if (p != mp) return;
        Track done = current();
        finishedSong(done);
        boolean valid = nextTrack != null && nextIndex >= 0 && nextIndex < PS.queue().size() && PS.queue().get(nextIndex) == nextTrack;
        int skip = nextSkip;
        boolean wasOnline = nextOnline;
        if (valid && !sleepEndOfSong) {
            PS.setIndex(nextIndex);
            nextTrack = null; nextIndex = -1; nextReady = false; nextSkip = 0; nextOnline = false;
            prepared = true; status = ""; streaming = wasOnline; netLock(wasOnline);   // v22.9: keep Wi-Fi awake for a streamed song
            counted = false; playedMs = 0; PS.setResumePos(0); abA = -1; abB = -1; cacheAsked = false;
            if (skip > 0) try { mp.seekTo(skip); } catch (Throwable ignored) { AppLog.w("PlayerService/onAdvance", ignored); }
            applyGain(mp, current());
            prefetchNextTags();
            try { setVol(mp, 1f); } catch (Throwable ignored) { AppLog.w("PlayerService/onAdvance#2", ignored); }
            applySpeed();
            changed();
            saveState();
            h.postDelayed(this::prepareGaplessNext, 1500);
            maybeAutoFeed();
            return;
        }
        // The player rolled on although the song should not follow (sleep "end of song" set at the last moment,
        // or the queue changed): behave as if the song had simply ended.
        cancelNext();
        if (sleepEndOfSong) {
            sleepEndOfSong = false;
            PS.setResumePos(0);
            if (valid) PS.setIndex(nextIndex); else advanceIndex();
            releasePlayer();
            saveState();
            status = "";
            changed();
            return;
        }
        if (PS.repeatMode() == 1) { PS.setResumePos(0); playCurrent(); return; }
        next(false);
    }

    /** v24.2: the podcast that's playing reached its outro: move on as if it ended. */
    String outroDone;
    void outroTick() {
        if (podUri == null || !isPlaying() || podUri.equals(outroDone)) return;
        Track t = current();
        int sec = PodSettings.outroSec(this, PodSettings.key(t));
        if (sec <= 0 || !PodSettings.inOutro(sec, position(), duration())) return;
        outroDone = podUri;
        onCompletion(mp);
    }

    /** v24.2: the per-podcast speed changed while its episode plays. */
    void podSpeedNow() {
        Track t = current();
        float own = PodSettings.speed(this, PodSettings.key(t));
        speed = own > 0 ? own : getSharedPreferences("ui", MODE_PRIVATE).getFloat("spSpeed", 1f);
        applySpeed();
        changed();
    }

    void onCompletion(Xp p) {
        if (p != mp) return; // a player that is no longer current (crossfade/fade-out) is handled by its own listener
        Track done = current();
        finishedSong(done);
        Track t = current();
        if (t != null && t.live) { status = "Stream ended"; netLock(false); Icy.stop(); changed(); return; }
        if (sleepEndOfSong) {
            sleepEndOfSong = false;
            PS.setResumePos(0);
            advanceIndex();
            releasePlayer();
            saveState();
            status = "";
            changed();
            return;
        }
        if (PS.repeatMode() == 1) { p.seekTo(0); p.start(); return; }
        next(false);
    }

    /**
     * v16.5 (gapless): the queued next song could not be played. Like before ExoPlayer: move past it without an
     * error. It gets one normal try (so the MediaPlayer fallback can still rescue it); if that fails too, the
     * song after it plays (see onError). Only one song is skipped this way, so a run of broken songs stops normally.
     */
    Track skipIfBroken;

    void onNextFailed(Xp p) {
        if (p != mp) return;
        Track done = current();
        finishedSong(done);
        boolean valid = nextTrack != null && nextIndex >= 0 && nextIndex < PS.queue().size() && PS.queue().get(nextIndex) == nextTrack;
        int ni = nextIndex;
        cancelNext();
        PS.setResumePos(0);
        if (valid) PS.setIndex(ni); else advanceIndex();
        if (sleepEndOfSong) {   // "stop after this song": stop on the next song, as onAdvance does
            sleepEndOfSong = false;
            releasePlayer();
            saveState();
            status = "";
            changed();
            return;
        }
        skipIfBroken = current();
        playCurrent();
    }

    void onError(Xp p, androidx.media3.common.PlaybackException e) {
        if (p != mp) return;   // a fading-out player failing is handled by its own listener
        Track ct = current();
        if (ct != null && ct == skipIfBroken) {   // v16.5: the broken gapless next failed its normal try too: skip it
            skipIfBroken = null;
            prepared = false;
            fadePending = false;
            AppLog.w("Skipped a song that can't be played", e);
            h.post(() -> { if (mp == p && current() == ct) next(false); });
            return;
        }
        try { if (prepared) saveState(); } catch (Throwable ignored) { L.d("PlayerService/onError", ignored); }   // v16.1: keep the spot for the rebuild
        prepared = false;
        fadePending = false;
        // v22.8: the connection dropped on radio or an online song: come back by ourselves instead of stopping
        final boolean online = NetRecover.online(this);
        if (ct != null && !NetRecover.stationGone(e.errorCode, ct.live, online)
                && NetRecover.retryable(e.errorCode, ct.uri, ct.live, ct == netTrack ? netTries : 0, online)) {
            if (ct != netTrack) { netTrack = ct; netTries = 0; }
            h.removeCallbacks(netRetry);
            h.postDelayed(netRetry, NetRecover.delayMs(netTries));
            AppLog.i(this, "reconnect try " + (netTries + 1) + " in " + NetRecover.delayMs(netTries) + " ms");
            status = "Connection lost, reconnecting…";
            changed();
            return;
        }
        netTrack = null; netTries = 0;
        // v23.3: a station that is down while the phone is online: hide it for a day and go to the next station
        if (ct != null && ct.live && online && ct.uri != null && (ct.uri.startsWith("http://") || ct.uri.startsWith("https://"))) {
            DeadStations.mark(this, ct.uri);
            AppLog.i(this, "station not responding: " + ct.title);
            status = "Station not responding";
            changed();
            int i = PS.index();
            if (i >= 0 && i + 1 < PS.queue().size() && PS.queue().get(i + 1).live)
                h.postDelayed(() -> { if (current() == ct && !prepared) next(false); }, 1500);
            return;
        }
        status = "Playback failed, try the next one";
        changed();
    }

    /** v16.2: song titles a radio station sends inside the stream itself (ExoPlayer reads ICY metadata in-band). */
    void onIcyMeta(Xp p, String raw) {
        if (p != mp) return;
        Track t = current();
        if (t == null || !t.live || t.uri == null) return;
        if (!getSharedPreferences("ui", MODE_PRIVATE).getBoolean("icy", true)) return;
        if (!t.uri.equals(icyInbandFor)) { icyInbandFor = t.uri; Icy.stopIf(t.uri); }   // v23.9: in-band works; drop the second connection
        String s = raw == null ? "" : raw.trim();
        if (s.equals("-") || s.length() < 2) s = "";   // same rule as Icy.parse: ids/ads are not songs
        if (s.equals(Icy.title) && t.uri.equals(Icy.forUri)) return;
        Icy.forUri = t.uri; Icy.title = s;
        changed();
    }

    public boolean isPlaying() {
        try { return mp != null && prepared && mp.isPlaying(); } catch (Exception e) { return false; }
    }

    public boolean isPrepared() { return mp != null && prepared; }

    public int position() { try { return isPrepared() ? mp.getCurrentPosition() : 0; } catch (Exception e) { return 0; } }
    public int duration() { try { return isPrepared() ? mp.getDuration() : 0; } catch (Exception e) { return 0; } }
    public void seekTo(int ms) { if (isPrepared()) { mp.seekTo(ms); updateSession(); } }

    public void applySpeed() {
        Track t = current();
        if (!isPlaying() || t == null || t.live) return;
        boolean spoken = "Podcast".equals(t.source) || "Audiobook".equals(t.source);
        float pt = spoken ? 1f : getSharedPreferences("ui", MODE_PRIVATE).getFloat("pitch", 1f);
        pitch = pt;
        // v7.3: at normal speed and pitch, don't touch PlaybackParams: that routes audio through the
        // time-stretcher, which makes music warble or crackle on many phones.
        boolean normal = Math.abs(speed - 1f) < 0.001f && Math.abs(pt - 1f) < 0.001f;
        if (normal && !paramsTouched) return;
        try { mp.setSpeedPitch(speed, pt); paramsTouched = !normal; } catch (Throwable ignored) { AppLog.w("PlayerService/applySpeed", ignored); }
    }

    public void pause() { h.removeCallbacks(netRetry); netTrack = null; endFade(); if (isPlaying()) mp.pause(); netLock(false); Icy.stop(); saveState(); changed(); }

    public void toggle() {
        focusPaused = false;
        if (mp == null) { playCurrent(); return; }
        if (!prepared) {   // v16.1: the player died (e.g. during a call); rebuild it at the saved spot
            try { Track ct = current(); if (ct != null && !ct.live) PS.setResumePos(ResumePos.read(this, ct.uri)); } catch (Throwable ignored) { L.d("PlayerService/toggle", ignored); }
            playCurrent(); return;
        }
        if (current() == null) return;
        if (ramping) return;
        boolean smooth = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("smoothPause", true) && !current().live && fadeOut == null && !sleepDucked;
        if (mp.isPlaying()) {
            endFade();
            if (smooth) { ramp(false); return; }
            mp.pause(); netLock(false); Icy.stop(); saveState();
        } else {
            requestFocus();
            if (streaming) netLock(true);
            Track ct = current();
            if (ct != null && ct.live && streaming) startIcy(ct);
            if (smooth) setVol(mp, 0f);
            mp.start(); applySpeed();
            if (smooth) ramp(true);
        }
        changed();
    }

    boolean ramping = false;

    void ramp(boolean up) {
        ramping = true;
        final long start = System.currentTimeMillis();
        final int dur = up ? 400 : 300;
        final Xp p = mp;
        h.post(new Runnable() {
            @Override public void run() {
                if (p != mp) { ramping = false; return; }
                float f = Math.min(1f, (System.currentTimeMillis() - start) / (float) dur);
                try { setVol(p, up ? f : 1f - f); } catch (Exception ignored) { AppLog.w("PlayerService/run#5", ignored); }
                if (f < 1f) { h.postDelayed(this, 16); return; }
                ramping = false;
                if (!up) {
                    try { if (p.isPlaying()) p.pause(); setVol(p, 1f); } catch (Exception ignored) { AppLog.w("PlayerService/run#6", ignored); }
                    netLock(false); Icy.stop();
                    saveState(); changed();
                }
            }
        });
    }

    public void next(boolean user) {
        if (PS.queue().isEmpty()) return;
        if (user) try { Taste.countSkip(this, current(), position(), duration()); if (!counted) Learn.onSkip(this, current(), position()); } catch (Exception x11) { AppLog.w("next", x11); }
        PS.setResumePos(0);
        advanceIndex();
        playCurrent();
    }

    public void prev() {
        if (PS.queue().isEmpty()) return;
        if (position() > 3000 && !(current() != null && current().live)) { seekTo(0); return; }
        PS.setResumePos(0);
        PS.setIndex(PS.previous());
        playCurrent();
    }

    /** cycles A-B: none -> A set -> A-B loop -> none */
    public int cycleAB() {
        if (current() == null || current().live) return 0;
        int[] r = abStep(abA, abB, position());
        abA = r[0]; abB = r[1];
        if (r[3] >= 0) seekTo(r[3]);
        return r[2];
    }

    /** v16.6 (same logic as cycleAB, pure for tests): {new A, new B, state 0 off / 1 A set / 2 looping, seek target or -1}.
     *  A loop shorter than half a second is not made; the press clears A instead. */
    static int[] abStep(int a, int b, int pos) {
        if (a < 0) return new int[]{pos, -1, 1, -1};
        if (b < 0) {
            if (pos <= a + 500) return new int[]{-1, -1, 0, -1};
            return new int[]{a, pos, 2, a};
        }
        return new int[]{-1, -1, 0, -1};
    }

    /** True when the A-B loop should jump back to A. */
    static boolean abLoopDue(int a, int b, int pos) { return a >= 0 && b > a && pos >= b; }

    /** True when a crossfade of xms should start now: the song is long enough (over twice the fade) and within xms of its end. */
    static boolean xfadeDue(int dur, int pos, int xms) { return Crossfade.due(dur, pos, xms); }

    void stopAll() {
        Icy.stop();
        still.stop();
        saveState();
        endFade();
        releasePlayer();
        status = "";
        stopForeground(STOP_FOREGROUND_REMOVE);
        fg = false;
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NID); } catch (Throwable e) { AppLog.w("PlayerService/stopAll", e); }
        stopSelf();
        PS.setIndex(-1);
        PlayerWidget.push(this, null, false, null);
        if (listener != null) listener.onPlayerChanged();
    }

    /** Podcasts remember where you stopped in each episode. */
    String podUri = null; // the podcast episode the current player holds

    void savePodPos() {
        if (podUri == null || !isPrepared()) return;
        final String uri = podUri;
        try {
            int pos = mp.getCurrentPosition(), dur = mp.getDuration();
            android.content.SharedPreferences sp = getSharedPreferences("podpos", MODE_PRIVATE);
            if (pos < 15000 || (dur > 0 && pos > dur - 30000)) sp.edit().remove(uri).apply();
            else sp.edit().putInt(uri, pos).apply();
        } catch (Throwable ignored) { AppLog.w("PlayerService/savePodPos", ignored); }
    }

    void releasePlayer() {
        savePodPos();
        podUri = null;
        cancelNext();
        if (mp != null) { try { mp.release(); } catch (Exception ignored) { AppLog.w("PlayerService/releasePlayer", ignored); } mp = null; }
        prepared = false;
        netLock(false);
    }

    void changed() {
        updateShake();
        showNotification();
        Track wt = current();
        PlayerWidget.push(this, wt, isPlaying(), (wt != null && artBmp != null && String.valueOf(wt.art).equals(artFor)) ? artBmp : null);
        if (listener != null) listener.onPlayerChanged();
    }

    PendingIntent pi(String action, int code) {
        Intent it = control(this, action);   // v19.0: with the token
        return PendingIntent.getService(this, code, it, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    void showNotification() { showNotification(false); }

    /** @param forceFg call startForeground even when paused (onStartCommand contract, Media3 play request). */
    void showNotification(boolean forceFg) {
        updateSession();
        Track t = current();
        boolean playing = isPlaying();
        Notification n = PlayerNotification.build(this, t, playing);   // v24.3: built in PlayerNotification
        // v18.1: paused = leave the foreground but keep (detach) the notification, so Android may reclaim the
        // service; playing (or loading, fading, call-paused, Focus break) = foreground as before.
        if (!forceFg && !keepForeground(playing, loadingNow(), fadeOut != null || ramping, focusPaused, Pomodoro.running && Pomodoro.pauseMusic)) {
            if (fg) { try { stopForeground(STOP_FOREGROUND_DETACH); } catch (Throwable e) { AppLog.w("PlayerService/detach", e); } fg = false; }
            if (t != null) try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n); } catch (Throwable e) { AppLog.w("PlayerService/notify", e); }
            scheduleIdleStop();
            return;
        }
        cancelIdleStop();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NID, n);
            fg = true;
        } catch (Throwable e) {   // v16.1: Android can refuse while the app is in the background (a call on screen)
            AppLog.w("startForeground", e);
            try { ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n); } catch (Throwable ignored) { L.d("PlayerService/showNotification", ignored); }
        }
    }

    // ---------- v18.1 pause: leave the foreground, stop after 10 minutes (v26.8: the timer lives in Idle) ----------
    static final long IDLE_STOP_MS = Idle.STOP_MS;
    final Idle idle = new Idle(this);

    /** Pure: should the service stay in the foreground? */
    static boolean keepForeground(boolean playing, boolean loading, boolean fading, boolean focusPaused, boolean pomodoroPausesMusic) {
        return Idle.keepForeground(playing, loading, fading, focusPaused, pomodoroPausesMusic);
    }

    /** Pure: stop the paused service now? */
    static boolean idleStopDue(long pausedSince, long now, boolean foreground, boolean sleepTimerSet, boolean focusRunning) {
        return Idle.due(pausedSince, now, foreground, sleepTimerSet, focusRunning);
    }

    /** A song is being opened (Loading.../Connecting...), not a failed one. */
    boolean loadingNow() {
        return mp != null && !prepared && current() != null && (status.startsWith("Loading") || status.startsWith("Connecting"));
    }

    void scheduleIdleStop() { idle.schedule(); }
    void cancelIdleStop() { idle.cancel(); }

    /** Paused 10 minutes: save queue/song/position, free the player and stop. The detached notification stays;
     *  its buttons, the lock screen and Bluetooth start the service again at the saved spot. */
    void stopIdle() {
        Track ct = current();
        try { if (ct != null && !ct.live && isPrepared()) PS.setResumePos(position()); } catch (Throwable e) { AppLog.w("PlayerService/stopIdle", e); }
        saveState();
        endFade();
        releasePlayer();
        Icy.stop(); still.stop();
        cancelIdleStop();
        stopSelf();
    }

    @Override public void onDestroy() {
        Store.flush();
        try { if (netCb != null) ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb); } catch (Throwable t) { AppLog.w("unwatch network", t); }
        h.removeCallbacksAndMessages(null);
        endFade();
        releasePlayer();
        try { unregisterReceiver(noisy); } catch (Exception x11) { AppLog.w("onDestroy", x11); }
        hands.stop();
        if (Build.VERSION.SDK_INT >= 26 && focusReq != null) am.abandonAudioFocusRequest(focusReq);
        // v22.1: each effect is released on its own, so one failing release no longer leaks the others
        fx.release(); rel(reverb); rel(boost);
        reverb = null;
        netLock(false); Icy.stop(); still.stop();
        inst = null;
        fg = false;
        try { if (SessionHolder.session != null && isSessionAdded(SessionHolder.session)) removeSession(SessionHolder.session); } catch (Throwable e) { AppLog.w("PlayerService/onDestroy#5", e); }
        SessionHolder.invalidate();   // v17.8: session shows stopped (idle); play from a headset/Auto restarts like before
        super.onDestroy();
    }
}
