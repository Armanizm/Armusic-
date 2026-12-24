package com.arman.musicplayer;

import org.json.JSONObject;

/** v10.0: song recognition upload (AudD), moved out of MainActivity. */
final class Identify {
    private Identify() {}

    /** v28.0: the whole search (both tries, DNS included) never takes longer than this. */
    static long deadlineMs = 40000;
    /** The recognition endpoint (tests point it at a local server). */
    static String endpoint = "https://api.audd.io/";
    private static long now() { return System.nanoTime() / 1000000L; }
    /** v28.0: bumped by {@link #cancel()}; a recording or search started under an older value stops and is ignored. */
    static final java.util.concurrent.atomic.AtomicInteger GEN = new java.util.concurrent.atomic.AtomicInteger();

    static final class Cancelled extends Exception { Cancelled() { super("cancelled"); } }

    /** Stops the recording or search in progress (the Stop tap). */
    static void cancel() { GEN.incrementAndGet(); }

    /** Up to two tries inside one hard deadline: weak mobile connections often drop the first upload,
     *  and a filtered network can hang a request (even its DNS lookup) far past the socket timeouts. */
    static String post(byte[] wav, String key) throws Exception { return post(wav, key, GEN.get()); }

    static String post(final byte[] wav, String key, int gen) throws Exception {
        final String k = key == null ? "" : key.trim();
        final long end = now() + deadlineMs;
        Exception last = new java.io.IOException("timeout");
        for (int i = 0; i < 2; i++) {
            long left = end - now();
            if (left < 3000 || GEN.get() != gen) break;
            final java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection> conn = new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.FutureTask<String> ft = new java.util.concurrent.FutureTask<>(() -> once(wav, k, conn));
            Thread t = new Thread(ft, "audd"); t.setDaemon(true); t.start();
            try {
                long waited = 0;   // wake every half second so a Stop tap ends the wait at once
                while (true) {
                    try { return ft.get(Math.min(500, left - waited), java.util.concurrent.TimeUnit.MILLISECONDS); }
                    catch (java.util.concurrent.TimeoutException te) {
                        waited += 500;
                        if (GEN.get() != gen) throw new Cancelled();
                        if (waited >= left) throw new java.io.IOException("timeout");
                    }
                }
            } catch (java.util.concurrent.ExecutionException ee) {
                Throwable c = ee.getCause();
                if (!(c instanceof java.io.IOException)) throw c instanceof Exception ? (Exception) c : new Exception(c);
                last = (java.io.IOException) c;
            } catch (java.io.IOException te) {
                last = te;
                if ("timeout".equals(te.getMessage())) { abort(conn, ft); break; }   // out of time: no second try
            } catch (Cancelled ce) { abort(conn, ft); throw ce; }
            if (GEN.get() != gen) throw new Cancelled();
            try { Thread.sleep(Math.min(1200, Math.max(0, end - now() - 3000))); } catch (InterruptedException ie) { break; }
        }
        if (GEN.get() != gen) throw new Cancelled();
        throw last;
    }

    private static void abort(java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection> conn, java.util.concurrent.FutureTask<String> ft) {
        java.net.HttpURLConnection c = conn.get();
        if (c != null) try { c.disconnect(); } catch (Exception ignored) { }
        ft.cancel(true);
    }

    static String once(byte[] wav, String key) throws Exception { return once(wav, key, new java.util.concurrent.atomic.AtomicReference<>()); }

