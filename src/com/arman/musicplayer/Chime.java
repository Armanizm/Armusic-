package com.arman.musicplayer;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** A soft bowl-like chime, synthesised (no files). */
public class Chime {
    public static void play(final int times) { play(times, 528, 1f); }

    public static void play(final int times, final double base, final float vol) {
        AppExecutors.newThread(() -> {
            final int sr = 44100, n = (int) (sr * 2.2);
            short[] buf = new short[n];
            double[] f = {base, base * 2.71, base * 5.1}, a = {1.0, 0.35, 0.12};
            for (int i = 0; i < n; i++) {
                double t = i / (double) sr, v = 0;
                for (int k = 0; k < 3; k++) v += a[k] * Math.sin(2 * Math.PI * f[k] * t) * Math.exp(-t * (1.6 + k * 1.4));
                double att = Math.min(1, t / 0.01);
                buf[i] = (short) (v * att * 0.28 * vol * 32767);
            }
            for (int r = 0; r < times; r++) {
                try {
                    AudioTrack at = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
                    at.write(buf, 0, n);
                    at.play();
                    Thread.sleep(r < times - 1 ? 900 : 2300);
                    at.release();
                } catch (Exception ignored) { AppLog.w("Chime/play", ignored); }
            }
        }, "chime").start();
    }
}
