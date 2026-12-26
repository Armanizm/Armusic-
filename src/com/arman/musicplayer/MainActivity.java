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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class MainActivity extends Activity implements PlayerService.Listener {

    // ---------- v16.3 (phase 3): feature areas live in these same-package helpers; MainActivity keeps the shared
    // state, lifecycle, navigation and the small UI kit. Declared first so they exist before any other initializer.
    // v20.2 "Structure": the view kit + main handler and the library state are their own holders; helpers keep
    // direct references to them (kit, lib) instead of reaching through ma. Declared before every helper.
    final UiKit kit = new UiKit(this);
    final LibraryState lib = new LibraryState();
    final ArtTint artTint = new ArtTint(this);
    final ArtistPages artistPages = new ArtistPages(this);
    final BackupIo backupIo = new BackupIo(this);
    final BrowseFeed browseFeed = new BrowseFeed(this);
    final DiscoverScreen discoverScreen = new DiscoverScreen(this);
    final DriveMode driveMode = new DriveMode(this);
    final EqScreen eqScreen = new EqScreen(this);
    Eq10Screen eq10;   // v18.6 app 10-band EQ screen, built on first open
    final FocusScreen focusScreen = new FocusScreen(this);
    final IdentifyScreen identifyScreen = new IdentifyScreen(this);
    final LibraryLoader libraryLoader = new LibraryLoader(this);
    final LibraryScreen libraryScreen = new LibraryScreen(this);
    final LibraryWatch libraryWatch = new LibraryWatch(this);   // v20.0 auto-rescan when music changes
    final FirstRun firstRun = new FirstRun(this);              // v20.0 first-run guide
    final MultiSelect multiSelect = new MultiSelect(this);     // v20.1 multi-select in song lists
    final SmartLists smartLists = new SmartLists(this);        // v20.1 rule-based smart playlists
    final LyricsScreen lyricsScreen = new LyricsScreen(this);
    final MiniPlayer miniPlayer = new MiniPlayer(this);
    final NowPlayingUi nowPlayingUi = new NowPlayingUi(this);
    final OnlineScreen onlineScreen = new OnlineScreen(this);
    final OnlineSources onlineSources = new OnlineSources(this);
    final PageKit pageKit = new PageKit(this);
    final PickerDialogs pickerDialogs = new PickerDialogs(this);
    final PodcastUi podcastUi = new PodcastUi(this);   // v24.2
    final RadioUi radioUi = new RadioUi(this);
    final PlaylistOps playlistOps = new PlaylistOps(this);
    final QueueScreen queueScreen = new QueueScreen(this);
    final SearchScreen searchScreen = new SearchScreen(this);
    final SettingsScreen settingsScreen = new SettingsScreen(this);
    final SmartMixes smartMixes = new SmartMixes(this);
    final SpokenScreen spokenScreen = new SpokenScreen(this);
    final StatsScreen statsScreen = new StatsScreen(this);
    final TagEditor tagEditor = new TagEditor(this);
    final TasteProfileScreen tasteProfileScreen = new TasteProfileScreen(this);
    final TrackMenu trackMenu = new TrackMenu(this);
    final Navigation navigation = new Navigation(this);
    final ThemeController themeController = new ThemeController(this);
    final PlayerUiSync playerUiSync = new PlayerUiSync(this);
    final Permissions permissions = new Permissions(this);
    final ActivityResults activityResults = new ActivityResults(this);
    final IntentRouter intentRouter = new IntentRouter(this);
    final OfflineSync offlineSyncer = new OfflineSync(this);
    final DialogStyle dialogStyle = new DialogStyle(this);

    // ---------- palette (Frolomuse-inspired dark theme) ----------
    static int BG = 0xFF0D0D10, CARD = 0xFF19191E, CARD2 = 0xFF24242B,
            ACCENT = 0xFFFF4F6D, ACCENT2 = 0xFFFFA24C, TXT = 0xFFFFFFFF, SUB = 0xFF9A9AA8, ON_ACC = 0xFFFFFFFF;
    static boolean LIGHT = false;

    // ---------- v17.9: moved to ThemeController.java; thin delegates keep every caller unchanged
    static final Object[][] THEMES = ThemeController.THEMES;
    static void applyTheme(int i, Context c) { ThemeController.applyTheme(i, c); }
    void wallpaperCheck() { themeController.wallpaperCheck(); }
    /** v17.4: index of the Wallpaper (Material You) theme in THEMES. */
    static final int WALLPAPER = 9;
    /** v17.4: destructive actions (delete / remove / reset): a darker red on light pages so it keeps 4.5:1. */
    static int DANGER = 0xFFFF5A5F;
    /** v17.4: colour stamp of the wallpaper palette applied at start, so a wallpaper or dark-mode change is noticed. */
    static int wallpaperStamp = 0;
    static boolean EMBER = false;

    static void applyTheme(int i) { applyTheme(i, null); }

    static final String[][] GENRES = {
            {"★ Saved", "@saved"}, {"Recent", "@recent"}, {"Ambient", "ambient"}, {"Meditation", "meditation"}, {"Psytrance", "psytrance"},
                    {"Chillout", "chillout"},
            {"Space", "space"}, {"Drone", "drone"}, {"Downtempo", "downtempo"}, {"New Age", "new age"}, {"Iranian", "persian"}, {"Pop",
                    "pop"}, {"Rock", "rock"}, {"Hip Hop", "hip hop"}, {"Jazz", "jazz"},
            {"Classical", "classical"}, {"Electronic", "electronic"}, {"Lo-Fi", "lofi"},
            {"Persian", "persian"}, {"Blues", "blues"}, {"Metal", "metal"},
            {"R&B", "rnb"}, {"Soul", "soul"}, {"Reggae", "reggae"}, {"Country", "country"},
            {"Dance", "dance"}, {"Folk", "folk"}, {"Arabic", "arabic"}, {"Turkish", "turkish"}
    };

    final Handler ui = kit.ui;   // v20.2: the same Handler object the helpers use as kit.ui
    final Random rnd = new Random();
    SharedPreferences prefs;

    // structure
    FrameLayout rootFrame, content;
    LinearLayout mainCol;   // v15.6
    View libraryView, onlineView, eqView, queueView, nowPlaying, eqOverlay, lyricsView;
    TextView headerTitle;
    LinearLayout appHeader;   // v16.8: compact on a short landscape screen
    ImageView headerGear;
    LinearLayout navLibrary, navOnline, navQueue;
    ListView queueList;
    QueueAdapter queueAdapter;
    TextView queueInfo;
    LinearLayout queueEmpty;   // v17.1
    int currentTab = 0;

    // library
    // v20.2: allLocal, localSnap, albums, artists, folders, playlists and favs live in LibraryState (field lib)
    final List<PlayerService.Track> shownSongs = new ArrayList<>();
    final List<Album> shownAlbums = new ArrayList<>(), shownArtists = new ArrayList<>(), shownFolders = new ArrayList<>(),
            shownPlaylists = new ArrayList<>();
    ListView foldersList, playlistsList;
    LinearLayout playlistsPane;
    ArtistAdapter foldersAdapter, playlistsAdapter;
    Album currentDetail;
    ImageView detailMore;
    final List<PlayerService.Track> detailTracks = new ArrayList<>();
    int libTab = 0;
    TextView[] libTabs = new TextView[6];
    ListView favList;
    TrackAdapter favAdapter;
    final List<PlayerService.Track> shownFavs = new ArrayList<>();
    int sortMode = 0;
    boolean sortReverse = false;
    static final String[] SORTS = {"Title", "Artist", "Album", "Date added", "Duration", "Year"};
    View settingsView;
    LinearLayout onlineDetail;
    TextView onlineDetailTitle;
    final List<PlayerService.Track> onlineTracks = new ArrayList<>();
    TrackAdapter onlineTracksAdapter;
    ImageView npFav, npDl;
    TextView npLyrics, npSpeed;
    EditText librarySearch;
    ListView songsList, artistsList, detailList;
    GridView albumsGrid;
    LinearLayout detailBox;
    TextView detailTitle;
    LinearLayout libraryEmpty;   // v17.1: shared empty state (PageKit.emptyState)
    TrackAdapter songsAdapter, detailAdapter;
    AlbumGridAdapter albumsAdapter;
    ArtistAdapter artistsAdapter;

    // online
    String currentGenre = null;
    TextView onlineStatus;
    EditText genreInput;
    ListView stationsList;
    GridView onlineGrid;
    final List<PlayerService.Track> stations = new ArrayList<>();
    final List<Album> onlineAlbums = new ArrayList<>();
    TrackAdapter stationsAdapter;
    AlbumGridAdapter onlineAlbumsAdapter;

    // eq
    LinearLayout eqBody;

    // v15.0: nav island, drag-up sheet, karaoke lyrics
    NavIsland.Dock dock;
    PlayerSheet.Sheet sheet;
    float npDragScale = 1f;
    long lyrTouchAt, kSampleAt, kSamplePos, kShown;
    boolean karaokeRunning, kPlaying;
    android.animation.ValueAnimator lyrScrollAnim;

    // mini player
    LinearLayout mini;
    ImageView miniArt, miniPlay;
    TextView miniTitle, miniSub;
    EqBars miniEq;
    Boolean npLastPlaying;
    LinearLayout miniText;
    String miniLastUri;
    Boolean miniLastPlaying;
    int miniDir = 1;
    android.animation.ObjectAnimator miniPulse;
    View miniProgress;
    FrameLayout miniProgressTrack;

    // now playing
    ImageView npArt, npPlay, npShuffle, npRepeat;
    VisualizerView npVis;
    TextView npTitle, npSub, npCur, npTot, npAB, npSleep, npVisName, npIcy;
    WaveSeekBar npSeek;
    LinearLayout visChips;
    final List<TextView> visPills = new ArrayList<>();
    VisualizerView bgVis;
    boolean resumedNow;
    int visMode = 1; // index into VIS options (0 = Artwork)
    static final String[] VIS = {"Artwork", "Spectrum", "Mirror", "Wave", "Circle", "Pulse", "Kaleidoscope", "Fractal", "Tunnel", "Plasma",
            "Mandala", "Prism", "Bloom", "Spirograph", "Hyperspace", "Vortex", "Neon rings", "Ribbons", "Breathe"};

    static class Album {
        String key, name, artist, art;
        int year;           // v20.0 albums: most common year (0 unknown)
        String genre = "";  // v20.0 albums: most common genre
        String sk, skOf, nName, nNameOf, nSub, nSubOf;   // v20.4 cached sort key / normalized name and sub (with the text they came from)
        final List<PlayerService.Track> tracks = new ArrayList<>();
    }

    // ---------- helpers (v20.2: the code lives in UiKit; these delegates keep MainActivity's own calls short)
    int dp(float v) { return kit.dp(v); }
    GradientDrawable round(int color, float radius) { return kit.round(color, radius); }
    GradientDrawable gradient(float radius) { return kit.gradient(radius); }
    TextView text(String s, float sp, int color, boolean bold) { return kit.text(s, sp, color, bold); }
    TextView pill(String s, boolean active) { return kit.pill(s, active); }
    void setPill(TextView t, boolean active) { kit.setPill(t, active); }
    ImageView icon(int res, int sizeDp, int tint) { return kit.icon(res, sizeDp, tint); }
    ImageView art(float radius) { return kit.art(radius); }
    EditText input(String hint) { return kit.input(hint); }
    LinearLayout.LayoutParams lp(int w, int h, float weight) { return kit.lp(w, h, weight); }
    static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    TextView snack;
    boolean trPending;
    /** v22.7: Persian pass over what's on screen. It used to walk every view, hidden ones too, many times a second
     *  while a list scrolled (the S21 FE lag); now it waits for the scroll to stop and skips hidden screens. */
    final Runnable trPass = new Runnable() { public void run() {
        if (AuroraView.listMoving) { ui.postDelayed(this, 150); return; }
        trPending = false;
        try { Tr.visibleTree(rootFrame); } catch (Throwable t) { AppLog.w("Tr pass", t); }
    } };
    final Runnable snackHide = () -> {
        if (snack == null) return;
        final TextView sn = snack;
        sn.animate().alpha(0f).translationY(dp(20)).setDuration(200).withEndAction(() -> {
                if (sn.getParent() != null) ((ViewGroup) sn.getParent()).removeView(sn); }).start();
        snack = null;
    };

    static void toastStatic(Context c, String s) {
        try { Toast.makeText(c, Tr.t(s), Toast.LENGTH_LONG).show(); } catch (Exception ignored) { AppLog.w("MainActivity/toastStatic", ignored); }
    }

    // ---------- v17.9: moved to DialogStyle.java; thin delegates keep every caller unchanged
    void toast(String s) { dialogStyle.toast(s); }
    void styleDialog(android.app.AlertDialog d) { dialogStyle.styleDialog(d); }

    /** AlertDialog builder that dresses dialogs in the app's colors: rounded card, accent buttons, pop-in. */
    class SBuilder extends android.app.AlertDialog.Builder {
        SBuilder(Context c) { super(c, LIGHT ? android.R.style.Theme_Material_Light_Dialog_Alert : android.R.style.Theme_Material_Dialog_Alert); }
        @Override public android.app.AlertDialog create() {
            final android.app.AlertDialog d = super.create();
            d.setOnShowListener(x -> styleDialog(d));
            return d;
        }
        /** v16.8: on a short landscape screen a custom dialog body scrolls instead of being cut off. */
        @Override public android.app.AlertDialog.Builder setView(View v) {
            return super.setView(Rotation.scrollable(MainActivity.this, v));
        }
    }

    void hideKeyboard(View v) {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        final long bootT0 = android.os.SystemClock.uptimeMillis();
        super.onCreate(b);
        Boot.appInit(getApplicationContext());   // v26.3: app-wide setup that needs no screen
        prefs = getSharedPreferences("ui", MODE_PRIVATE);
        SettingsLayout.unifyCoverColors(prefs);   // v20.5 (L1): once, after the update
        prefs.registerOnSharedPreferenceChangeListener(floatPrefWatch);
        autoFeedFn = this::autoFeed;
        Identify.onMatch = () -> ui.post(() -> { if (isFinishing()) return; playlistOps.loadPlaylists(); libraryScreen.filterLibrary();
                toast("Found the full song online. It's in your Identified playlist"); });
        ui.postDelayed(this.backupIo::autoBackup, 15000);
        ui.postDelayed(() -> { if (!isFinishing()) Updater.autoCheck(this); }, 8000);   // v2.9
        ui.postDelayed(() -> { try { if (!isFinishing() && !tasteBusy && tasteModel == null) smartMixes.withTasteRun(null, 20, null);
                } catch (Throwable t) { AppLog.w("taste warmup", t); } }, 25000);   // v14.2: ready before he asks
        PlayerService.autoFeed = autoFeedFn;
        Boot.language(getApplicationContext(), prefs);
        applyTheme(prefs.getInt("theme", 0), this);
        libraryLoader.loadFavs();
        PlayerSettings.crossfade = prefs.getInt("xfade", 0);
        if (PlayerService.inst == null) PlayerService.restore(this);
        visMode = prefs.getInt("vis", 1);
        SafeMode.bootCheck(this);   // v12 safe mode
        ProblemReport.launchCheck(this);   // v18.8: offer a problem report after a crash
        VisualizerView.palette = prefs.getInt("vizPal", 0);
        settingsScreen.applyBrightness(getWindow());
        sortMode = prefs.getInt("sort", 0);
        sortReverse = prefs.getBoolean("sortRev", false);
        Edge.window(getWindow(), LIGHT);   // v15.6: edge to edge, transparent status and navigation bars
        Rotation.applyOrientation(this);   // v16.8: Settings › Screen rotation (Auto by default)

        final long bootCore = android.os.SystemClock.uptimeMillis();   // v22.5: startup is timed in phases
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(BG);
        // v21.9: the Persian UI is mirrored (covers on the right, tabs read right to left); English stays left to right
        rootFrame.setLayoutDirection(Tr.on ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        if (prefs.getBoolean("aurora", true)) {
            aurora = new AuroraView(this, ACCENT, ACCENT2, LIGHT);
            aurora.setEmbers(EMBER);
            rootFrame.addView(aurora, new FrameLayout.LayoutParams(MP, MP));
        }
        bgVis = BgVis.create(this, rootFrame, rootFrame.getChildCount());   // v11.1 blurred visualizer behind the app

        MainLayout.build(this);   // v27.8: header, the three tabs, mini player and nav (MainLayout)

        final long bootScreens = android.os.SystemClock.uptimeMillis();
        nowPlaying = nowPlayingUi.buildNowPlaying();
        nowPlaying.setVisibility(View.GONE);
        rootFrame.addView(nowPlaying);
        if (PlayerSheet.sheetOn(this)) try { sheet = new PlayerSheet.Sheet(this); } catch (Throwable t) { AppLog.w("sheet", t); sheet = null; }
        // v14.6: Settings is the biggest screen; it's built just after the first frame instead of before it
        // v22.0: the EQ and lyrics overlays are built with Settings just after the first frame (or when opened)
        overlayAt = rootFrame.getChildCount();
        IntentFilter df = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        registerDownloadDone(df);
        if (b != null && b.getBoolean("settingsOpen")) { ensureSettings(); settingsView.setVisibility(View.VISIBLE);
                if (setUi != null) setUi.showNow(b.getInt("settingsPage", -1)); }
        tagEditor.restoreState(b);   // v20.5 (L5)

        final long bootPlayer = android.os.SystemClock.uptimeMillis();
        setContentView(rootFrame);
        Touch.watch(getWindow().getDecorView());   // v16.9: ripples on everything tappable
        registerBack();   // v17.6: predictive back on Android 13+, same order as onBackPressed
        Edge.attach(this, rootFrame);   // v15.6: bar heights become padding on every full-screen layer
        Rotation.watchGrid(this, albumsGrid);   // v16.8: album columns follow the width
        Rotation.relayout(this);   // v16.8: started sideways -> landscape layout right away
        if (Tr.on) {
            // translate anything set later too (status lines, counters), at most a few times a second
            rootFrame.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                if (trPending) return;
                trPending = true;
                ui.postDelayed(trPass, 120);
            });
        }
        showTab(0);
        Sections.apply(this);   // v16.7: Show / hide sections (all on by default)
        libraryLoader.askPermissions();
        libraryWatch.start();
        lyricsScreen.preload();   // v25.8
        handleIntent(getIntent());   // v23.5: the 250 ms ticker starts in onStart
        rootFrame.post(() -> {   // v14.6: first frame is up; note how long it took and build the rest quietly
            Boot.logStartup(this, bootT0, bootCore, bootScreens, bootPlayer, android.os.SystemClock.uptimeMillis());
            // v22.5: system calls that don't change the first screen wait until it is up
            try { PodcastCheckJob.schedule(this); } catch (Throwable t) { AppLog.w("podcast job", t); }
            try { if (!isFinishing()) FloatService.sync(this); } catch (Throwable t) { AppLog.w("float sync", t); }
            // v22.5: Settings is built when the app is idle (not mid-scroll), at the earliest 800 ms after the first frame
            ui.postDelayed(() -> android.os.Looper.myQueue().addIdleHandler(() -> {
                try { if (!isFinishing() && !AuroraView.listMoving) { ensureSettings(); return false; } }
                catch (Throwable t) { AppLog.w("ensureSettings", t); return false; }
                return true;   // still scrolling: try again next time the app is idle
            }), 800);
        });
        if (b == null) LaunchSplash.splash(this, rootFrame);   // v15.0 particle launch animation; the app builds underneath it
        firstRun.maybeShow(b != null);   // v20.0: once, after the splash
    }

    /** v22.6: give memory back when Android runs low, instead of being the app it closes first. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        try { ImageLoader.trim(level); } catch (Throwable t) { AppLog.w("trim memory", t); }
        if (level >= TRIM_MEMORY_RUNNING_LOW) lyricsCache.clear();   // v23.8: lyrics come back from disk when needed
    }

    /** v16.8: rotation / resize is handled here (manifest configChanges), so the activity is not recreated:
     *  playback, the open tab, scroll positions and open overlays stay as they are. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (rootFrame == null) return;
        try { Motion.settleAll(); } catch (Throwable t) { AppLog.w("motion settle", t); }   // v17.0: no transition survives a rotation half-way
        try { Rotation.relayout(this); } catch (Throwable t) { AppLog.w("relayout", t); }
        wallpaperCheck();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (dock != null) {
            try { if (dock.touch(e)) return true; } catch (Throwable t) { AppLog.w("dock touch", t); dock.dragging = false; }
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && Motion.blockTouch()) return true;   // v17.0: a page is still sliding out
        return super.dispatchTouchEvent(e);
    }

    private int overlayAt = -1;
    /** v22.0: EQ + lyrics overlays, built on first need instead of before the first frame. Same stacking as before. */
    void ensureOverlays() {
        if (eqOverlay != null || rootFrame == null) return;
        eqView = eqScreen.buildEq();
        eqOverlay = pageKit.buildOverlay("Equalizer", eqView);
        eqOverlay.setVisibility(View.GONE);
        lyricsView = lyricsScreen.buildLyrics();
        lyricsView.setVisibility(View.GONE);
        int at = overlayAt >= 0 && overlayAt <= rootFrame.getChildCount() ? overlayAt : rootFrame.getChildCount();
        rootFrame.addView(eqOverlay, at);
        rootFrame.addView(lyricsView, at + 1);
        if (Tr.on) { Tr.tree(eqOverlay); Tr.tree(lyricsView); }
    }

    void ensureSettings() {
        ensureOverlays();
        if (settingsView != null) return;
        final long t0 = android.os.SystemClock.uptimeMillis();
        settingsView = settingsScreen.buildSettings();
        settingsView.setVisibility(View.GONE);
        int at = eqOverlay != null ? rootFrame.indexOfChild(eqOverlay) : -1;   // keep it under the EQ and lyrics overlays, as before
        if (at >= 0) rootFrame.addView(settingsView, at); else rootFrame.addView(settingsView);
        if (Tr.on) Tr.tree(settingsView);
        try { AppLog.i(this, "settings built in " + (android.os.SystemClock.uptimeMillis() - t0) + " ms"); } catch (Throwable t) { L.d("ensureSettings", t); }
    }

    /** DownloadManager's completion broadcast comes from the system download provider, so it must be EXPORTED on 33+. */
    // v17.5: the flagless overload is only reached below API 33, where the flag does not exist
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerDownloadDone(IntentFilter df) {
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadDone, df, RECEIVER_EXPORTED);
        else registerReceiver(downloadDone, df);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    // ---------- v17.9: moved to IntentRouter.java; thin delegates keep every caller unchanged
    void handleIntent(Intent i) { intentRouter.handleIntent(i); }
    void shuffleWhenReady(int tries) { intentRouter.shuffleWhenReady(tries); }

    /** v27.7: where the user is, in App health's words: the top layer wins. */
    String placeName() {
        if (settingsView != null && Motion.shown(settingsView)) return "Settings";
        if (nowPlaying != null && nowPlaying.getVisibility() == View.VISIBLE) return "Now playing";
        if (detailBox != null && Motion.shown(detailBox)) return "Album or artist page";
        if (pages != null && pages.size() > 1) return "Opened page";
        return currentTab == 0 ? "Library" : currentTab == 1 ? "Online" : "Queue";
    }

    void showKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(v, 0);
    }

    @Override protected void onResume() {
        JankGuard.where = this::placeName;   // v27.7: App health › Smoothness, by place
        JankGuard.start(this);   // v25.3
        MainWatchdog.start(getApplicationContext());   // v24.4
        FloatService.sync(this);
        super.onResume();
        resumedNow = true;
        if (Pomodoro.onChange != null) Pomodoro.onChange.run();   // v23.9: catch the Focus timer up after being away
        libraryWatch.onResume();
        wallpaperCheck();
        try { if (rootFrame != null) rootFrame.requestApplyInsets(); } catch (Throwable ignored) { L.d("MainActivity/onResume", ignored);
                }   // v16.0: re-read bar heights on return
        if (nowPlaying != null && nowPlaying.getVisibility() == View.VISIBLE) { nowPlayingUi.startDrift(); nowPlayingUi.startFloat(); }
        if (aurora != null) aurora.setRunning((nowPlaying == null || nowPlaying.getVisibility() != View.VISIBLE) && !SafeMode.powerSave(this));
        if (npBurst != null && nowPlaying != null && nowPlaying.getVisibility() == View.VISIBLE) npBurst.start();
        if (shimmer != null && shimmer.isPaused()) shimmer.resume();
        PlayerService.listener = this;
        if (pendingRingtone != null && android.provider.Settings.System.canWrite(this)) {
            PlayerService.Track rt = pendingRingtone; pendingRingtone = null; tagEditor.setRingtone(rt);
        } else if (pendingRingtone != null) {   // v16.4: came back without the permission; say so once, don't ask again
            pendingRingtone = null;
            toast("Ringtone not set: Armusic isn't allowed to modify system settings");
        }
        if (pendingOverlay) {   // v16.4
            pendingOverlay = false;
            if (!FloatService.canDraw(this)) toast("Without “display over other apps”, the bubble can't be shown");
        }
        onPlayerChanged();
        if (floatSwitch != null) floatPrefWatch.onSharedPreferenceChanged(prefs, "floatPlayer");
        IdFloatService.sync(this);
        ui.removeCallbacks(offlineSyncRun);
        ui.postDelayed(offlineSyncRun, 20000);
    }

    // ---------- v10.0 Wi-Fi offline mix: songs picked for you, saved while on Wi-Fi and charging ----------
    final Runnable offlineSyncRun = this::offlineSync;
    // ---------- v17.9: moved to OfflineSync.java; thin delegates keep every caller unchanged
    void offlineSync() { offlineSyncer.offlineSync(); }
    void offlineDownload(PlayerService.Track t) { offlineSyncer.offlineDownload(t); }
    void autoFeed(List<PlayerService.Track> recent) { offlineSyncer.autoFeed(recent); }

    // v23.5: the progress ticker (4 times a second) only runs while the app is on screen;
    // before, it kept waking the phone the whole time music played with the screen off
    @Override protected void onStart() { super.onStart(); ui.removeCallbacks(ticker); ui.post(ticker);
        ui.removeCallbacks(focusHubTick); if (onlineMode == 3) ui.postDelayed(focusHubTick, 1000); }   // v23.8

    @Override protected void onStop() { super.onStop(); ui.removeCallbacks(ticker); ui.removeCallbacks(focusHubTick); Store.flush(); getSharedPreferences("boot",
            MODE_PRIVATE).edit().putBoolean("booting", false).putInt("bad", 0).apply(); }

    @Override protected void onPause() {
        JankGuard.stop();
        MainWatchdog.stop();   // v24.4
        super.onPause();
        libraryWatch.onPause();
        nowPlayingUi.stopDrift();
        nowPlayingUi.stopFloat();
        if (aurora != null) aurora.setRunning(false);
        if (npBurst != null) npBurst.stop();
        if (shimmer != null) shimmer.pause();
        if (PlayerService.listener == this) PlayerService.listener = null;
        if (npVis != null) npVis.release();
        resumedNow = false;
        BgVis.stop(bgVis);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("settingsOpen", settingsView != null && Motion.shown(settingsView));
        out.putInt("settingsPage", setUi != null ? setUi.current : -1);
        tagEditor.saveState(out);   // v20.5 (L5)
    }

    java.util.function.Consumer<List<PlayerService.Track>> autoFeedFn;

    /** v10.0 stability: a failure in a background thread is logged and skipped instead of closing the app. */
    static volatile boolean guarded;
    // ---------- v17.9: moved to ThreadGuard.java; thin delegates keep every caller unchanged
    static void guardBackgroundThreads(Context app) { ThreadGuard.guardBackgroundThreads(app); }

    @Override protected void onDestroy() {
        if (MoreUi.overlay != null && MoreUi.overlay.getContext() == this) MoreUi.overlay = null;   // v17.5: don't keep the old Activity alive
        if (PlayerService.autoFeed == autoFeedFn) PlayerService.autoFeed = null;
        Identify.onMatch = null;
        Pomodoro.onChange = null;   // v23.9: don't keep this screen alive through the timer
        libraryWatch.stop();
        try { net.shutdown(); } catch (Exception ignored) { AppLog.w("MainActivity/onDestroy", ignored); }
        try { unregisterReceiver(downloadDone); } catch (Exception ignored) { AppLog.w("MainActivity/onDestroy#2", ignored); }
        ui.removeCallbacksAndMessages(null);
        kit.ui.removeCallbacksAndMessages(null);   // v25.8: UiKit's own handler too
        try { prefs.unregisterOnSharedPreferenceChangeListener(floatPrefWatch); } catch (Exception ignored) { AppLog.w("MainActivity/onDestroy#3", ignored); }
        super.onDestroy();
    }

    // ---------- v17.9: moved to Navigation.java; thin delegates keep every caller unchanged
    boolean handleBack() { return navigation.handleBack(); }
    void registerBack() { navigation.registerBack(); }
    View buildNav() { return navigation.buildNav(); }
    void placeNavPill(boolean animate) { navigation.placeNavPill(animate); }
    LinearLayout navItem(int res, String label) { return navigation.navItem(res, label); }
    void styleNav(LinearLayout l, boolean active) { navigation.styleNav(l, active); }
    void showTab(int t) { navigation.showTab(t); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (handleBack()) return;
        super.onBackPressed();
    }

    /** The system default (home / previous app); the same as the old super.onBackPressed(). */
    @SuppressWarnings("deprecation")
    void defaultBack() { super.onBackPressed(); }

    Object backCb;   // android.window.OnBackInvokedCallback on API 33+

    View navPill;
    LinearLayout navBar;

    /** Pressed rows and tiles sink a little and spring back. v16.9: follows Settings › Animations (null when off). */
    android.animation.StateListAnimator pressAnim(float to) { return Touch.pressAnim(this, to); }

    FrameLayout heroBox;
    ImageView heroCover, heroBlur;
    TextView heroTitle, heroSub;
    LinearLayout heroInner;

    AuroraView aurora;
    GradientDrawable navPillBg, miniProgressBg;
    int liveA, liveB;
    android.animation.ValueAnimator colorAnim;
    BurstView npBurst;
    GlassDeck npDeck, npPillDeck;   // v15.3: npPillDeck frames the pill row under the controls
    android.animation.ValueAnimator shimmer;

    // ---------- v16.4: permissions are asked when a feature needs them, never all at startup ----------
    boolean pendingOverlay;

    // ---------- v17.9: moved to Permissions.java; thin delegates keep every caller unchanged
    void askMic(int code) { permissions.askMic(code); }
    void micDenied() { permissions.micDenied(); }
    void maybeAskNotifications(boolean playing) { permissions.maybeAskNotifications(playing); }
    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) { permissions.onRequestPermissionsResult(code, perms, res); }

    volatile boolean coversRunning = false;

    // ---------- online ----------
    static class Ent {
        int kind; // 0 artist, 1 album/playlist
        String src, id, name, sub, art;
        List<PlayerService.Track> tracks; // preset tracks (Jamendo sets)
    }

    static final String[][] BROWSE = {
            {"Persian", "persian"}, {"Pop", "pop"}, {"Hip-Hop", "hip hop"}, {"Electronic", "electronic"},
            {"Lo-Fi", "lofi"}, {"Rock", "rock"}, {"Chill", "chillout"}, {"Jazz", "jazz"},
            {"R&B", "rnb"}, {"Classical", "classical"}, {"Ambient", "ambient"}, {"Metal", "metal"},
            {"Folk", "folk"}, {"Reggae", "reggae"}, {"Blues", "blues"}, {"Country", "country"}};
    static final int[][] TILE = {
            {0xFFE11D48, 0xFFF97316}, {0xFF7C3AED, 0xFFDB2777}, {0xFF0EA5E9, 0xFF6366F1}, {0xFF059669, 0xFF22D3EE},
            {0xFFF59E0B, 0xFFEF4444}, {0xFF4F46E5, 0xFF06B6D4}, {0xFF16A34A, 0xFFA3E635}, {0xFFDB2777, 0xFF9333EA}};

    LinearLayout musicPane, radioPane;
    TextView segMusic, segRadio, segPods, segFocus;
    View focusView; FrameLayout focusHost; List<View> focusPages = new ArrayList<>();
    int onlineMode = 0;
    FrameLayout pageHost;
    List<View> pages = new ArrayList<>();
    FrameLayout musicHost, spokenHost;
    List<View> musicPages, spokenPages = new ArrayList<>();
    View spokenView;
    EditText spokenInput;
    LinearLayout navSpoken, contHost;
    boolean spokenLoaded = false;
    EditText musicInput, radioInput;
    int searchFilter = 0; // 0 all, 1 songs, 2 artists, 3 albums
    int searchLen = 0;    // v14: 0 any, 1 full songs (no previews), 2 = 10+ min, 3 = 30+ min
    String lastQuery = null;
    int pageToken = 0;
    boolean browseLoaded = false, radioLoaded = false;
    String currentRadio = null;
    /** v10.0 screen pool (dropped work after onDestroy); v20.2: built by AppExecutors.newScreenPool(). */
    final java.util.concurrent.ThreadPoolExecutor net = AppExecutors.newScreenPool();

    static String mmss(int ms) { return TextKit.mmss(ms); }   // v19.3: text helpers live in TextKit

    static final String[][] MY_GENRES = {
            {"Ambient", "ambient"}, {"Drone", "drone"}, {"Meditation", "meditation"}, {"Psychedelic", "psychedelic"},
            {"Space", "space ambient"}, {"Binaural", "binaural"}, {"Downtempo", "chillout"}, {"Neo-classical", "neoclassical"},
            {"Dark ambient", "dark ambient"}, {"Post-rock", "post rock"}, {"Lo-Fi", "lofi"}, {"Field recordings", "field recording"}};
    static final int[][] MY_TILE = {
            {0xFF0F2027, 0xFF2C5364}, {0xFF232526, 0xFF414345}, {0xFF134E5E, 0xFF71B280}, {0xFF8E2DE2, 0xFFF000FF},
            {0xFF0B0C2A, 0xFF4B3F9E}, {0xFF1D4350, 0xFFA43931}, {0xFF614385, 0xFF516395}, {0xFF283C86, 0xFF45A247}};

    // ---- search ----
    LinearLayout recentHost;

    List<Ent> searchBooks;

    // ---- source fetchers (background threads) ----
    static final String DZ = "https://api.deezer.com/";

    List<PlayerService.Track> podcastEpisodes(Ent e) { return podcastEpisodes(e, 200); }

    // ---------- v17.9: moved to PodcastFeed.java; thin delegates keep every caller unchanged
    static List<PlayerService.Track> podcastEpisodes(Ent e, int max) { return PodcastFeed.podcastEpisodes(e, max); }
    static void parseEpisodes(org.xmlpull.v1.XmlPullParser x, Ent e, int max, List<PlayerService.Track> out) throws Exception  {
            PodcastFeed.parseEpisodes(x, e, max, out); }

    Runnable lastEpRender;

    static String enc(String s) { return TextKit.enc(s); }

    /** v10.0: retry, Audius mirrors and offline cache live in Net. */
    static String get(String u) throws Exception { return Net.get(u); }

    interface IntSetter { void set(int v); }

    // ---------- now playing ----------
    FrameLayout npRoot;
    ImageView npBackdrop;
    View npScrim;
    android.animation.ValueAnimator npDrift;
    TextView npNote;
    ScrollView npScroll;

    // ---------- v17.9: moved to ColorUtil.java; thin delegates keep every caller unchanged
    static int blend(int a, int b, float t) { return ColorUtil.blend(a, b, t); }
    static int dominantColor(android.graphics.Bitmap src) { return ColorUtil.dominantColor(src); }

    android.animation.ValueAnimator artPulse;
    android.animation.ObjectAnimator npSpin;
    View npSquare;
    String npTitleFor;

    View artResetView;
    final Runnable artReset = () -> {
        View a = artResetView;
        if (a == null) return;
        if (a.getTranslationX() != 0f || a.getAlpha() < 1f || a.getRotationY() != 0f && !Depth.FLIPPING.containsKey(a)) {
            Depth.FLIPPING.remove(a);
            a.animate().translationX(0).alpha(1f).rotationY(0f).setDuration(180).start();
        }
    };

    final Runnable ticker = new UiTicker(this);   // v27.8: the 250 ms progress tick lives in UiTicker

    /** v23.5: setText only when the words change; an unchanged setText still asks for a new layout. */
    static void setIfChanged(TextView v, String s) {
        if (v != null && !android.text.TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    String lastArt = "";

    TextView npBack, npFwd, npMark;

    // ---------- driving mode ----------
    android.app.Dialog drive;
    TextView drvTitle, drvSub, drvCur, drvLeft;
    ImageView drvPlay;
    View drvFill;
    FrameLayout drvTrack;

    // ---------- v17.9: moved to PlayerUiSync.java; thin delegates keep every caller unchanged
    @Override public void onPlayerChanged() { playerUiSync.onPlayerChanged(); }

    // ---------- v17.9: SheetMenu, TrackAdapter, QueueAdapter, AlbumGridAdapter, ArtistAdapter, EqBars are now their own files

    interface SheetClick { boolean onMenuItemClick(SheetMenu.Item it); }

    void saveFavs() { Store.put(this, "ui/favs", PlayerService.tracksToJson(lib.favs).toString()); }

    // ---------- playlists ----------
    interface NameCb { void got(String name); }

    // ---------- v6.7 taste: learns from plays, favorites and skips; Deezer fills in genres and related artists ----------
    boolean tasteBusy;
    static volatile boolean tasteBg;

    // v14.2: the taste pages open at once from the last model; a slow first learn waits at most 6 s,
    // and if he has moved on to something else meanwhile, nothing jumps onto the screen.
    int navTok = 0;
    Taste.Model tasteModel; long tasteModelAt = 0;
    java.util.function.Consumer<Taste.Model> tastePending; int tastePendingNav;

    // ---------- v9.2 Identify a song: 10 s from the mic, matched by AudD ----------
    LinearLayout idResult, idHistory; TextView idStatus, idButton; volatile boolean idBusy = false;

    View[] idRings;


    // ---------- v7.2 Release Radar: new albums and singles from the artists he plays ----------
    // ---------- v10.2 Ambient radio (SomaFM, listener-supported, no ads) ----------
    static final String[] SOMA_LIKE = {"ambient", "drone", "space", "meditat", "chill", "downtempo", "psyched", "trip", "electronic",
            "deep", "dark", "synth", "lush"};

    boolean lastGenState = false;
    final Runnable focusHubTick = new UiTicker.FocusHub(this);   // v27.8

    static String normTitle(String s) { return TextKit.normTitle(s); }

    // ---------- lyrics ----------
    LinearLayout lyricsBody;
    ScrollView lyricsScroll;
    TextView lyricsTitle, lyricsStatus;
    final List<Long> lyricTimes = new ArrayList<>();
    final List<TextView> lyricLines = new ArrayList<>();
    PlayerService.Track lyricsFor;
    int lyricActive = -1;
    final Map<String, String[]> lyricsCache = lruMap(60);   // v23.8: was unbounded; the disk copy keeps the rest

    /** v23.8: a small most-recently-used map; the oldest entry goes once it holds more than {@code max}. */
    static <K, V> Map<K, V> lruMap(final int max) {
        return new java.util.LinkedHashMap<K, V>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) { return size() > max; }
        };
    }

    static String cleanTitle(String s) { return TextKit.cleanTitle(s); }

    JSONObject lyrDisk;

    static String lyrKey(PlayerService.Track t) {
        return (LibraryLoader.looseKey(t.artist) + "|" + LibraryLoader.looseKey(t.title));
    }

    final Runnable karaokeFrame = new UiTicker.Karaoke(this);   // v27.8

    // ---------- delete ----------
    PlayerService.Track pendingDelete, pendingEdit;
    String[] pendingEditValues;

    List<PlayerService.Track> coverTargets;
    byte[] coverJpeg;
    static final int REQ_COVER_PICK = 24, REQ_COVER_WRITE = 25;

    // v17.7: tag-fix review (Identify › Songs without a name): one write request for every ticked song
    List<TagFixPlan.Proposal> pendingFix;
    java.util.function.Consumer<List<TagFixPlan.Proposal>> pendingFixDone;
    static final int REQ_FIX_WRITE = 26, REQ_FIX_PERM = 15;

    List<PlayerService.Track> pendingBatch;
    Map<String, String> pendingBatchVals;

    PlayerService.Track pendingRingtone;

    static final int REQ_EXPORT = 20, REQ_IMPORT = 21, REQ_M3U_OUT = 22, REQ_M3U_IN = 23, REQ_OPML_IN = 27, REQ_OPML_OUT = 28;
    Album pendingM3u;

    // v11.0: API keys ("keys") only go into a backup when Settings > Include API keys in backup is on.
    // Restore still reads "keys" from older backups that have them.
    static final String[] BACKUP_PREFS = {"ui", "stats", "fx", "taste", "played"};
    static final String[] RESTORE_PREFS = {"ui", "stats", "fx", "taste", "played", "keys"};

    // ---------- v17.9: moved to ActivityResults.java; thin delegates keep every caller unchanged
    @Override protected void onActivityResult(int req, int res, Intent data) { super.onActivityResult(req, res, data);
            activityResults.onActivityResult(req, res, data); }

    // ---------- downloads ----------
    PlayerService.Track pendingDownload;

    static String safeName(String s) { return TextKit.safeName(s); }

    final BroadcastReceiver downloadDone = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            ui.postDelayed(() -> { if (libraryLoader.has(libraryLoader.audioPerm())) libraryLoader.loadLocal(); }, 1500);
        }
    };

    SetUi setUi;
    AuroraView setAurora;

    interface BoolSetter { void set(boolean v); }

    static final int[][] SW_STATES = { { android.R.attr.state_checked }, { } };

    Switch floatSwitch;
    final android.content.SharedPreferences.OnSharedPreferenceChangeListener floatPrefWatch = (sp, key) -> {
        if (!"floatPlayer".equals(key)) return;
        boolean on = sp.getBoolean("floatPlayer", false);
        runOnUiThread(() -> { if (floatSwitch != null && floatSwitch.isChecked() != on) { floatSwitch.setTag("sync");
                floatSwitch.setChecked(on); floatSwitch.setTag(null); } });
    };

    // ---------- utils ----------
    static String fmt(long ms) { return TextKit.fmt(ms); }

    // ---------- v16.3: thin delegates kept because other classes (MoreUi, SetUi, the former V12/V14/V15 classes, LyrSearch, Identify) call these by name
    void openDetail(Album a) { libraryScreen.openDetail(a); }
    boolean has(String perm) { return libraryLoader.has(perm); }
    void setOnlineMode(boolean radio) { onlineScreen.setOnlineMode(radio); }
    void setOnlineMode(int m) { onlineScreen.setOnlineMode(m); }
    LinearLayout newPage() { return pageKit.newPage(); }
    void popPage() { pageKit.popPage(); }
    TextView sectionTitle(LinearLayout col, String s) { return pageKit.sectionTitle(col, s); }
    View loadingLine(LinearLayout col) { return pageKit.loadingLine(col); }
    View trackRow(List<PlayerService.Track> list, int i, boolean showArt, boolean number) { return pageKit.trackRow(list, i, showArt, number); }
    void addTracks(LinearLayout col, List<PlayerService.Track> list, int max, boolean number) { pageKit.addTracks(col, list, max, number); }
    LinearLayout actionRow(LinearLayout col, List<PlayerService.Track> tracks, boolean withDownload) { return pageKit.actionRow(col, tracks, withDownload); }
    void loadBrowse() { browseFeed.loadBrowse(); }
    void openTrackList(String title, List<PlayerService.Track> tracks) { pageKit.openTrackList(title, tracks); }
    LinearLayout pageHeader(String title, String sub) { return pageKit.pageHeader(title, sub); }
    TextView emptyLine(String s) { return pageKit.emptyLine(s); }
    void openSearch(String q) { searchScreen.openSearch(q); }
    List<PlayerService.Track> audiusTracks(String url) { return onlineSources.audiusTracks(url); }
    LinearLayout card() { return eqScreen.card(); }
    void updateSleepLabel() { nowPlayingUi.updateSleepLabel(); }
    void setVis(int m) { nowPlayingUi.setVis(m); }
    void openNowPlaying() { nowPlayingUi.openNowPlaying(); }
    void openNowPlaying(boolean fromDrag, float vy) { nowPlayingUi.openNowPlaying(fromDrag, vy); }
    void closeNowPlaying() { nowPlayingUi.closeNowPlaying(); }
    List<PlayerService.Track> tasteLib() { return smartMixes.tasteLib(); }
    void withTaste(String seedArtist, int max, java.util.function.Consumer<Taste.Model> done) { smartMixes.withTaste(seedArtist, max, done); }
    void loadPlaylists() { playlistOps.loadPlaylists(); }
    void searchLyrics(PlayerService.Track t, String title, String artist, boolean useLocal) { lyricsScreen.searchLyrics(t, title, artist, useLocal); }
    JSONObject lyrStore() { return lyricsScreen.lyrStore(); }
    void showLyrics(PlayerService.Track t, String[] r) { lyricsScreen.showLyrics(t, r); }
    void closeSettings() { settingsScreen.closeSettings(); }
    String appVersion() { return settingsScreen.appVersion(); }
    View switchRow(String title, String sub, boolean value, BoolSetter setter) { return settingsScreen.switchRow(title, sub, value, setter); }
    void applyKeepOn() { settingsScreen.applyKeepOn(); }
}
