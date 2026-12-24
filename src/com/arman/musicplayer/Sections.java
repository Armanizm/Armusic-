package com.arman.musicplayer;

import android.content.Context;
import android.view.View;

import java.util.Map;

/**
 * v16.7: Settings › Show / hide sections. Optional areas of the app can be hidden; hiding only removes
 * their entry points (segment chip, button, menu item, card). Everything is on by default, so nothing
 * changes until the user hides something. Library, Now Playing, Queue, Settings and Lyrics are never optional.
 * The switches are ordinary booleans in the "ui" prefs ("sec_" + key), so the settings backup carries them.
 */
final class Sections {
    static final String FOCUS = "focus", DRIVE = "drive", STATS = "stats", TASTE = "taste", IDENTIFY = "identify",
            SPOKEN = "spoken", DISCOVER = "discover", RADIO = "radio", ONLINE = "online";
    /** Order of the switches in Settings. */
    static final String[] KEYS = {FOCUS, DRIVE, STATS, TASTE, IDENTIFY, SPOKEN, DISCOVER, RADIO, ONLINE};
    static final String[] TITLES = {"Focus hub", "Drive mode", "Stats", "Taste profile", "Identify",
            "Podcasts & audiobooks", "Discover & smart mixes", "Radio", "Online music"};
    static final String[] SUBS = {
            "The Focus tab on Online",
            "The Drive button on Now Playing",
            "Your stats and Your week in Playlists",
            "Your taste and Playlist match",
            "Identify card, song menu item and the floating mic",
            "The Podcasts tab on Online",
            "Mixes, Discover Weekly, Release Radar, Songs like this, Start radio",
            "The Radio tab on Online and Ambient radio",
            "The Music tab on Online and Artist page"};

    private Sections() { }

    static String pref(String key) { return "sec_" + key; }

    static boolean optional(String key) {
        for (String k : KEYS) if (k.equals(key)) return true;
        return false;
    }

    /** Every optional section starts visible. */
    static boolean defaultOn(String key) { return true; }

    /** Pure: is the section shown, given the "ui" prefs as a map. Unknown keys (core areas) are always shown. */
    static boolean on(Map<String, ?> prefs, String key) {
        if (key == null || !optional(key)) return true;
        Object v = prefs == null ? null : prefs.get(pref(key));
        return v instanceof Boolean ? (Boolean) v : defaultOn(key);
    }

    static boolean on(Context c, String key) {
        if (key == null || !optional(key) || c == null) return true;
        try { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean(pref(key), defaultOn(key)); }
        catch (Throwable t) { return true; }
    }

    // ---- which entry point belongs to which section ----

    /** Online segments in their index order (0 music, 1 radio, 2 podcasts, 3 focus). */
    static final String[] ONLINE_MODES = {ONLINE, RADIO, SPOKEN, FOCUS};

    /** Pure: the mode to show on the Online tab: the wanted one if visible, else the first visible one, else -1. */
    static int onlineMode(boolean[] visible, int want) {
        if (want >= 0 && want < visible.length && visible[want]) return want;
        for (int i = 0; i < visible.length; i++) if (visible[i]) return i;
        return -1;
    }

    /** Playlists-pane chip index (LibraryScreen) -> section, or null for chips that always show. */
    static String forSmartChip(int k) {
        switch (k) {
            case 0: case 24: return STATS;                  // Your stats, Your week
            case 6: case 7: case 10: case 12: case 21: case 23: return DISCOVER;   // Daily mix, Forgotten favorites, For you, Release Radar, Right now, Mood journey
            case 20: case 22: return TASTE;                 // Your taste, Playlist match
            case 11: case 18: case 19: return FOCUS;        // (not shown there; live in the Focus hub)
            default: return k >= 13 && k <= 17 ? DISCOVER : null;   // mood mixes; library lists (Most played, Duplicates...) always show
        }
    }

    /** Online feed quick card action (BrowseFeed fyAct) -> section. */
    static String forFeedCard(int act) {
        switch (act) {
            case 0: case 1: case 2: case 4: return DISCOVER; // Discover Weekly, Right now, Mood journey, Release Radar
            case 3: return RADIO;                             // Ambient radio
            case 5: return TASTE;                             // Your taste
            case 6: return IDENTIFY;                          // Identify a song
            default: return null;
        }
    }

    /** Song menu item id (TrackMenu) -> section, or null. */
    static String forTrackItem(int id) {
        switch (id) {
            case 20: case 22: return DISCOVER;   // Songs like this, Start radio
            case 24: return IDENTIFY;            // Identify this song
            case 25: return ONLINE;              // Artist page (online)
            default: return null;
        }
    }

    /** Launcher shortcut / notification extra -> section. Identify from the quick tile keeps working (null). */
    static String forShortcut(String sc) {
        if (sc == null) return null;
        switch (sc) {
            case "online": return ONLINE;
            case "podcasts": return SPOKEN;
            case "focus": return FOCUS;
            case "stats": return STATS;
            default: return null;
        }
    }

    // ---- views ----
    private static final java.util.Map<View, String> TAGGED = new java.util.WeakHashMap<>();

    /** Remember a view as an entry point of a section and show/hide it now. A null key does nothing. */
    static <T extends View> T tag(T v, String key) {
        if (v == null || key == null) return v;
        TAGGED.put(v, key);
        v.setVisibility(on(v.getContext(), key) ? View.VISIBLE : View.GONE);
        return v;
    }

    /** Re-apply every switch to the views that are on screen (after a switch changes, and once at start). */
    static void apply(MainActivity ma) {
        for (Map.Entry<View, String> e : new java.util.ArrayList<>(TAGGED.entrySet())) {
            View v = e.getKey();
            if (v != null) v.setVisibility(on(ma, e.getValue()) ? View.VISIBLE : View.GONE);
        }
        try { ma.onlineScreen.applySections(); } catch (Throwable t) { AppLog.w("sections online", t); }
        try { IdFloatService.sync(ma); } catch (Throwable t) { AppLog.w("sections idfloat", t); }
    }
}
