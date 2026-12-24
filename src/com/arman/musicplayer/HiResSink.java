package com.arman.musicplayer;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * v20.6 «صدای Hi-res» (N3). With hi-res on, the sink plays 24-bit, 32-bit and float audio at full resolution
 * (DefaultAudioSink float output) instead of cutting it to 16-bit first. In that path ExoPlayer 1.4.1 skips the app's
 * own audio processors, so this wrapper runs the same 10-band EQ ({@link EqProcessor}) and left/right balance on
 * every buffer before handing it on. The decoder's buffer is read-only, so the EQ'd copy goes to the sink and the
 * original is moved forward by what the sink took. With float output on, the phone's decoder also hands ordinary
 * (16-bit) songs over as float, so every song goes through here; the sound is the same, only the precision is higher.
 * Switch off = the old 16-bit path with Xp's processors, exactly as before 20.6.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class HiResSink extends ForwardingAudioSink {
    private final EqProcessor eq = new EqProcessor();
    private boolean active;
    private int encoding = C.ENCODING_INVALID, channels;
    private ByteBuffer lastIn, copy;
    private int copyStart, inStart;

    HiResSink(AudioSink sink) { super(sink); }

    /** Pure: this wrapper processes the format (high-resolution PCM: 24/32-bit or float). */
    static boolean wants(int pcmEncoding) {
        return pcmEncoding == C.ENCODING_PCM_FLOAT || pcmEncoding == C.ENCODING_PCM_24BIT || pcmEncoding == C.ENCODING_PCM_32BIT;
    }

    // v25.5: Media3 1.11 hands the sink one AudioSinkConfig (the old 3-argument configure is final now)
    @Override
    public void configure(@NonNull AudioSinkConfig cfg) throws ConfigurationException {
        Format f = cfg.format;
        active = false;
        lastIn = null;
        if (MimeTypes.AUDIO_RAW.equals(f.sampleMimeType) && wants(f.pcmEncoding) && f.channelCount >= 1 && f.channelCount <= 8) {
            try {
                eq.configure(new AudioProcessor.AudioFormat(f.sampleRate, f.channelCount, f.pcmEncoding));
                eq.flush();
                encoding = f.pcmEncoding; channels = f.channelCount;
                active = eq.isActive();
            } catch (AudioProcessor.UnhandledAudioFormatException e) { AppLog.w("HiResSink", e); }
        }
        EqProcessor.bypassedEncoding = 0;
        super.configure(cfg);
    }

    @Override
    public boolean handleBuffer(@NonNull ByteBuffer buf, long presentationTimeUs, int count) throws InitializationException, WriteException {
        if (!active) return super.handleBuffer(buf, presentationTimeUs, count);
        if (buf != lastIn || copy == null) {   // a new decoder buffer: EQ (and balance) it once
            inStart = buf.position();
            ByteBuffer dup = buf.duplicate().order(ByteOrder.nativeOrder());
            eq.queueInput(dup);
            ByteBuffer o = eq.getOutput();
            int n = o.remaining();
            if (copy == null || copy.capacity() < n) copy = ByteBuffer.allocateDirect(Math.max(n, 16384)).order(ByteOrder.nativeOrder());
            copy.clear();
            copy.put(o);
            copy.flip();
            balance(copy, encoding, channels, PlayerSettings.balance);
            copyStart = copy.position();
            lastIn = buf;
        }
        boolean done = super.handleBuffer(copy, presentationTimeUs, count);
        buf.position(Math.min(buf.limit(), inStart + (copy.position() - copyStart)));
        if (done) { buf.position(buf.limit()); lastIn = null; }
        return done;
    }

    /** Left/right balance in place on stereo float / 24 / 32-bit PCM, same curve as Xp.BalanceProcessor. */
    static void balance(ByteBuffer b, int enc, int ch, float bal) {
        if (ch != 2) return;
        float gl = Math.min(1f, 1f - bal), gr = Math.min(1f, 1f + bal);
        if (gl >= 0.999f && gr >= 0.999f) return;
        int bps = EqProcessor.bytesPer(enc), start = b.position(), end = b.limit();
        for (int p = start, i = 0; p + bps <= end; p += bps, i++) {
            float g = (i & 1) == 0 ? gl : gr;
            switch (enc) {
                case C.ENCODING_PCM_FLOAT: b.putFloat(p, b.getFloat(p) * g); break;
                case C.ENCODING_PCM_32BIT: b.putInt(p, (int) Math.round(b.getInt(p) * (double) g)); break;
                case C.ENCODING_PCM_24BIT: {
                    int v = (b.get(p) & 0xff) | ((b.get(p + 1) & 0xff) << 8) | (b.get(p + 2) << 16);
                    v = Math.round(v * g);
                    b.put(p, (byte) v); b.put(p + 1, (byte) (v >> 8)); b.put(p + 2, (byte) (v >> 16));
                    break;
                }
                default: break;
            }
        }
    }

    @Override public void flush() { lastIn = null; eq.flush(); super.flush(); }

    @Override public void reset() { lastIn = null; active = false; eq.reset(); super.reset(); }

    /** For tests: whether the last configure switched the EQ on for this format. */
    boolean active() { return active; }
}
