package com.arman.musicplayer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;

/** v18.6: the app's 10-band EQ (Eq10 math + EqProcessor). */
public class Eq10Test {
    @After public void reset() { Eq10.cur = new Eq10.State(false, 0f, null); }

    @Test public void rbjPeakingMatchesCookbookValues() {
        // 1 kHz, 48 kHz, Q = sqrt(2), +6 dB (reference computed independently from the RBJ cookbook formulas)
        double[] k = Eq10.peaking(1000, 48000, Math.sqrt(2), 6);
        assertArrayEquals(new double[]{1.031486802693398, -1.9201576605325716, 0.9052398225995872,
                -1.9201576605325716, 0.9367266252929856}, k, 1e-12);
    }

    /** |H| at f0 equals the band gain, and far away it is ~0 dB. */
    @Test public void peakingGainAtCentreIsBandGain() {
        for (int db : new int[]{-12, -3, 4, 12}) {
            double[] k = Eq10.peaking(2000, 44100, Eq10.Q, db);
            assertEquals(db, magDb(k, 2000, 44100), 1e-9);
            assertEquals(0, magDb(k, 20, 44100), 0.05);
        }
    }

    @Test public void zeroGainAndAboveNyquistAreIdentity() {
        assertArrayEquals(new double[]{1, 0, 0, 0, 0}, Eq10.peaking(1000, 44100, Eq10.Q, 0), 0);
        assertArrayEquals(new double[]{1, 0, 0, 0, 0}, Eq10.peaking(16000, 22050, Eq10.Q, 6), 0);
    }

    @Test public void headroomIsMinusMaxPositiveGain() {
        assertEquals(0f, Eq10.headroomDb(new float[]{-3, -6, 0, 0, 0, 0, 0, 0, 0, 0}), 0);
        assertEquals(-6f, Eq10.headroomDb(new float[]{6, 5, 4, 2, 0, 0, 0, 0, 0, -12}), 0);
        assertEquals(-2.5f, Eq10.outGainDb(new Eq10.State(true, 1.5f, new float[]{0, 4, 0, 0, 0, 0, 0, 0, 0, 0})), 1e-6);
        assertEquals(0f, Eq10.outGainDb(new Eq10.State(false, 5f, new float[]{9, 0, 0, 0, 0, 0, 0, 0, 0, 0})), 0);
    }

    @Test public void presetSerializationRoundTrips() {
        float[] g = {6, 5.5f, -12, 0, 0, 1, 2, 3.5f, -0.5f, 12};
        String s = Eq10.serialize(-2, g);
        assertEquals("-2;6,5.5,-12,0,0,1,2,3.5,-0.5,12", s);
        float[] r = Eq10.parse(s);
        assertNotNull(r);
        assertEquals(-2f, r[0], 0);
        for (int i = 0; i < 10; i++) assertEquals(g[i], r[i + 1], 0);
        assertEquals(12f, Eq10.parse("0;99,0,0,0,0,0,0,0,0,0")[1], 0);   // clamped
        assertNull(Eq10.parse("0;1,2,3"));
        assertNull(Eq10.parse("junk"));

        LinkedHashMap<String, float[]> m = new LinkedHashMap<>();
        float[] v = new float[11]; v[0] = 1; v[3] = 4;
        m.put("Tar = night", v);
        LinkedHashMap<String, float[]> back = Eq10.parseCustom(Eq10.serializeCustom(m));
        assertEquals(1, back.size());
        float[] bv = back.get("Tar  night");
        assertNotNull(bv);
        assertEquals(1f, bv[0], 0); assertEquals(4f, bv[3], 0);
        for (float[] p : Eq10.PRESETS.values()) assertEquals(10, p.length);
        assertTrue(Eq10.PRESETS.containsKey("Persian traditional"));
    }

    @Test public void flatIsBitExact16Bit() throws Exception {
        short[] in = new short[512];
        for (int i = 0; i < in.length; i++) in[i] = (short) (Math.sin(i * 0.1) * 30000);
        Eq10.cur = new Eq10.State(true, 0f, null);   // on but flat
        assertArrayEquals(in, run16(new EqProcessor(), 44100, in));
        Eq10.cur = new Eq10.State(false, 0f, new float[]{6, 6, 6, 6, 6, 6, 6, 6, 6, 6});   // off
        assertArrayEquals(in, run16(new EqProcessor(), 44100, in));
    }

