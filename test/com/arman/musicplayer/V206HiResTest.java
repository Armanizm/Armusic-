package com.arman.musicplayer;

import static org.junit.Assert.*;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.After;
import org.junit.Test;

/** v20.6 «صدای Hi-res»: the 10-band EQ on 24-bit and 32-bit PCM, the off switch, balance on the hi-res path. */
public class V206HiResTest {
    @After public void reset() { Eq10.cur = new Eq10.State(false, 0f, null); Eq10.hiRes = true; }

    static ByteBuffer pcm24(int[] v) {
        ByteBuffer b = ByteBuffer.allocateDirect(v.length * 3).order(ByteOrder.nativeOrder());
        for (int x : v) { b.put((byte) x); b.put((byte) (x >> 8)); b.put((byte) (x >> 16)); }
        b.flip();
        return b;
    }

    static int[] read24(ByteBuffer o) {
        int[] r = new int[o.remaining() / 3];
        for (int i = 0; i < r.length; i++) r[i] = (o.get() & 0xff) | ((o.get() & 0xff) << 8) | (o.get() << 16);
        return r;
    }

    static int[] sine24(int n, double amp) {
        int[] v = new int[n];
        for (int i = 0; i < n; i++) v[i] = (int) Math.round(amp * 8388607 * Math.sin(2 * Math.PI * 1000 * i / 48000.0));
        return v;
    }

    static int[] run24(int[] in) throws Exception {
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_24BIT));
        p.flush();
        assertTrue(p.isActive());
        p.queueInput(pcm24(in));
        return read24(p.getOutput());
    }

    @Test public void handlesHiResOnlyWhenSwitchedOn() {
        assertTrue(EqProcessor.handles(C.ENCODING_PCM_16BIT, false));
        assertTrue(EqProcessor.handles(C.ENCODING_PCM_FLOAT, false));
        assertFalse(EqProcessor.handles(C.ENCODING_PCM_24BIT, false));
        assertTrue(EqProcessor.handles(C.ENCODING_PCM_24BIT, true));
        assertTrue(EqProcessor.handles(C.ENCODING_PCM_32BIT, true));
        assertFalse(EqProcessor.handles(C.ENCODING_PCM_8BIT, true));
        assertEquals(3, EqProcessor.bytesPer(C.ENCODING_PCM_24BIT));
        assertEquals(4, EqProcessor.bytesPer(C.ENCODING_PCM_32BIT));
        assertTrue(HiResSink.wants(C.ENCODING_PCM_FLOAT));
        assertFalse(HiResSink.wants(C.ENCODING_PCM_16BIT));
    }

    @Test public void offSwitchLeaves24BitUntouched() throws Exception {
        Eq10.hiRes = false;
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_24BIT));
        p.flush();
        assertFalse(p.isActive());
        assertEquals(C.ENCODING_PCM_24BIT, EqProcessor.bypassedEncoding);
    }

    @Test public void flat24BitIsBitExactIncludingNegatives() throws Exception {
        Eq10.cur = new Eq10.State(true, 0f, null);
        int[] in = {0, 1, -1, 8388607, -8388608, 123456, -654321, 42};
        assertArrayEquals(in, run24(in));
    }

    @Test public void eq24BitChangesSignalAndClipsSafely() throws Exception {
        float[] g = new float[10]; g[5] = -12;   // -12 dB at 1 kHz (a boost is offset by the automatic headroom)
        Eq10.cur = new Eq10.State(true, 0f, g);
        int[] in = sine24(4800, 0.1), out = run24(in);
        long inPk = 0, outPk = 0;
        for (int i = 2400; i < in.length; i++) { inPk = Math.max(inPk, Math.abs((long) in[i])); outPk = Math.max(outPk, Math.abs((long) out[i])); }
        assertTrue("cut lowers the level: " + inPk + " -> " + outPk, outPk < inPk * 0.5);
        g = new float[10]; g[5] = 12; Eq10.cur = new Eq10.State(true, 6f, g);   // boost + pre-amp: must clip, not wrap
        int[] loud = run24(sine24(4800, 0.99));
        for (int v : loud) assertTrue(v <= 8388607 && v >= -8388608);
    }

    @Test public void eq32BitWorks() throws Exception {
        float[] g = new float[10]; g[5] = -12;
        Eq10.cur = new Eq10.State(true, 0f, g);
        EqProcessor p = new EqProcessor();
        p.configure(new AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_32BIT));
        p.flush();
        ByteBuffer b = ByteBuffer.allocateDirect(4800 * 4).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 4800; i++) b.putInt((int) Math.round(0.5 * Integer.MAX_VALUE * Math.sin(2 * Math.PI * 1000 * i / 48000.0)));
        b.flip();
        p.queueInput(b);
        ByteBuffer o = p.getOutput();
        long pk = 0;
        for (int i = 0; i < 4800; i++) { int v = o.getInt(); if (i > 2400) pk = Math.max(pk, Math.abs((long) v)); }
        assertTrue("cut lowers the level", pk < 0.5 * Integer.MAX_VALUE * 0.5);
    }

    @Test public void balanceOnHiResStereo() {
        ByteBuffer b = pcm24(new int[]{1000, 1000, -2000, -2000});
        HiResSink.balance(b, C.ENCODING_PCM_24BIT, 2, 0.5f);   // right-leaning: left at half
        int[] r = read24(b);
        assertArrayEquals(new int[]{500, 1000, -1000, -2000}, r);
        ByteBuffer f = ByteBuffer.allocate(16).order(ByteOrder.nativeOrder());
        f.putFloat(1f).putFloat(1f).putFloat(0.5f).putFloat(0.5f).flip();
        HiResSink.balance(f, C.ENCODING_PCM_FLOAT, 2, -1f);   // left only
        assertEquals(1f, f.getFloat(0), 0); assertEquals(0f, f.getFloat(4), 0);
        ByteBuffer centre = pcm24(new int[]{7, 7});
        HiResSink.balance(centre, C.ENCODING_PCM_24BIT, 2, 0f);
        assertArrayEquals(new int[]{7, 7}, read24(centre));
    }
}
