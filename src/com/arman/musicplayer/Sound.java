package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

/**
 * v9.3: listens to the songs themselves, on the phone, no internet.
 * For each local song it decodes ~25 s from the middle and measures
 * energy (loudness), brightness (how much high sound), tempo, pulse (how strong the beat is)
 * and calm (how little the loudness moves). Taste uses these to find songs that SOUND like the ones he loves,
 * even when their tags or genre say nothing.
 */
public class Sound {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("sound", Context.MODE_PRIVATE); }
    static volatile boolean running = false;
    static final int VER = 1;

    /** [energy, brightness, tempoNorm, pulse, calm], each 0..1, or null when not analysed yet. */
    static double[] get(Context c, String uri) {
        String s = p(c).getString(uri, null);
        if (s == null) return null;
        try {
            JSONArray a = new JSONArray(s);
            if (a.length() < 6 || a.optInt(0) != VER) return null;
            double[] v = new double[5];
            for (int i = 0; i < 5; i++) v[i] = a.optDouble(i + 1);
            return v[0] < 0 ? null : v;
        } catch (Exception e) { return null; }
    }

    static double bpm(double[] v) { return 50 + v[2] * 150; }

    static int count(Context c) { return p(c).getAll().size(); }

    static final int BATCH = 20;
    static final long GAP = 15 * 60000L;
    static volatile long lastPass;

    /** v20.5: a new analysis pass may start (none in the last 15 minutes). Pure. */
    static boolean due(long last, long now) { return last <= 0 || now - last >= GAP || now < last; }

    /** Analyse up to [max] songs not done yet, slowly, in the background. */
    static void scan(final Context ctx, final List<PlayerService.Track> lib, final int max) {
        if (running) return;
        long now = System.currentTimeMillis();
        if (!due(lastPass, now)) return;   // v20.5 (M5): auto-rescans don't start a new pass each time
        running = true;
        lastPass = now;
        final Context c = ctx.getApplicationContext();
        final java.util.ArrayList<PlayerService.Track> todo = new java.util.ArrayList<>();
        for (PlayerService.Track t : lib) if (!t.live && t.uri != null && t.uri.startsWith("content:") && !p(c).contains(t.uri)) todo.add(t);
        Thread th = AppExecutors.newThread(() -> {
            try {
                int n = 0;
                android.content.SharedPreferences.Editor ed = p(c).edit(); int pending = 0;   // v20.5 (M5): one write per batch
                for (PlayerService.Track t : todo) {
                    if (n++ >= max) break;
                    double[] v = null;
                    try { v = analyse(c, Uri.parse(t.uri), t.duration); } catch (Throwable ignored) { AppLog.w("Sound/scan", ignored); }
                    JSONArray a = new JSONArray();
                    a.put(VER);
                    try { if (v == null) for (int i = 0; i < 5; i++) a.put(-1); else for (double d : v) a.put(Math.round(d * 1000) / 1000.0); } catch (Exception ignored) { AppLog.w("Sound/scan#2", ignored); }
                    ed.putString(t.uri, a.toString());
                    if (++pending >= BATCH) { ed.apply(); ed = p(c).edit(); pending = 0; }
                    try { Thread.sleep(150); } catch (InterruptedException e) { break; }
                }
                if (pending > 0) ed.apply();
            } finally { running = false; }
        }, "armusic-soundscan");
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    static double[] analyse(Context c, Uri uri, long durMs) throws Exception {
        float[][] r = decode(c, uri, durMs, 25);
        if (r == null) return null;
        int got = (int) r[1][0], sr = (int) r[1][1];
        if (got < sr * 5) return null;
        return features(r[0], got, sr);
    }

    /** v9.4: a short WAV clip from the middle of a local song, for recognition. */
    static byte[] clipWav(Context c, Uri uri, long durMs, int seconds) throws Exception {
        float[][] r = decode(c, uri, durMs, seconds);
        if (r == null) return null;
        int got = (int) r[1][0], sr = (int) r[1][1];
        if (got < sr * 4) return null;
        ByteBuffer b = ByteBuffer.allocate(44 + got * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")); b.putInt(36 + got * 2); b.put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")); b.putInt(16); b.putShort((short) 1); b.putShort((short) 1);
        b.putInt(sr); b.putInt(sr * 2); b.putShort((short) 2); b.putShort((short) 16);
        b.put("data".getBytes("US-ASCII")); b.putInt(got * 2);
        for (int i = 0; i < got; i++) b.putShort((short) Math.max(-32768, Math.min(32767, r[0][i] * 32767)));
        return b.array();
    }

    /** returns {samples, {count, rate}} */
    static float[][] decode(Context c, Uri uri, long durMs, int seconds) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(c, uri, null);
            int ti = -1; MediaFormat f = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat ff = ex.getTrackFormat(i);
                String mime = ff.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { ti = i; f = ff; break; }
            }
            if (ti < 0) return null;
            ex.selectTrack(ti);
            long start = durMs > 90000 ? Math.min(durMs * 3 / 10, 120000) : durMs / 5;
            ex.seekTo(start * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = f.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            dec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            dec.configure(f, null, null, 0);
            dec.start();
            // decimate to ~11 kHz mono floats
            int step = Math.max(1, rate / 11025);
            int sr = rate / step;
            int need = sr * seconds;
            float[] mono = new float[need];
            int got = 0, phase = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false;
            long deadline = System.currentTimeMillis() + 20000;
            while (got < need && System.currentTimeMillis() < deadline) {
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(5000);
                    if (ii >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int sz = ex.readSampleData(ib, 0);
                        if (sz < 0) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { dec.queueInputBuffer(ii, 0, sz, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, 5000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (oi >= 0) {
                    ByteBuffer ob = dec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset); ob.limit(info.offset + info.size);
                        java.nio.ShortBuffer sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer();
                        int frames = sb.remaining() / Math.max(1, ch);
                        for (int k = 0; k < frames && got < need; k++) {
                            int s = 0;
                            for (int q = 0; q < ch; q++) s += sb.get(k * ch + q);
                            if (phase++ % step == 0) mono[got++] = s / (32768f * ch);
                        }
                    }
                    dec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            return new float[][]{mono, {got, sr}};
        } finally {
            if (dec != null) { try { dec.stop(); } catch (Exception ignored) { AppLog.w("Sound/decode", ignored); } dec.release(); }
            ex.release();
        }
    }

    static double[] features(float[] x, int n, int sr) {
        int hop = sr / 50;   // 20 ms frames
        int frames = n / hop;
        double[] rms = new double[frames];
        double sumSq = 0, zc = 0, hf = 0, tot = 0;
        float prev = 0, prevX = 0;
        for (int i = 0; i < frames; i++) {
            double s = 0;
            for (int k = i * hop; k < (i + 1) * hop; k++) {
                float v = x[k];
                s += v * v;
                if ((v >= 0) != (prev >= 0)) zc++;
                float d = v - prevX; hf += d * d; tot += v * v;   // first difference = high-frequency content
                prev = v; prevX = v;
            }
            sumSq += s;
            rms[i] = Math.sqrt(s / hop);
        }
        double meanRms = Math.sqrt(sumSq / Math.max(1, frames * hop));
        double db = 20 * Math.log10(meanRms + 1e-9);
        double energy = clamp((db + 45) / 37);                    // -45 dB .. -8 dB
        double zcr = zc / n;
        double hfr = tot > 0 ? hf / tot : 0;                       // 0 (dark) .. ~2+ (bright/noisy)
        double bright = clamp(0.5 * clamp(zcr / 0.15) + 0.5 * clamp(hfr / 0.6));
        // loudness movement: low = calm, steady (drone/ambient)
        double lm = 0, lv = 0; int cnt = 0;
        for (double r : rms) { lm += 20 * Math.log10(r + 1e-6); cnt++; }
        lm /= Math.max(1, cnt);
        for (double r : rms) { double d = 20 * Math.log10(r + 1e-6) - lm; lv += d * d; }
        double sd = Math.sqrt(lv / Math.max(1, cnt));
        double calm = clamp(1 - sd / 12);
        // onset envelope -> autocorrelation for tempo and pulse
        double[] on = new double[frames];
        for (int i = 1; i < frames; i++) on[i] = Math.max(0, Math.log(rms[i] + 1e-6) - Math.log(rms[i - 1] + 1e-6));
        double om = 0; for (double v : on) om += v; om /= Math.max(1, frames);
        for (int i = 0; i < frames; i++) on[i] -= om;
        double r0 = 0; for (double v : on) r0 += v * v;
        int fps = 50;
        int lagMin = fps * 60 / 190, lagMax = fps * 60 / 50;
        double best = 0; int bestLag = 0;
        for (int L = lagMin; L <= lagMax && L < frames / 2; L++) {
            double s = 0;
            for (int i = 0; i + L < frames; i++) s += on[i] * on[i + L];
            double bpmL = 60.0 * fps / L;
            double w = Math.exp(-Math.pow(Math.log(bpmL / 110) / 0.6, 2) / 2);   // gentle prior around 110 BPM
            if (s * w > best) { best = s * w; bestLag = L; }
        }
        double pulse = r0 > 0 && bestLag > 0 ? clamp(best / r0 * 2.2) * clamp((om - 0.025) / 0.1) : 0;   // weak onsets = no real beat
        double bpm = bestLag > 0 ? 60.0 * fps / bestLag : 90;
        return new double[]{energy, bright, clamp((bpm - 50) / 150), pulse, calm};
    }

    static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    // weights: tempo only means much when there is a beat
    static final double[] W = {1.2, 1.0, 0.6, 1.0, 1.0};

    /** His sound: weighted average of songs he loves (own score >= 2). null until 5 such songs are analysed. */
    static double[] profile(Context c, Map<String, Double> songScores) {
        double[] sum = new double[5]; double wt = 0; int n = 0;
        for (Map.Entry<String, Double> e : songScores.entrySet()) {
            if (e.getValue() < 2) continue;
            double[] v = get(c, e.getKey());
            if (v == null) continue;
            double w = Math.min(10, e.getValue());
            for (int i = 0; i < 5; i++) sum[i] += v[i] * w;
            wt += w; n++;
        }
        if (n < 5) return null;
        for (int i = 0; i < 5; i++) sum[i] /= wt;
        return sum;
    }

    /** 1 = sounds the same, 0 = nothing alike. */
    static double sim(double[] a, double[] b) {
        if (a == null || b == null) return 0;
        double d = 0;
        for (int i = 0; i < 5; i++) {
            double w = W[i];
            if (i == 2) w *= Math.min(a[3], b[3]) + 0.1;
            double q = a[i] - b[i]; d += w * q * q;
        }
        return Math.exp(-d / 0.08);
    }

    static String describe(double[] v) {
        if (v == null) return "";
        StringBuilder s = new StringBuilder();
        String sep = Tr.t(", ");
        s.append(Tr.t(v[0] < 0.35 ? "soft" : v[0] > 0.7 ? "loud" : "medium loud"));
        s.append(sep).append(Tr.t(v[1] < 0.35 ? "dark and warm" : v[1] > 0.65 ? "bright" : "balanced"));
        s.append(sep).append(v[3] < 0.25 ? Tr.t("no clear beat") : Math.round(bpm(v)) + " BPM");
        if (v[4] > 0.7) s.append(sep).append(Tr.t("steady"));
        return s.toString();
    }
}
