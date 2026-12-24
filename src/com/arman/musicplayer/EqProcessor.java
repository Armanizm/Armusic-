package com.arman.musicplayer;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * v18.6: the app's 10-band EQ inside ExoPlayer's audio sink (before the balance stage). Ten RBJ peaking biquads per
 * channel (transposed direct form II, double precision), 16-bit and float PCM, any sample rate (coefficients are
 * rebuilt on configure). v20.6: also 24-bit (packed) and 32-bit integer PCM, unless Settings › Sound › Advanced
 * «Hi-res audio through the EQ» is off ({@link Eq10#hiRes}); the output keeps the song's own bit depth. Gain changes ramp in small steps every 64 frames, so moving a slider or switching a preset
 * does not click. Flat or off = bytes copied unchanged. Settings are read live from {@link Eq10#cur}.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class EqProcessor extends BaseAudioProcessor {
    static final int BLOCK = 64;          // frames between gain steps
    static final float STEP_DB = 0.5f;    // per block: 12 dB in ~24 blocks (~35 ms at 44.1 kHz)

    private int channels, encoding, rate;
    private final float[] curG = new float[Eq10.N];   // gains in effect now (ramping toward the target)
    private float curOut;                              // pre-amp + headroom in effect now, dB
    private boolean started;
    private final double[][] co = new double[Eq10.N][];   // per band {b0,b1,b2,a1,a2}
    private double[][] z1 = new double[0][], z2 = new double[0][];   // [channel][band]
    private double outLin = 1;

    /** v19.0: the PCM encoding of the song now playing when the EQ had to let it through untouched (24/32-bit
     *  integer and others), 0 when the EQ handles it. Read by Eq10Screen. */
    static volatile int bypassedEncoding = 0;

    /** Pure: a note is due when the EQ is on but this encoding passes through unequalised. */
    static boolean noteDue(boolean eqOn, int bypassed) { return eqOn && bypassed != 0; }

    /** v20.6: PCM encodings the EQ processes. Pure. */
    static boolean handles(int enc, boolean hiRes) {
        if (enc == C.ENCODING_PCM_16BIT || enc == C.ENCODING_PCM_FLOAT) return true;
        return hiRes && (enc == C.ENCODING_PCM_24BIT || enc == C.ENCODING_PCM_32BIT);
    }

    /** Bytes per sample of a handled encoding. Pure. */
    static int bytesPer(int enc) {
        if (enc == C.ENCODING_PCM_24BIT) return 3;
        if (enc == C.ENCODING_PCM_32BIT || enc == C.ENCODING_PCM_FLOAT) return 4;
        return 2;
    }

    /** One sample as -1..1 (24-bit is packed little-endian, sign in the third byte). */
    private double read(ByteBuffer in) {
        switch (encoding) {
            case C.ENCODING_PCM_FLOAT: return in.getFloat();
            case C.ENCODING_PCM_32BIT: return in.getInt() / 2147483648.0;
            case C.ENCODING_PCM_24BIT: {
                int b0 = in.get() & 0xff, b1 = in.get() & 0xff, b2 = in.get();   // b2 keeps its sign
                return ((b2 << 16) | (b1 << 8) | b0) / 8388608.0;
            }
            default: return in.getShort() / 32768.0;
        }
    }

    private void write(ByteBuffer out, double y) {
        switch (encoding) {
            case C.ENCODING_PCM_FLOAT: out.putFloat((float) y); break;
            case C.ENCODING_PCM_32BIT: out.putInt((int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(y * 2147483648.0)))); break;
            case C.ENCODING_PCM_24BIT: {
                int v = (int) Math.max(-8388608, Math.min(8388607, Math.round(y * 8388608.0)));
                out.put((byte) v); out.put((byte) (v >> 8)); out.put((byte) (v >> 16));
                break;
            }
            default: out.putShort((short) Math.max(-32768, Math.min(32767, Math.round(y * 32768.0))));
        }
    }

    int sampleRate() { return rate; }
    double[] coeffs(int band) { return co[band]; }

    @NonNull @Override
    protected AudioFormat onConfigure(@NonNull AudioFormat in) throws UnhandledAudioFormatException {
        boolean fmtOk = handles(in.encoding, Eq10.hiRes);
        bypassedEncoding = fmtOk ? 0 : in.encoding;   // v19.0: the EQ screen says so instead of staying silent
        if (!fmtOk || in.channelCount < 1 || in.channelCount > 8)
            return AudioFormat.NOT_SET;   // pass through untouched
        channels = in.channelCount; encoding = in.encoding; rate = in.sampleRate;
        z1 = new double[channels][Eq10.N]; z2 = new double[channels][Eq10.N];
        if (!started) {   // first configure: start at the target, nothing to ramp from
            Eq10.State s = Eq10.cur;
            for (int b = 0; b < Eq10.N; b++) curG[b] = s.on ? s.g[b] : 0f;
            curOut = Eq10.outGainDb(s);
            started = true;
        }
        for (int b = 0; b < Eq10.N; b++) co[b] = Eq10.peaking(Eq10.FREQS[b], rate, Eq10.Q, curG[b]);
        outLin = Math.pow(10, curOut / 20.0);
        return in;   // same format out
    }

    private boolean atIdentity() {
        if (curOut != 0f) return false;
        for (float v : curG) if (v != 0f) return false;
        return true;
    }

    private static float toward(float now, float target) {
        if (Math.abs(target - now) <= STEP_DB) return target;
        return now + Math.signum(target - now) * STEP_DB;
    }

    /** One ramp step toward the target; returns true when anything changed. */
    private boolean step(Eq10.State s) {
        boolean ch = false;
        for (int b = 0; b < Eq10.N; b++) {
            float t = s.on ? s.g[b] : 0f;
            if (curG[b] != t) { curG[b] = toward(curG[b], t); co[b] = Eq10.peaking(Eq10.FREQS[b], rate, Eq10.Q, curG[b]); ch = true; }
        }
        float to = Eq10.outGainDb(s);
        if (curOut != to) { curOut = toward(curOut, to); outLin = Math.pow(10, curOut / 20.0); ch = true; }
        return ch;
    }

    @Override public void queueInput(@NonNull ByteBuffer in) {
        int pos = in.position(), lim = in.limit();
        int bps = bytesPer(encoding);
        int frames = (lim - pos) / (bps * channels);
        ByteBuffer out = replaceOutputBuffer(lim - pos);
        Eq10.State s = Eq10.cur;
        in.order(ByteOrder.nativeOrder());
        int done = 0;
        while (done < frames) {
            int n = Math.min(BLOCK, frames - done);
            step(s);
            if (atIdentity()) {   // bit-exact pass-through; filter memory is idle at 0 dB anyway
                for (int c = 0; c < channels; c++) { java.util.Arrays.fill(z1[c], 0); java.util.Arrays.fill(z2[c], 0); }
                int bytes = n * bps * channels;
                ByteBuffer slice = in.duplicate();
                slice.limit(in.position() + bytes);
                out.put(slice);
                in.position(in.position() + bytes);
            } else {
                for (int f = 0; f < n; f++)
                    for (int c = 0; c < channels; c++) {
                        double y = process(c, read(in)) * outLin;
                        write(out, y);
                    }
            }
            done += n;
        }
        in.position(lim);
        out.flip();
    }

    private double process(int c, double x) {
        double[] a1 = z1[c], a2 = z2[c];
        for (int b = 0; b < Eq10.N; b++) {
            if (curG[b] == 0f) { a1[b] = 0; a2[b] = 0; continue; }   // 0 dB band = identity
            double[] k = co[b];
            double y = k[0] * x + a1[b];
            a1[b] = k[1] * x - k[3] * y + a2[b];
            a2[b] = k[2] * x - k[4] * y;
            x = y;
        }
        return x;
    }

    @Override protected void onFlush() {
        for (int c = 0; c < z1.length; c++) { java.util.Arrays.fill(z1[c], 0); java.util.Arrays.fill(z2[c], 0); }
    }

    @Override protected void onReset() { started = false; rate = 0; channels = 0; }
}
