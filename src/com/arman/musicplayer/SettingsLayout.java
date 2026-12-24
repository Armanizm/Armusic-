package com.arman.musicplayer;

/**
 * v20.3: where every Settings item sits. Rows are built by SettingsScreen / MoreUi / ExtraFeatures and
 * registered under an id (SetUi.put / SetUi.group); SetUi.arrange() then places them page by page,
 * card by card, in exactly this order. Plain Java, so the order is unit-tested.
 *
 * Pages: Playback, Sound, Appearance, Library, Online, Backup & help, Advanced.
 * Language is not a page item: it is the EN | فا toggle in the Settings header.
 */
final class SettingsLayout {
    private SettingsLayout() {}

    static final int PLAY = 0, SOUND = 1, LOOK = 2, LIBRARY = 3, ONLINE = 4, HELP = 5, ADVANCED = 6;

    static final String[] PAGES = {"Playback", "Sound", "Appearance", "Library", "Online", "Backup & help", "Advanced"};
    static final String[] PAGE_SUBS = {
            "Resume, gapless, crossfade, autoplay, gestures, sleep",
            "Equalizers, volume levelling, output",
            "Theme, cover colours, font, Now Playing, screen, sections",
            "Rescan, hidden folders, covers",
            "Downloads & offline, podcasts & radio, discovery",
            "Backup & restore, setup guide, report a problem, about",
            "Fine-tuning, visual extras and diagnostics"};

    /** One card on a page: {title or null, item ids...}. */
    static final String[][][] SECTIONS = {
        {   // Playback
            {"Playback", "resume", "gapless", "xfade", "smoothPause", "autoPlayHp"},
            {"Autoplay", "autoplay", "sessionAuto", "showWhy"},
            {"Gestures & sleep", "npDrag", "shake", "sleepNudge"},
            {"Over other apps", "floatPlayer"},
        },
        {   // Sound
            {"Equalizers", "eq10", "phoneEq"},
            {null, "rgMode", "normVol"},
            {"Volume & output", "eqPerOutput", "skipSilence"},
        },
        {   // Appearance
            {"Colour & font", "theme", "coverColors", "font"},
            {"Now Playing", "blurBg", "vinyl", "karaoke", "visualizer", "npGlass", "spinRing", "bursts", "liquidIsland"},
            {"Whole app", "aurora", "glass", "navIsland", "navAutoHide"},
            {"Screen & touch", "keepOn", "rotation", "brightness", "haptic", "animations"},
            {"Show / hide sections", "sections", "userName"},
        },
        {   // Library
            {"Scanning & folders", "rescan", "musicFolders", "hiddenDirs", "hideShort", "cleanTags", "autoCovers", "findCovers"},
        },
        {   // Online
            {"Downloads & offline", "dlWifi", "lyrOffline", "offlineCache", "offSync"},
            {"Podcasts & radio", "podNotify", "podAutoDl", "icy", "radioFull"},
            {"Discovery", "soundLearns"},
        },
        {   // Backup & help
            {"Backup & restore", "backup", "autoBackup"},
            {"Help", "setupGuide", "reportProblem"},
            {"About", "about"},
        },
        {   // Advanced
            {"Playback", "resumeLong"},
            {"Sound", "preamp", "hiRes"},
            {"Appearance", "glassClear", "lyrBlur", "visCycle", "bgVis", "navReset", "splash", "wallpaper"},
            {"Library", "clearFavs"},
            {"Online", "audd", "floatMic"},
            {"Backup", "backupKeys"},
            {"Diagnostics", "errorReport", "phoneTools"},
        },
    };

    /** Every item id in page order (each appears once). */
    static java.util.List<String> allIds() {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String[][] page : SECTIONS) for (String[] sec : page) for (int i = 1; i < sec.length; i++) out.add(sec[i]);
        return out;
    }

    /** The page an item sits on, or -1. */
    static int pageOf(String id) {
        for (int p = 0; p < SECTIONS.length; p++)
            for (String[] sec : SECTIONS[p]) for (int i = 1; i < sec.length; i++) if (sec[i].equals(id)) return p;
        return -1;
    }

    // ---------------- language toggle ----------------
    /** Words that should find the EN | فا toggle from the Settings search. */
    static final String[] LANG_WORDS = {"language", "زبان", "english", "persian", "farsi", "فارسی", "انگلیسی", "en | فا"};

    static boolean isLanguageQuery(String q) {
        if (q == null) return false;
        String ql = q.trim().toLowerCase(java.util.Locale.ROOT);
        if (ql.length() < 2) return false;
        for (String w : LANG_WORDS) if (w.contains(ql) || ql.contains(w)) return true;
        return false;
    }

    // ---------------- merged cover-colour switch ----------------
    /** v20.3: «Colors from album art» (artColors) and «Colours follow the cover» (coverTint) are one switch.
     *  Both old keys stay the ones the app reads, so nothing changes on upgrade: the merged switch shows on
     *  when either was on; flipping it sets both. Reading never writes. */
    static boolean coverColorsOn(android.content.SharedPreferences p) {
        return p.getBoolean("artColors", true) || p.getBoolean("coverTint", true);
    }

    /** v20.5 (L1): the two old switches are made equal once (as the merged switch shows them), so code that still
     *  reads only one of them behaves like the switch the user sees. */
    static final String UNIFIED = "coverColorsUnified";

    static boolean unifyCoverColors(android.content.SharedPreferences p) {
        if (p == null || p.getBoolean(UNIFIED, false)) return false;
        boolean on = coverColorsOn(p);
        p.edit().putBoolean("artColors", on).putBoolean("coverTint", on).putBoolean(UNIFIED, true).apply();
        return true;
    }

    static void setCoverColors(android.content.SharedPreferences p, boolean on) {
        p.edit().putBoolean("artColors", on).putBoolean("coverTint", on).apply();
    }
}
