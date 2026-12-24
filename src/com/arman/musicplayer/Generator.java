package com.arman.musicplayer;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Built-in binaural beats and coloured noise, synthesised live (no files, works offline). Plays on top of music. */
public class Generator {
    public static volatile boolean running;
    public static volatile float beat = 10f, carrier = 200f, toneVol = 0.6f, noiseVol = 0f, master = 0.7f;
    public static volatile int noise = 0;          // 0 off, 1 white, 2 pink, 3 brown, 4 rain, 5 ocean
    public static volatile boolean iso = false;    // isochronic pulses (no headphones needed) instead of binaural
    public static volatile long stopAt = 0;        // 0 = no timer
    static Thread th;
    static volatile int gen = 0;

    public static synchronized void start() {
        if (running) return;
        running = true;
        final int my = ++gen;
        th = AppExecutors.newThread(() -> { long t0 = System.currentTimeMillis(); loop(my); FocusStats.addSoundMs(System.currentTimeMillis() - t0); android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper()); h.post(GenService::refresh); }, "generator");
        th.start();
        GenService.refresh();
    }

    public static synchronized void stop() { running = false; }

    /** Last settings chosen on the Focus sounds page. */
    public static void loadPrefs(android.content.Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("gen", android.content.Context.MODE_PRIVATE);
        beat = sp.getFloat("beat", 10f); carrier = sp.getFloat("car", 200f);
        noise = sp.getInt("noise", 0); toneVol = sp.getFloat("tone", 0.6f);
        noiseVol = sp.getFloat("nv", 0.5f); master = sp.getFloat("vol", 0.7f); iso = sp.getBoolean("iso", false);
        if (toneVol == 0 && (noise == 0 || noiseVol == 0)) { noise = 3; noiseVol = 0.5f; }
    }

    static void loop(final int my) {
        final int sr = 44100;
        int min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack at;
        try {
            at = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(Math.max(min, sr)).setTransferMode(AudioTrack.MODE_STREAM).build();
        } catch (Exception e) { if (gen == my) running = false; return; }
        at.play();
        short[] buf = new short[2048];
        double pl = 0, pr = 0;
        java.util.Random r = new java.util.Random();
        double b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0, brown = 0;
        float fade = 0f;                       // smooth start and end
        double ph = 0, gph = 0, wph = 0, drop = 0; long n0 = 0;
        while (true) {
            boolean ending = !running || gen != my || (stopAt > 0 && System.currentTimeMillis() >= stopAt);
            double fl = carrier - beat / 2.0, fr = carrier + beat / 2.0;
            double il = 2 * Math.PI * fl / sr, ir = 2 * Math.PI * fr / sr;
            for (int i = 0; i < buf.length; i += 2) {
                fade = ending ? Math.max(0f, fade - 1f / (sr * 2)) : Math.min(1f, fade + 1f / (sr * 2));
                double wn = r.nextDouble() * 2 - 1, n = 0;
                if (noise == 1) n = wn * 0.5;
                else if (noise == 2) {   // Paul Kellet's pink filter
                    b0 = 0.99886 * b0 + wn * 0.0555179; b1 = 0.99332 * b1 + wn * 0.0750759; b2 = 0.96900 * b2 + wn * 0.1538520;
                    b3 = 0.86650 * b3 + wn * 0.3104856; b4 = 0.55000 * b4 + wn * 0.5329522; b5 = -0.7616 * b5 - wn * 0.0168980;
                    n = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + wn * 0.5362) * 0.11; b6 = wn * 0.115926;
                } else if (noise == 3) { brown = (brown + 0.02 * wn) / 1.02; n = brown * 3.5; }
                else if (noise == 4) {   // rain: soft pink bed + random drops
                    b0 = 0.99886 * b0 + wn * 0.0555179; b1 = 0.99332 * b1 + wn * 0.0750759; b2 = 0.96900 * b2 + wn * 0.1538520;
                    b3 = 0.86650 * b3 + wn * 0.3104856; b4 = 0.55000 * b4 + wn * 0.5329522; b5 = -0.7616 * b5 - wn * 0.0168980;
                    double pk = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + wn * 0.5362) * 0.11; b6 = wn * 0.115926;
                    if (r.nextInt(3000) == 0) drop = 0.3 + r.nextDouble() * 0.6;
                    drop *= 0.9975;
                    n = pk * 0.55 + wn * drop * 0.5;
                } else if (noise == 5) {   // ocean: brown noise swelling like waves (~9 s)
                    brown = (brown + 0.02 * wn) / 1.02;
                    wph += 2 * Math.PI / (sr * 9.0); if (wph > 2 * Math.PI) wph -= 2 * Math.PI;
                    double sw = 0.5 + 0.5 * Math.sin(wph);
                    n = brown * 3.5 * (0.25 + 0.75 * sw * sw);
                }
                double tl, tr;
                if (toneVol <= 0) { tl = 0; tr = 0; }
                else if (iso) {
                    gph += 2 * Math.PI * beat / sr; if (gph > 2 * Math.PI) gph -= 2 * Math.PI;
                    double gate = 0.5 + 0.5 * Math.sin(gph); gate = gate * gate;
                    tl = tr = Math.sin(pl) * toneVol * 0.5 * gate;
                    il = ir = 2 * Math.PI * carrier / sr;
                } else { tl = Math.sin(pl) * toneVol * 0.5; tr = Math.sin(pr) * toneVol * 0.5; }
                pl += il; pr += ir; if (pl > 2 * Math.PI) pl -= 2 * Math.PI; if (pr > 2 * Math.PI) pr -= 2 * Math.PI;
                double g = master * fade;
                buf[i] = (short) (Math.max(-1, Math.min(1, (tl + n * noiseVol) * g)) * 32000);
                buf[i + 1] = (short) (Math.max(-1, Math.min(1, (tr + n * noiseVol) * g)) * 32000);
            }
            at.write(buf, 0, buf.length);
            if (ending && fade <= 0f) break;
        }
        try { at.stop(); at.release(); } catch (Exception ignored) { AppLog.w("Generator/loop", ignored); }
        if (gen == my) { running = false; stopAt = 0; }
    }
}