    @Test public void flatIsIdentityFloat() throws Exception {
        Eq10.cur = new Eq10.State(true, 0f, null);
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT));
        p.flush();
        ByteBuffer b = ByteBuffer.allocateDirect(4 * 200).order(ByteOrder.nativeOrder());
        float[] x = new float[200];
        for (int i = 0; i < 200; i++) { x[i] = (float) Math.sin(i * 0.37) * 0.9f; b.putFloat(x[i]); }
        b.flip();
        p.queueInput(b);
        ByteBuffer o = p.getOutput();
        for (int i = 0; i < 200; i++) assertEquals(x[i], o.getFloat(), 1e-6);
    }

    @Test public void boostRaisesBandAndHeadroomPreventsClipping() throws Exception {
        float[] g = new float[10]; g[5] = 12;   // +12 dB at 1 kHz
        Eq10.cur = new Eq10.State(true, 0f, g);
        int fs = 44100, n = 8192;
        short[] in = new short[n];
        for (int i = 0; i < n; i++) in[i] = (short) Math.round(Math.sin(2 * Math.PI * 1000 * i / fs) * 32000);
        short[] out = run16(new EqProcessor(), fs, in);
        // steady state: +12 dB band, -12 dB headroom = about unity at 1 kHz, never clipped
        int peak = 0;
        for (int i = n / 2; i < n; i++) peak = Math.max(peak, Math.abs(out[i]));
        assertTrue("peak " + peak, peak > 30000 && peak < 32767);
        // a 100 Hz tone, outside the band, comes out about 12 dB lower
        for (int i = 0; i < n; i++) in[i] = (short) Math.round(Math.sin(2 * Math.PI * 100 * i / fs) * 32000);
        out = run16(new EqProcessor(), fs, in);
        peak = 0;
        for (int i = n / 2; i < n; i++) peak = Math.max(peak, Math.abs(out[i]));
        assertEquals(32000 / 3.98, peak, 600);
    }

    @Test public void reconfigureOnSampleRateChangeRebuildsCoefficients() throws Exception {
        float[] g = new float[10]; g[9] = 6;   // 16 kHz
        Eq10.cur = new Eq10.State(true, 0f, g);
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT));
        p.flush();
        assertEquals(48000, p.sampleRate());
        assertArrayEquals(Eq10.peaking(16000, 48000, Eq10.Q, 6), p.coeffs(9), 0);
        p.configure(new AudioProcessor.AudioFormat(22050, 2, C.ENCODING_PCM_16BIT));
        p.flush();
        assertEquals(22050, p.sampleRate());
        assertArrayEquals(new double[]{1, 0, 0, 0, 0}, p.coeffs(9), 0);   // above Nyquist there: flat
        p.configure(new AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        assertArrayEquals(Eq10.peaking(16000, 44100, Eq10.Q, 6), p.coeffs(9), 0);
        assertTrue(p.isActive());
    }

    @Test public void gainChangesRampInsteadOfJumping() throws Exception {
        Eq10.cur = new Eq10.State(true, 0f, null);
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        Eq10.cur = new Eq10.State(true, -12f, null);   // pre-amp jump to -12 dB
        short[] in = new short[EqProcessor.BLOCK * 30];
        java.util.Arrays.fill(in, (short) 20000);
        short[] out = run16NoConfigure(p, in);
        assertTrue(out[0] > 18500 && out[0] < 19000);   // first block: only one 0.5 dB step
        assertEquals(20000 / 3.98, out[out.length - 1], 50);   // reached -12 dB by the end
    }

    @Test public void nearestBandForDeviceEqMapping() {
        assertEquals(1, Eq10.nearestBand(60));     // typical device bands: 60, 230, 910, 3600, 14000 Hz
        assertEquals(3, Eq10.nearestBand(230));
        assertEquals(5, Eq10.nearestBand(910));
        assertEquals(7, Eq10.nearestBand(3600));
        assertEquals(9, Eq10.nearestBand(14000));
    }

    // ---------------------------------------------------------------- helpers
    static double magDb(double[] k, double f, double fs) {
        double w = 2 * Math.PI * f / fs;
        double nr = k[0] + k[1] * Math.cos(w) + k[2] * Math.cos(2 * w), ni = -k[1] * Math.sin(w) - k[2] * Math.sin(2 * w);
        double dr = 1 + k[3] * Math.cos(w) + k[4] * Math.cos(2 * w), di = -k[3] * Math.sin(w) - k[4] * Math.sin(2 * w);
        return 10 * Math.log10((nr * nr + ni * ni) / (dr * dr + di * di));
    }

    static short[] run16(EqProcessor p, int fs, short[] in) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(fs, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        return run16NoConfigure(p, in);
    }

    static short[] run16NoConfigure(EqProcessor p, short[] in) {
        ByteBuffer b = ByteBuffer.allocateDirect(in.length * 2).order(ByteOrder.nativeOrder());
        for (short s : in) b.putShort(s);
        b.flip();
        p.queueInput(b);
        ByteBuffer o = p.getOutput();
        short[] r = new short[o.remaining() / 2];
        for (int i = 0; i < r.length; i++) r[i] = o.getShort();
        return r;
    }
}
