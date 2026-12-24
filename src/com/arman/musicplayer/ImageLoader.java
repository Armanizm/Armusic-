package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ImageLoader {
    static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(cacheBytes()) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    /** v22.6: at most 24 MB, and never more than an eighth of what the phone lets the app use (older phones ran out). */
    static int cacheBytes() {
        long max = Runtime.getRuntime().maxMemory();
        return (int) Math.max(4L * 1024 * 1024, Math.min(24L * 1024 * 1024, max / 8));
    }

    /** v22.6: Android asked for memory back. Covers on screen stay, the rest are dropped; they come back from disk. */
    static void trim(int level) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
                || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) cache.evictAll();
        else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) cache.trimToSize(cache.maxSize() / 4);
        else if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) cache.trimToSize(cache.maxSize() / 2);
    }

    /** v25.1: covers that had no picture, with when that was seen. Forgotten after a while, so a passing failure
     *  (no network, low memory, storage still mounting) no longer hides covers until the app restarts. */
    static final java.util.Map<String, Long> missing = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    static final long MISSING_LOCAL_MS = 5 * 60_000L, MISSING_WEB_MS = 60_000L;
    static final int THREADS = 3;
    static final long STUCK_MS = 25_000L;

    /**
     * v26.0: covers on the phone and covers from the web get their own threads, so a slow server can never hold up
     * the Library's covers. Each set of threads keeps its own busy count: before, threads replaced after a hang
     * still counted down the new count when they finally ended, it went below zero, and the next hang was never
     * noticed, so every cover stayed blank until the app was restarted.
     */
    static final class Lane {
        final String name; final int threads;
        volatile ExecutorService pool;
        volatile java.util.concurrent.atomic.AtomicInteger busy = new java.util.concurrent.atomic.AtomicInteger();
        volatile long lastProgress = System.currentTimeMillis();
        Lane(String name, int threads) { this.name = name; this.threads = threads; pool = newPool(name, threads); }
    }
    // v22.3: covers decode on low-priority threads, so they never take CPU from scrolling (Exynos S21 FE lagged)
    static final Lane LOCAL = new Lane("art", THREADS), WEB = new Lane("art-web", 2);

    /** Web covers go to their own threads. Pure. */
    static boolean isWeb(String src) { return src != null && (src.startsWith("http") || src.startsWith(COLLAGE) && src.contains("http")); }

    static ExecutorService newPool(String name, int threads) {
        return Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(() -> { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run(); }, name);
            t.setDaemon(true);
            return t;
        });
    }

    static boolean isMissing(String src) {
        Long at = missing.get(src);
        if (at == null) return false;
        if (stillMissing(src, at, System.currentTimeMillis())) return true;
        missing.remove(src);
        return false;
    }

    static void markMissing(String src) { missing.put(src, System.currentTimeMillis()); }

    /** Is a "no picture" mark still fresh? Web covers are retried sooner than covers on the phone. Pure. */
    static boolean stillMissing(String src, long markedAt, long now) {
        long ttl = src != null && src.contains("http") ? MISSING_WEB_MS : MISSING_LOCAL_MS;
        return now >= markedAt && now - markedAt < ttl;
    }

    /** Are all decode threads busy with no finished work for a long time (a file or server that never answers)? Pure. */
    static boolean stuck(int busy, int threads, long lastProgress, long now) {
        return busy >= threads && now - lastProgress > STUCK_MS;
    }

    /** v25.1: when every cover thread hangs, start fresh threads so covers come back without a restart. */
    static void unstick(Lane l) {
        if (!stuck(l.busy.get(), l.threads, l.lastProgress, System.currentTimeMillis())) return;
        AppLog.w("ImageLoader", new IllegalStateException(l.name + " threads stuck; starting fresh ones"));
        ExecutorService old = l.pool;
        l.busy = new java.util.concurrent.atomic.AtomicInteger();   // the old threads keep counting on their own counter
        l.pool = newPool(l.name, l.threads);
        l.lastProgress = System.currentTimeMillis();
        synchronized (inFlight) { inFlight.clear(); }
        try { old.shutdownNow(); } catch (Throwable t) { AppLog.w("ImageLoader/unstick", t); }
    }

    /** Runs a cover job, keeping count of busy threads and when work last finished. */
    static void run(String src, Runnable job) {
        final Lane l = isWeb(src) ? WEB : LOCAL;
        unstick(l);
        final java.util.concurrent.atomic.AtomicInteger busy = l.busy;
        try {
            l.pool.execute(() -> {
                busy.incrementAndGet();
                try { job.run(); }
                catch (Throwable t) { AppLog.w("ImageLoader/job", t); }
                finally { busy.decrementAndGet(); if (busy == l.busy) l.lastProgress = System.currentTimeMillis(); }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // the threads were just replaced: hand it to the fresh ones
            try { l.pool.execute(job); } catch (Throwable t) { AppLog.w("ImageLoader/run", t); }
        }
    }

    /** A job cut off when its threads were replaced: its empty result is not "no picture". */
    static void markMissingIfReal(String src) { if (!Thread.currentThread().isInterrupted()) markMissing(src); }

    /** Low memory while decoding: drop half the cache so the next try fits. */
    static void lowMemory() { try { cache.trimToSize(cache.maxSize() / 2); } catch (Throwable ignored) { /* nothing more to free */ } }
    /** v22.3: one decode per cover at a time; rows asking for a cover already on its way just wait for it. */
    static final java.util.Map<String, java.util.List<Callback>> inFlight = new java.util.HashMap<>();
    static final Handler ui = new Handler(Looper.getMainLooper());

    public interface Callback { void done(Bitmap b); }

    /** Loads art into the view; shows placeholder (resource) when missing. */
    public static void load(Context c, String src, ImageView v, int placeholder, int size) {
        load(c, src, v, null, placeholder, size);
    }

    /** v24.5: the same with a drawn placeholder (a monogram tile); ph null = the resource. */
    static void load(Context c, String src, ImageView v, android.graphics.drawable.Drawable ph, int placeholder, int size) {
        v.setTag(src);
        if (src == null) { SHOWN.remove(v); if (ph != null) v.setImageDrawable(ph); else v.setImageResource(placeholder); return; }
        CoverStats.asked();
        Bitmap b = cache.get(src + size);
        if (b != null) { CoverStats.instant(); show(v, src, b); return; }
        // v27.7: the same cover asked again for the same view (a list refresh, a rebind) keeps the picture it already
        // shows while the new size loads, instead of flashing the placeholder: the blank-cover blink.
        if (src.equals(SHOWN.get(v))) CoverStats.keptOnRebind();
        else { SHOWN.remove(v); if (ph != null) v.setImageDrawable(ph); else v.setImageResource(placeholder); }
        if (isMissing(src)) return;
        // v22.3: a row that scrolled away and now shows another song doesn't decode the old cover any more
        final java.lang.ref.WeakReference<ImageView> ref = new java.lang.ref.WeakReference<>(v);
        final long t0 = android.os.SystemClock.uptimeMillis();
        fetch(c, src, size, () -> { ImageView w = ref.get(); return w != null && src.equals(w.getTag()); }, bmp -> {
            ImageView w = ref.get();
            if (w != null && src.equals(w.getTag()) && bmp != null) { show(w, src, bmp); CoverStats.late(android.os.SystemClock.uptimeMillis() - t0); }
            else if (bmp != null) CoverStats.stale();
        });
    }

    /** Views showing a loaded cover, and which one: a weak map, so a dropped row leaves nothing behind. UI thread only. */
    static final java.util.Map<ImageView, String> SHOWN = new java.util.WeakHashMap<>();

    private static void show(ImageView v, String src, Bitmap b) { v.setImageBitmap(b); SHOWN.put(v, src); }

    interface Wanted { boolean still(); }

    private static void fetch(Context c, String src, int size, Wanted wanted, Callback cb) {
        final String key = src + size;
        Bitmap cached = cache.get(key);
        if (cached != null) { cb.done(cached); return; }
        final java.util.List<Callback> mine;
        synchronized (inFlight) {
            java.util.List<Callback> q = inFlight.get(key);
            if (q != null) { q.add(cb); return; }
            mine = new java.util.ArrayList<>(); mine.add(cb); inFlight.put(key, mine);
        }
        final Context app = c.getApplicationContext();
        run(src, () -> {
            Bitmap res = null; boolean skipped = false;
            boolean anyoneElse;
            synchronized (inFlight) { java.util.List<Callback> q = inFlight.get(key); anyoneElse = q != null && q.size() > 1; }
            if (!anyoneElse && wanted != null && !ui_wanted(wanted)) skipped = true;
            else {
                try {
                    res = cache.get(key);
                    if (res == null) {
                        res = decode(app, src, size);
                        if (res != null) cache.put(key, res); else markMissingIfReal(src);
                    }
                } catch (OutOfMemoryError oom) { lowMemory(); AppLog.w("ImageLoader/fetch oom", oom); }   // v25.1: not "missing", try again later
                catch (Throwable t) { AppLog.w("ImageLoader/fetch", t); }
            }
            final Bitmap out = res; final boolean dropped = skipped;
            ui.post(() -> {
                java.util.List<Callback> q;
                // v26.0: only our own waiting list; after a thread reset the key may belong to a newer request
                synchronized (inFlight) { q = inFlight.get(key) == mine ? inFlight.remove(key) : mine; }
                if (q == null) return;
                if (dropped && q.size() > 1) {   // someone asked for it again while it was being skipped
                    final java.util.List<Callback> again = q.subList(1, q.size());
                    for (Callback k : new java.util.ArrayList<>(again)) fetch(app, src, size, null, k);
                    q = q.subList(0, 1);
                }
                for (Callback k : q) try { k.done(dropped ? null : out); } catch (Throwable t) { AppLog.w("ImageLoader/done", t); }
            });
        });
    }

    /** The view's tag is only ever set on the UI thread; reading a String reference from here is safe enough to skip work. */
    private static boolean ui_wanted(Wanted w) { try { return w.still(); } catch (Throwable t) { return true; } }

    public static void get(Context c, String src, int size, Callback cb) {
        if (src == null) { cb.done(null); return; }
        Bitmap cached = cache.get(src + size);
        if (cached != null) { cb.done(cached); return; }
        final Context app = c.getApplicationContext();
        run(src, () -> {
            Bitmap r = null;
            try {
                r = decode(app, src, size);
                if (r != null) cache.put(src + size, r); else markMissingIfReal(src);
            } catch (OutOfMemoryError oom) { lowMemory(); AppLog.w("ImageLoader/get oom", oom); }
            catch (Throwable t) { AppLog.w("ImageLoader/get", t); }
            final Bitmap res = r;
            ui.post(() -> cb.done(res));
        });
    }

    /**
     * Decodes art. A source may be a chain "a|b|c": each is tried in order and the first
     * usable picture wins. "embed:<uri>" reads the picture embedded in that exact file only,
     * so one song's cover can never leak onto another song from the same folder or album.
     * Pictures that fail to decode or are tiny (broken tags) are skipped.
     */
    /** v25.7: a 2×2 cover from four songs' covers, for playlists. */
    static final String COLLAGE = "collage:";
    static final char SEP = '\u0001';

    /** Up to four different covers of [tracks] → a collage source; fewer than four → the first cover. Pure. */
    static String collageSrc(java.util.List<PlayerService.Track> tracks) {
        if (tracks == null || tracks.isEmpty()) return null;
        java.util.LinkedHashSet<String> arts = new java.util.LinkedHashSet<>();
        for (PlayerService.Track t : tracks) {
            if (t != null && t.art != null && !t.art.isEmpty() && t.art.indexOf(SEP) < 0) arts.add(t.art);
            if (arts.size() == 4) break;
        }
        if (arts.size() < 4) return tracks.get(0).art;
        StringBuilder b = new StringBuilder(COLLAGE);
        int i = 0;
        for (String a : arts) { if (i++ > 0) b.append(SEP); b.append(a); }
        return b.toString();
    }

    static Bitmap collage(Context app, String src, int size) {
        String[] parts = src.substring(COLLAGE.length()).split(String.valueOf(SEP));
        if (parts.length < 4) return parts.length > 0 ? decode(app, parts[0], size) : null;
        int s = Math.max(64, Math.min(size, 512)), h = s / 2;
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(out);
        cv.drawColor(0xFF26262E);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        int got = 0;
        for (int i = 0; i < 4; i++) {
            Bitmap b = null;
            try { b = cache.get(parts[i] + h); if (b == null) b = decode(app, parts[i], h); } catch (Throwable t) { AppLog.w("ImageLoader/collage", t); }
            if (b == null) continue;
            got++;
            int bw = b.getWidth(), bh = b.getHeight(), m = Math.min(bw, bh);
            android.graphics.Rect from = new android.graphics.Rect((bw - m) / 2, (bh - m) / 2, (bw - m) / 2 + m, (bh - m) / 2 + m);
            int x = (i % 2) * h, y = (i / 2) * h;
            cv.drawBitmap(b, from, new android.graphics.Rect(x, y, x + h, y + h), p);
        }
        if (got == 0) { out.recycle(); return null; }
        return out;
    }

    public static Bitmap decode(Context app, String src, int size) {
        if (src == null) return null;
        if (src.startsWith(COLLAGE)) return collage(app, src, size);   // v25.7 playlist covers
        for (String one : src.split("\\|")) {
            if (one.isEmpty()) continue;
            Bitmap bmp = null;
            try {
                byte[] data = null;
                if (one.startsWith("embed:")) {
                    // v22.4: the small cover is kept on disk, so the next launch doesn't open every song file again while scrolling
                    java.io.File thumb = size <= 400 ? diskFile(app, one + "@" + size + "#" + stamp(app, one.substring(6))) : null;
                    if (thumb != null && thumb.exists()) {
                        if (thumb.length() == 0) continue;   // this song has no picture of its own: skip straight to the next source
                        bmp = BitmapFactory.decodeFile(thumb.getPath());
                        if (bmp != null) return bmp;
                    }
                    android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                    try {
                        r.setDataSource(app, Uri.parse(one.substring(6)));
                        data = r.getEmbeddedPicture();
                    } finally { try { r.release(); } catch (Throwable ignored) { AppLog.w("ImageLoader/decode", ignored); } }
                    if (thumb != null) {
                        Bitmap made = data != null && data.length > 200 ? fromBytes(data, size) : null;
                        saveThumb(app, thumb, made);
                        if (made != null) return made;
                        continue;
                    }
                } else if (one.startsWith("thumb:")) {
                    if (android.os.Build.VERSION.SDK_INT >= 29)
                        bmp = app.getContentResolver().loadThumbnail(Uri.parse(one.substring(6)), new android.util.Size(size, size), null);
                } else data = read(app, one);
                if (data != null && data.length > 200) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    if (o.outWidth >= 48 && o.outHeight >= 48 && o.outWidth <= o.outHeight * 4 && o.outHeight <= o.outWidth * 4) {
                        int s = 1;
                        while (o.outWidth / (s * 2) >= size && o.outHeight / (s * 2) >= size) s *= 2;
                        o = new BitmapFactory.Options();
                        o.inSampleSize = s;
                        bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                        // v22.3: scale down to the size asked for, so the memory cache keeps two to three times more covers
                        if (bmp != null && Math.min(bmp.getWidth(), bmp.getHeight()) > size * 3 / 2) {
                            float k = (float) size / Math.min(bmp.getWidth(), bmp.getHeight());
                            Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * k)), Math.max(1, Math.round(bmp.getHeight() * k)), true);
                            if (sc != bmp) { bmp.recycle(); bmp = sc; }
                        }
                    }
                }
                if (bmp != null && (bmp.getWidth() < 24 || bmp.getHeight() < 24)) bmp = null;
            } catch (OutOfMemoryError oom) { throw oom; }   // v25.1: low memory is not "no picture"
            catch (Throwable ignored) { bmp = null; }
            if (bmp != null) return bmp;
        }
        return null;
    }

    /** When the song file last changed and its size, so an edited cover or tag gets a fresh thumbnail. "0" when unknown. */
    static String stamp(Context c, String uri) {
        if (!uri.startsWith("content:")) {
            java.io.File f = new java.io.File(uri.startsWith("file:") ? Uri.parse(uri).getPath() : uri);
            return f.lastModified() + "_" + f.length();
        }
        try (android.database.Cursor q = c.getContentResolver().query(Uri.parse(uri),
                new String[]{android.provider.MediaStore.MediaColumns.DATE_MODIFIED, android.provider.MediaStore.MediaColumns.SIZE}, null, null, null)) {
            if (q != null && q.moveToFirst()) return q.getLong(0) + "_" + q.getLong(1);
        } catch (Throwable t) { AppLog.w("ImageLoader/stamp", t); }
        return "0";
    }

    /** Decodes picture bytes near the size asked for; null for broken, tiny or oddly shaped pictures. */
    static Bitmap fromBytes(byte[] data, int size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth < 48 || o.outHeight < 48 || o.outWidth > o.outHeight * 4 || o.outHeight > o.outWidth * 4) return null;
        int s = 1;
        while (o.outWidth / (s * 2) >= size && o.outHeight / (s * 2) >= size) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (bmp != null && Math.min(bmp.getWidth(), bmp.getHeight()) > size * 3 / 2) {
            float k = (float) size / Math.min(bmp.getWidth(), bmp.getHeight());
            Bitmap sc = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * k)), Math.max(1, Math.round(bmp.getHeight() * k)), true);
            if (sc != bmp) { bmp.recycle(); bmp = sc; }
        }
        if (bmp != null && (bmp.getWidth() < 24 || bmp.getHeight() < 24)) return null;
        return bmp;
    }

    /** Writes the small cover (or an empty file meaning "no picture") through a temp file, so a half-written one is never read. */
    static void saveThumb(Context c, java.io.File f, Bitmap b) {
        java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
            if (b != null) b.compress(Bitmap.CompressFormat.JPEG, 88, out);
        } catch (Throwable t) { AppLog.w("ImageLoader/saveThumb", t); tmp.delete(); return; }
        if (!tmp.renameTo(f)) tmp.delete();
        trimDisk(c);
    }

    /** Art for a song on the phone: its own embedded cover first, then an online cover if one was found. */
    public static String localArt(String uri, String online) {
        return "embed:" + uri + (online != null && online.startsWith("http") ? "|" + online : "");
    }

    static final java.util.Set<String> JUNK = new java.util.HashSet<>(java.util.Arrays.asList(
            "", "unknown album", "<unknown>", "download", "downloads", "music", "audio", "telegram", "telegram audio",
            "whatsapp audio", "bluetooth", "sounds", "media", "songs", "mp3", "0", "sdcard", "emulated"));

    /** True when the album tag looks like a real album rather than a folder name or a placeholder. */
    public static boolean realAlbum(String album, String folder) {
        if (album == null) return false;
        String a = album.trim().toLowerCase(java.util.Locale.ROOT);
        if (JUNK.contains(a)) return false;
        if (folder != null) {
            String f = folder.substring(folder.lastIndexOf('/') + 1).trim().toLowerCase(java.util.Locale.ROOT);
            if (a.equals(f)) return false;
        }
        return true;
    }

    // v14: covers from the internet are kept on disk, so the app doesn't download them again every launch
    static final long DISK_MAX = 60L * 1024 * 1024;
    static volatile long lastTrim = 0;
    static java.io.File diskFile(Context c, String src) {
        java.io.File d = new java.io.File(c.getCacheDir(), "covers");
        if (!d.exists()) d.mkdirs();
        return CacheKey.pick(d, CacheKey.name(src, ".img"), Integer.toHexString(src.hashCode()) + "_" + Integer.toHexString(src.length()) + ".img");
    }
    static void trimDisk(Context c) {
        try {
            if (System.currentTimeMillis() - lastTrim < 10 * 60000L) return;
            lastTrim = System.currentTimeMillis();
            java.io.File[] fs = new java.io.File(c.getCacheDir(), "covers").listFiles();
            if (fs == null) return;
            long tot = 0; for (java.io.File f : fs) tot += f.length();
            if (tot <= DISK_MAX) return;
            java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (java.io.File f : fs) { if (tot <= DISK_MAX * 3 / 4) break; tot -= f.length(); f.delete(); }
        } catch (Throwable t) { AppLog.w("trimDisk", t); }
    }

    static byte[] read(Context c, String src) throws Exception {
        if (src.startsWith("http")) {
            java.io.File f = null;
            try {
                f = diskFile(c, src);
                if (f.exists() && f.length() > 200) {
                    byte[] b = new byte[(int) f.length()];
                    java.io.DataInputStream di = new java.io.DataInputStream(new java.io.FileInputStream(f));
                    try { di.readFully(b); } finally { di.close(); }
                    f.setLastModified(System.currentTimeMillis());
                    return b;
                }
            } catch (Throwable t) { AppLog.w("cover disk read", t); }
            byte[] b = readRaw(c, src);
            if (b != null && b.length > 200 && b.length < 3_000_000 && f != null) {
                try {
                    java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
                    java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
                    try { o.write(b); } finally { o.close(); }
                    tmp.renameTo(f);
                    trimDisk(c);
                } catch (Throwable t) { AppLog.w("cover disk write", t); }
            }
            return b;
        }
        return readRaw(c, src);
    }

    static byte[] readRaw(Context c, String src) throws Exception {
        InputStream in;
        HttpURLConnection con = null;
        if (src.startsWith("http")) {
            con = (HttpURLConnection) new URL(src).openConnection();
            con.setConnectTimeout(10000); con.setReadTimeout(15000);
            con.setInstanceFollowRedirects(true);
            con.setRequestProperty("User-Agent", "Armusic/2.3 (Android)");
            if (con.getResponseCode() >= 400) { con.disconnect(); return null; }
            in = con.getInputStream();
        } else {
            in = c.getContentResolver().openInputStream(Uri.parse(src));
        }
        if (in == null) return null;
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n; int total = 0;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); total += n; if (total > 6_000_000) break; }
            return out.toByteArray();
        } finally { in.close(); if (con != null) con.disconnect(); }
    }
}