    static String once(byte[] wav, String key, java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection> holder) throws Exception {
        String bd = "----Armusic" + System.currentTimeMillis();
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(endpoint).openConnection();
        holder.set(c);
        c.setConnectTimeout(12000); c.setReadTimeout(25000);
        c.setDoOutput(true); c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + bd);
        c.setRequestProperty("User-Agent", "Armusic (Android)");
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        StringBuilder head = new StringBuilder();
        if (!key.isEmpty()) head.append("--").append(bd).append("\r\nContent-Disposition: form-data; name=\"api_token\"\r\n\r\n").append(key).append("\r\n");
        head.append("--").append(bd).append("\r\nContent-Disposition: form-data; name=\"return\"\r\n\r\ndeezer,apple_music\r\n");
        head.append("--").append(bd).append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"clip.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
        bo.write(head.toString().getBytes("UTF-8"));
        bo.write(wav);
        bo.write(("\r\n--" + bd + "--\r\n").getBytes("UTF-8"));
        byte[] body = bo.toByteArray();
        c.setFixedLengthStreamingMode(body.length);   // v28.0: sent as it goes, so a stalled upload hits the timeouts
        try (java.io.OutputStream os = c.getOutputStream()) { os.write(body); }
        int http = c.getResponseCode();   // v28.0: a refused or filtered request no longer reads as "no connection"
        if (http != 200) { c.disconnect(); throw new java.io.IOException("http " + http); }
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder(); String line;
            while ((line = r.readLine()) != null) sb.append(line);
            String reply = sb.toString().trim();
            if (!reply.startsWith("{")) throw new java.io.IOException("blocked");   // a filter or captive page answered instead
            return reply;
        } finally { c.disconnect(); }
    }

    static final int[] SOURCES = {android.media.MediaRecorder.AudioSource.MIC, android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION,
            android.media.MediaRecorder.AudioSource.CAMCORDER, android.media.MediaRecorder.AudioSource.DEFAULT};
    /** Loudest 16-bit sample below this means the phone handed over silence (mic blocked in quick settings, or muted). */
    static final int SILENT_PEAK = 60;

    /** v28.0: the microphone could not be opened, or gave only silence. */
    static final class MicException extends Exception {
        static final String BUSY = "busy", SILENT = "silent";
        MicException(String kind) { super(kind); }
    }

    /** Loudest absolute sample in 16-bit little-endian PCM. Pure. */
    static int peak(byte[] pcm, int len) {
        int p = 0;
        for (int i = 0; i + 1 < len; i += 2) {
            int v = Math.abs((short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8)));
            if (v > p) p = v;
        }
        return p;
    }

    static byte[] record(int seconds) throws Exception { return record(seconds, GEN.get()); }

    static byte[] record(int seconds, int gen) throws Exception {
        // v17.5: the mic permission can be revoked while the app runs; fail cleanly instead of a SecurityException deep in AudioRecord
        android.content.Context ctx = AppLog.app;
        if (ctx != null && ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Microphone permission not granted");
        int rate = 16000;
        int min = android.media.AudioRecord.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
        int total = rate * 2 * seconds;
        byte[] pcm = new byte[total];
        int got = 0;
        // v28.0: some phones refuse one source while another app or call holds it; try the next one before giving up
        for (int src : SOURCES) {
            android.media.AudioRecord rec;
            try { rec = new android.media.AudioRecord(src, rate, android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate)); }
            catch (IllegalArgumentException | UnsupportedOperationException e) { continue; }
            try {
                if (rec.getState() != android.media.AudioRecord.STATE_INITIALIZED) continue;
                rec.startRecording();
                if (rec.getRecordingState() != android.media.AudioRecord.RECORDSTATE_RECORDING) continue;
                while (got < total && GEN.get() == gen) { int n = rec.read(pcm, got, Math.min(4096, total - got)); if (n <= 0) break; got += n; }
            } catch (IllegalStateException e) { AppLog.w("Identify/record src " + src, e); continue;
            } finally { try { rec.stop(); } catch (Exception ignored) { } rec.release(); }
            if (got > 0) break;
        }
        if (GEN.get() != gen) throw new Cancelled();
        if (got < rate) throw new MicException(MicException.BUSY);   // under half a second: the mic never really opened
        if (peak(pcm, got) < SILENT_PEAK) throw new MicException(MicException.SILENT);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + got).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")); b.putInt(36 + got); b.put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")); b.putInt(16); b.putShort((short) 1); b.putShort((short) 1);
        b.putInt(rate); b.putInt(rate * 2); b.putShort((short) 2); b.putShort((short) 16);
        b.put("data".getBytes("US-ASCII")); b.putInt(got); b.put(pcm, 0, got);
        return b.array();
    }


    /** Record, send, and return AudD's result. Throws IllegalStateException("901"/"900"/"0") for service errors, null when nothing matched. */
    static org.json.JSONObject listen(android.content.Context c, int seconds) throws Exception { return listen(c, seconds, null); }

    /** v28.0: the in-app page and the floating mic share this path; {@code recorded} runs between recording and upload. */
    static org.json.JSONObject listen(android.content.Context c, int seconds, Runnable recorded) throws Exception {
        int gen = GEN.get();
        byte[] wav = record(seconds, gen);
        if (recorded != null) recorded.run();
        String key = c.getSharedPreferences("keys", android.content.Context.MODE_PRIVATE).getString("audd", "");
        org.json.JSONObject o = new org.json.JSONObject(post(wav, key, gen));
        if ("error".equals(o.optString("status"))) {
            org.json.JSONObject e = o.optJSONObject("error");
            throw new IllegalStateException(String.valueOf(e == null ? 0 : e.optInt("error_code")));
        }
        return o.optJSONObject("result");
    }

    /** Keep a found song in the Identify history and teach the taste model (same as the in-app page). */
    static void remember(android.content.Context c, org.json.JSONObject r) {
        try {
            android.content.SharedPreferences prefs = c.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE);
            String title = r.optString("title"), artist = r.optString("artist"), link = r.optString("song_link", "");
            String art = idArt(r), prev = idPreview(r);
            org.json.JSONArray h = new org.json.JSONArray(prefs.getString("identHist", "[]"));
            org.json.JSONObject e = new org.json.JSONObject();
            e.put("title", title); e.put("artist", artist); e.put("album", r.optString("album"));
            if (art != null) e.put("art", art);
            if (prev != null) e.put("preview", prev);
            e.put("song_link", link); e.put("at", System.currentTimeMillis());
            org.json.JSONArray nh = new org.json.JSONArray(); nh.put(e);
            for (int i = 0; i < h.length() && nh.length() < 50; i++) nh.put(h.get(i));
            prefs.edit().putString("identHist", nh.toString()).apply();
            PlayerService.Track t = new PlayerService.Track(title, artist, link.startsWith("http") ? link : "https://audd.io/#" + Taste.songId(artist, title), false);
            t.artist = artist; t.source = "Identified";
            Taste.onlineSignal(c, t, 2);
            findOnline(c, title, artist, e.optLong("at"));
        } catch (Exception e) { AppLog.w(c, "Identify.remember", e); }
    }

    // ------------------------------------------------------------ v11.0 Identified playlist
    /** MainActivity sets this to reload its playlists when a found song was added. Called on any thread. */
    static volatile Runnable onMatch;
    static final String PLAYLIST = "Identified";

    /** Looks for the full song on Audius and Jamendo in the background; a close match goes into the "Identified" playlist and the history entry. */
    static void findOnline(android.content.Context ctx, final String title, final String artist, final long at) { findOnline(ctx, title, artist, at, PLAYLIST); }
    static void findOnline(android.content.Context ctx, final String title, final String artist, final long at, final String list) {
        if (title == null || title.isEmpty()) return;
        final android.content.Context c = ctx.getApplicationContext();
        AppExecutors.bg().execute(() -> {
            try {
                PlayerService.Track m = match(c, title, artist);
                if (m == null) return;
                synchronized (Identify.class) {
                    addToPlaylist(c, m, list);
                    android.content.SharedPreferences prefs = c.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE);
                    org.json.JSONArray h = new org.json.JSONArray(prefs.getString("identHist", "[]"));
                    for (int i = 0; i < h.length(); i++) {
                        org.json.JSONObject e = h.optJSONObject(i);
                        if (e != null && e.optLong("at") == at) {
                            java.util.List<PlayerService.Track> one = new java.util.ArrayList<>();
                            one.add(m);
                            e.put("match", PlayerService.tracksToJson(one).getJSONObject(0));
                            break;
                        }
                    }
                    prefs.edit().putString("identHist", h.toString()).apply();
                }
                Runnable r = onMatch;
                if (r != null) r.run();
            } catch (Exception e) { AppLog.w(c, "Identify.findOnline", e); }
        });
    }

    static boolean same(String a, String b) {
        String x = MainActivity.normTitle(a), y = MainActivity.normTitle(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || (Math.min(x.length(), y.length()) >= 5 && (x.startsWith(y) || y.startsWith(x))));
    }

    static PlayerService.Track match(android.content.Context c, String title, String artist) {
        String q = java.net.URLEncoder.encode((artist == null ? "" : Taste.firstArtist(artist) + " ") + title);
        // Audius (full length)
        try {
            org.json.JSONArray arr = new org.json.JSONObject(Net.get("https://api.audius.co/v1/tracks/search?query=" + q + "&limit=10&app_name=Armusic")).optJSONArray("data");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                if (!o.optBoolean("is_streamable", true)) continue;
                String a = o.optJSONObject("user") != null ? o.getJSONObject("user").optString("name") : "";
                if (!same(o.optString("title"), title) || !Taste.close(a, artist)) continue;
                long dur = o.optLong("duration") * 1000;
                String base = "https://api.audius.co/v1/tracks/" + o.optString("id");
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), a + " • " + MainActivity.fmt(dur), base + "/stream?app_name=Armusic", false);
                org.json.JSONObject aw = o.optJSONObject("artwork");
                if (aw != null) t.art = aw.optString("480x480", null);
                t.artist = a; t.duration = dur; t.source = "Audius";
                if (o.optBoolean("is_downloadable")) t.downloadUrl = base + "/download?app_name=Armusic";
                return t;
            }
        } catch (Exception e) { AppLog.w(c, "Identify Audius", e); }
        // Jamendo (through Openverse, no key needed)
        try {
            org.json.JSONArray arr = new org.json.JSONObject(Net.get("https://api.openverse.org/v1/audio/?source=jamendo&page_size=10&q=" + q)).optJSONArray("results");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                String u = o.optString("url"), a = o.optString("creator");
                if (!u.startsWith("http") || !same(o.optString("title"), title) || !Taste.close(a, artist)) continue;
                long dur = o.optLong("duration");
                PlayerService.Track t = new PlayerService.Track(o.optString("title"), a + (dur > 0 ? " • " + MainActivity.fmt(dur) : ""), u, false);
                t.art = o.optString("thumbnail", null);
                t.artist = a; t.duration = dur; t.source = "Jamendo"; t.downloadUrl = u;
                return t;
            }
        } catch (Exception e) { AppLog.w(c, "Identify Jamendo", e); }
        return null;
    }

    /** Adds to the "Identified" playlist kept in the store (same format MainActivity saves). */
    static final Object PL_LOCK = new Object();
    static void addToPlaylist(android.content.Context c, PlayerService.Track t) throws Exception { addToPlaylist(c, t, PLAYLIST); }
    static void addToPlaylist(android.content.Context c, PlayerService.Track t, String list) throws Exception {
        synchronized (PL_LOCK) { addToPlaylist0(c, t, list); }
        // v11.2: the open app reloads, so its next save doesn't overwrite the new song
        if (PlayerService.listener instanceof MainActivity) {
            final MainActivity m = (MainActivity) PlayerService.listener;
            m.runOnUiThread(m::loadPlaylists);
        }
    }
    static void addToPlaylist0(android.content.Context c, PlayerService.Track t, String list) throws Exception {
        org.json.JSONArray arr = new org.json.JSONArray(Store.get(c, "ui/playlists", "[]"));
        org.json.JSONObject pl = null;
        for (int i = 0; i < arr.length(); i++) { org.json.JSONObject o = arr.getJSONObject(i); if (list.equalsIgnoreCase(o.optString("name"))) { pl = o; break; } }
        if (pl == null) { pl = new org.json.JSONObject(); pl.put("name", list); pl.put("tracks", new org.json.JSONArray()); arr.put(pl); }
        org.json.JSONArray tr = pl.optJSONArray("tracks");
        if (tr == null) { tr = new org.json.JSONArray(); pl.put("tracks", tr); }
        for (int i = 0; i < tr.length(); i++) if (t.uri.equals(tr.getJSONObject(i).optString("uri"))) return;
        java.util.List<PlayerService.Track> one = new java.util.ArrayList<>();
        one.add(t);
        tr.put(PlayerService.tracksToJson(one).getJSONObject(0));
        Store.put(c, "ui/playlists", arr.toString());
    }

    static String errText(Exception e) {
        if (e instanceof IllegalStateException) {
            String m = e.getMessage();
            return "901".equals(m) ? "Today's free searches are used up. Add a free AudD token in Settings for more."
                : "900".equals(m) ? "The AudD token in Settings isn't valid" : "The recognition service had a problem. Try again.";
        }
        if (e instanceof SecurityException) return "Microphone access is needed to identify songs";
        if (e instanceof MicException) return MicException.SILENT.equals(e.getMessage())
                ? "Didn't hear anything. Check that microphone access isn't turned off in quick settings, then try again."
                : "Couldn't open the microphone. Another app or a call may be using it.";
        if (e instanceof Cancelled) return "Stopped";
        if (e instanceof java.net.SocketTimeoutException || (e instanceof java.io.IOException && "timeout".equals(e.getMessage())))
            return "The recognition service didn't answer in time. Try again, or use another connection or VPN.";
        if (e instanceof org.json.JSONException) return "The recognition service couldn't be reached from this network. Try another connection or VPN.";
        if (e instanceof java.io.IOException) {
            String m = String.valueOf(e.getMessage());
            if (m.equals("blocked") || m.startsWith("http ")) return "The recognition service couldn't be reached from this network. Try another connection or VPN.";
        }
        return "No connection to the recognition service. Check your internet or VPN.";
    }

    /** v26.3 (from MainActivity): the best cover and preview a match result offers. */
    static String idArt(JSONObject r) {
        JSONObject am = r.optJSONObject("apple_music");
        if (am != null && am.optJSONObject("artwork") != null) {
            String u = am.optJSONObject("artwork").optString("url", "");
            if (!u.isEmpty()) return u.replace("{w}", "400").replace("{h}", "400");
        }
        JSONObject dz = r.optJSONObject("deezer");
        if (dz != null && dz.optJSONObject("album") != null) { String u = dz.optJSONObject("album").optString("cover_medium", ""); if (!u.isEmpty()) return u; }
        return r.optString("art", null);
    }

    static String idPreview(JSONObject r) {
        JSONObject dz = r.optJSONObject("deezer");
        if (dz != null && !dz.optString("preview", "").isEmpty()) return dz.optString("preview");
        JSONObject am = r.optJSONObject("apple_music");
        if (am != null && am.optJSONArray("previews") != null && am.optJSONArray("previews").length() > 0)
            return am.optJSONArray("previews").optJSONObject(0).optString("url", null);
        return r.optString("preview", null);
    }
}
