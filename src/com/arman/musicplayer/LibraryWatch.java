package com.arman.musicplayer;

import android.database.ContentObserver;
import android.database.Cursor;
import android.os.SystemClock;
import android.provider.MediaStore;

/**
 * v20.0 auto-rescan: a MediaStore observer notices new, changed or removed music (a song saved by Telegram, a copy
 * from the computer, a tag edit) and refreshes the library by itself, without an app restart.
 * <ul>
 *   <li>Debounced: waits {@link Gate#DELAY} after the last change and keeps at least {@link Gate#MIN_GAP} between scans,
 *       so copying an album of 20 files is one rescan, not twenty.</li>
 *   <li>Cheap check first: a background walk over (_ID, DATE_MODIFIED) of the music rows; the full scan runs only when
 *       that signature changed.</li>
 *   <li>While the app is in the background it only remembers that something changed and rescans on return.</li>
 * </ul>
 */
final class LibraryWatch {
    /** Pure debounce math (unit-tested). */
    static final class Gate {
        static final long DELAY = 2500, MIN_GAP = 12000;
        long lastRun = -MIN_GAP;
        /** When a scan asked for at [now] should run. */
        long dueAt(long now) { return Math.max(now + DELAY, lastRun + MIN_GAP); }
        void ran(long now) { lastRun = now; }

        /** Order-independent signature of the music rows. */
        static long sig(long acc, long id, long modified) { return acc + ((id * 1_000_003L) ^ (modified * 31L + id)); }
    }

    final MainActivity ma; final UiKit kit;
    final Gate gate = new Gate();
    private ContentObserver obs;
    private boolean resumed, pending;
    private volatile long lastSig = Long.MIN_VALUE;
    private final Runnable run = this::check;

    LibraryWatch(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    void start() {
        if (obs != null) return;
        obs = new ContentObserver(kit.ui) {
            @Override public void onChange(boolean selfChange) { changed(); }
        };
        try { ma.getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, obs); }
        catch (Throwable t) { AppLog.w("LibraryWatch/register", t); obs = null; }
        AppExecutors.bg().execute(() -> lastSig = signature());   // baseline for the first change
    }

    void stop() {
        kit.ui.removeCallbacks(run);
        if (obs == null) return;
        try { ma.getContentResolver().unregisterContentObserver(obs); } catch (Throwable t) { AppLog.w("LibraryWatch/unregister", t); }
        obs = null;
    }

    void onResume() { resumed = true; if (pending) { pending = false; schedule(); } }
    void onPause() { resumed = false; }

    void changed() {
        if (!resumed) { pending = true; return; }
        schedule();
    }

    private void schedule() {
        long now = SystemClock.uptimeMillis();
        kit.ui.removeCallbacks(run);
        kit.ui.postDelayed(run, Math.max(0, gate.dueAt(now) - now));
    }

    private void check() {
        if (!resumed) { pending = true; return; }
        if (!ma.libraryLoader.has(ma.libraryLoader.audioPerm())) return;
        gate.ran(SystemClock.uptimeMillis());
        AppExecutors.bg().execute(() -> {
            long s = signature();
            if (s == lastSig) return;
            lastSig = s;
            kit.ui.post(() -> { if (!ma.isFinishing()) { AppLog.i(ma, "library changed: rescanning"); ma.libraryLoader.loadLocal(); } });
        });
    }

    private long signature() {
        long acc = 0;
        try (Cursor c = ma.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATE_MODIFIED}, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null)) {
            if (c != null) while (c.moveToNext()) acc = Gate.sig(acc, c.getLong(0), c.getLong(1));
        } catch (Throwable t) { AppLog.w("LibraryWatch/signature", t); return Long.MAX_VALUE - SystemClock.uptimeMillis(); }
        return acc;
    }
}
