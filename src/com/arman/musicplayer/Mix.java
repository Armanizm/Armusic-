package com.arman.musicplayer;

/**
 * v26.3: how loud each player sounds, moved out of PlayerService unchanged. A player's volume is its fade ramp
 * (base) × its song gain (Even out volume, the quieter-than-1 part) × ducking × the sleep-timer fade.
 * Left/right balance is applied inside the player (Xp.BalanceProcessor).
 */
final class Mix {
    private Mix() {}

    /** v11.0: each player's song gain below 1 (louder goes through LoudnessEnhancer). */
    static final java.util.Map<Xp, Float> gains = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<Xp, Float>());
    /** Each player's last fade-ramp value, so a duck/sleep change can re-apply it. */
    static final java.util.Map<Xp, Float> bases = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<Xp, Float>());
    /** v18.4: ducking and the sleep-timer fade are their own factors. */
    static volatile float duckF = 1f, sleepF = 1f;

    /** v19.4: a late tag read that changes a playing song's gain glides there over this long. */
    static final int GAIN_RAMP_MS = 300;

    static void setVol(Xp p, float v) {
        if (p == null) return;
        bases.put(p, v);
        p.setVolume(Rg.compose(v, gain(p), duckF, sleepF));
    }

    /** Re-applies a player's last ramp value after the duck/sleep factor or its gain changed. */
    static void reVol(Xp p) { if (p != null) { Float b = bases.get(p); setVol(p, b != null ? b : 1f); } }

    static float gain(Xp p) { Float g = gains.get(p); return g != null ? g : 1f; }

    /** Stores [lin] as [p]'s song gain; 1 or more means none (the louder part is the boost's job). */
    static void setGain(Xp p, float lin) { if (lin < 1f) gains.put(p, lin); else gains.remove(p); }

    /** Pure: how far through a ramp of [durMs] we are after [elapsedMs], 0..1. */
    static float rampFraction(long elapsedMs, int durMs) {
        if (durMs <= 0 || elapsedMs >= durMs) return 1f;
        return elapsedMs <= 0 ? 0f : elapsedMs / (float) durMs;
    }

    /** Pure: the value [f] of the way from [a] to [b]. */
    static float rampValue(float a, float b, float f) { return a + (b - a) * Math.max(0f, Math.min(1f, f)); }
}
