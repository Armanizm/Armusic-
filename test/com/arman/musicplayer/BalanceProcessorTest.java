package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** v16.2: left/right balance now happens inside ExoPlayer's audio chain (Xp.BalanceProcessor). */
public class BalanceProcessorTest {
    @After public void reset() { PlayerSettings.balance = 0f; }

    private static short[] run(int channels, float balance, short... samples) throws Exception {
        PlayerSettings.balance = balance;
        Xp.BalanceProcessor p = new Xp.BalanceProcessor();
        AudioProcessor.AudioFormat out = p.configure(new AudioProcessor.AudioFormat(44100, channels, C.ENCODING_PCM_16BIT));
        assertEquals(2, out.channelCount);
        p.flush();
        ByteBuffer in = ByteBuffer.allocateDirect(samples.length * 2).order(ByteOrder.nativeOrder());
        for (short s : samples) in.putShort(s);
        in.flip();
        p.queueInput(in);
        ByteBuffer o = p.getOutput();
        short[] r = new short[o.remaining() / 2];
        for (int i = 0; i < r.length; i++) r[i] = o.getShort();
        return r;
    }

    @Test public void centreLeavesStereoUntouched() throws Exception {
        short[] r = run(2, 0f, (short) 1000, (short) -2000, (short) 300, (short) 400);
        assertEquals(1000, r[0]); assertEquals(-2000, r[1]); assertEquals(300, r[2]); assertEquals(400, r[3]);
    }

    @Test public void halfRightLowersLeftOnly() throws Exception {
        short[] r = run(2, 0.5f, (short) 1000, (short) 1000);
        assertEquals(500, r[0]); assertEquals(1000, r[1]);
    }

    @Test public void fullLeftMutesRight() throws Exception {
        short[] r = run(2, -1f, (short) 1000, (short) 1000);
        assertEquals(1000, r[0]); assertEquals(0, r[1]);
    }

    @Test public void monoIsSpreadToBothSides() throws Exception {
        short[] r = run(1, 0f, (short) 700, (short) -700);
        assertEquals(4, r.length);
        assertEquals(700, r[0]); assertEquals(700, r[1]); assertEquals(-700, r[2]); assertEquals(-700, r[3]);
    }

    @Test public void otherEncodingsPassThrough() throws Exception {
        Xp.BalanceProcessor p = new Xp.BalanceProcessor();
        p.configure(new AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT));
        assertEquals(false, p.isActive());
    }
}
