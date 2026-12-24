package com.arman.musicplayer;

/**
 * v19.2 (coupling step 2) The player's live, shared settings in one holder instead of mutable statics on
 * PlayerService. Screens (Now Playing, sleep timer, A-B repeat, sound settings, Drive mode, widgets) read and set
 * them here; PlayerService reads them through a static import, so its own code is unchanged.
 * All fields are volatile: they are written on the main thread and read by the service's runnables, the audio
 * processors (balance) and background jobs, and each is a single value (no multi-field invariants).
 */
final class PlayerSettings {
    private PlayerSettings() {}

    /** Crossfade length in seconds (0 = off). */
    static volatile int crossfade = 0;
    /** A-B repeat points in ms (-1 = not set). */
    static volatile int abA = -1, abB = -1;
    /** Sleep timer: when to stop (System.currentTimeMillis, 0 = off), or stop at the end of the song. */
    static volatile long sleepAt = 0;
    static volatile boolean sleepEndOfSong = false;
    /** When the sleep timer was last extended by shaking/moving (0 = never). */
    static volatile long sleepExtended = 0;
    /** Playback speed and pitch (1 = normal). */
    static volatile float speed = 1f, pitch = 1f;
    /** Left/right balance, -1 left .. +1 right. */
    static volatile float balance = 0f;

    /** Back to the defaults (tests; a fresh service keeps the values the app set). */
    static void reset() {
        crossfade = 0; abA = -1; abB = -1; sleepAt = 0; sleepEndOfSong = false; sleepExtended = 0;
        speed = 1f; pitch = 1f; balance = 0f;
    }
}
