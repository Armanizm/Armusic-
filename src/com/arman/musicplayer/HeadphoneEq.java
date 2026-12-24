package com.arman.musicplayer;

import java.util.LinkedHashMap;

/**
 * v24.2: correction curves for popular headphones on the app's own 10 bands (31 Hz .. 16 kHz), from the
 * AutoEq project's fixed-band results (MIT licence; measurements by oratory1990, crinacle, Rtings and others).
 * They bring each model close to a neutral target; the EQ lowers the overall level itself, so nothing clips.
 */
final class HeadphoneEq {
    private HeadphoneEq() {}

    static final LinkedHashMap<String, float[]> MODELS = new LinkedHashMap<>();
    static {
        MODELS.put("Sony WH-1000XM4", new float[]{-4.3f, -1.8f, -5.8f, -1.4f, 0.5f, -0.6f, 6.0f, -0.8f, 1.0f, -2.2f});
        MODELS.put("Sony WH-1000XM5", new float[]{-3.7f, -1.6f, -5.2f, -3.3f, 1.3f, 1.8f, 5.3f, -2.4f, 1.3f, 9.0f});
        MODELS.put("Sony WF-1000XM4", new float[]{-0.8f, -1.2f, -3.4f, -3.3f, -1.8f, -0.5f, 1.0f, 1.6f, 6.4f, 10.8f});
        MODELS.put("Sony WF-1000XM5", new float[]{2.0f, 0.1f, -2.2f, -1.9f, 1.0f, 1.2f, -1.5f, 1.5f, 0.9f, 4.8f});
        MODELS.put("Apple AirPods Pro", new float[]{2.9f, 1.7f, 1.8f, 0.3f, -4.7f, -0.8f, -1.5f, 2.3f, 5.3f, 0.4f});
        MODELS.put("Apple AirPods Max", new float[]{-4.1f, -0.9f, -1.6f, -2.1f, -0.4f, -2.9f, 1.6f, 2.9f, 4.3f, -10.6f});
        MODELS.put("Samsung Galaxy Buds2 Pro", new float[]{-2.4f, 0.5f, -0.3f, -0.7f, 0.0f, 0.2f, 0.6f, -1.9f, 2.6f, -7.9f});
        MODELS.put("Samsung Galaxy Buds Pro", new float[]{0.2f, 0.0f, -2.3f, -2.2f, -0.1f, 2.7f, 1.7f, 0.7f, -1.4f, -10.5f});
        MODELS.put("Samsung Galaxy Buds Live", new float[]{1.3f, -1.6f, -4.2f, -0.0f, -0.8f, 0.3f, -1.1f, 2.0f, 2.3f, 12f});
        MODELS.put("Samsung Galaxy Buds FE", new float[]{-1.5f, -1.2f, -0.3f, -1.3f, -0.4f, 1.5f, 0.4f, 1.5f, -1.2f, -4.6f});
        MODELS.put("Samsung Galaxy Buds3 Pro", new float[]{-2.1f, -0.7f, -0.6f, 0.5f, 2.9f, -1.3f, -2.7f, 2.9f, -0.8f, -6.4f});
        MODELS.put("Bose QuietComfort 35 II", new float[]{0.8f, -1.0f, -1.7f, -2.3f, -0.5f, 3.0f, 0.8f, -3.0f, 2.6f, 6.6f});
        MODELS.put("Bose QuietComfort 45", new float[]{-1.4f, -1.2f, -2.1f, -0.9f, 0.7f, 2.0f, -0.9f, -1.3f, 1.0f, -10.0f});
        MODELS.put("Bose QuietComfort Earbuds", new float[]{0.7f, 1.5f, 0.2f, 1.5f, -0.5f, 1.1f, -3.2f, 1.7f, -1.1f, -4.9f});
        MODELS.put("Sennheiser HD 600", new float[]{6.9f, 3.3f, -1.1f, -1.6f, 0.6f, -0.8f, 0.1f, -1.0f, 3.9f, -6.5f});
        MODELS.put("Sennheiser HD 650", new float[]{7.0f, 2.6f, -1.2f, -2.2f, 0.5f, -1.0f, 0.7f, -1.2f, 5.1f, -3.6f});
        MODELS.put("Sennheiser Momentum 4 Wireless", new float[]{-9.8f, -2.8f, -3.8f, -2.8f, 1.2f, -1.1f, 6.3f, -0.7f, 0.4f, 0.8f});
        MODELS.put("Audio-Technica ATH-M50x", new float[]{-0.0f, 0.4f, -5.3f, 0.7f, 1.9f, -1.0f, 0.6f, 0.4f, 2.8f, -9.3f});
        MODELS.put("Sony MDR-7506", new float[]{3.8f, -0.9f, -0.2f, 2.1f, 0.5f, 1.7f, 0.3f, -3.0f, -3.0f, 7.9f});
        MODELS.put("AKG K371", new float[]{-3.0f, 1.2f, -1.4f, -1.8f, 0.8f, -0.8f, -0.3f, 3.0f, -0.2f, 4.8f});
        MODELS.put("JBL Tune 760NC", new float[]{-5.5f, -3.0f, -0.8f, -1.2f, 0.5f, 2.6f, 1.2f, -0.8f, -2.1f, -2.1f});
        MODELS.put("Moondrop Chu", new float[]{0.8f, 2.3f, -0.4f, -1.0f, 1.0f, 0.5f, -1.1f, 0.2f, 1.8f, -5.3f});
        MODELS.put("KZ ZSN Pro", new float[]{0.6f, 0.2f, -2.5f, -1.9f, 2.2f, 3.2f, -2.8f, 2.3f, -1.1f, -9.4f});
        MODELS.put("Anker Soundcore Life Q30", new float[]{-5.0f, -5.3f, -6.6f, 1.7f, -3.6f, 4.2f, -2.7f, 5.4f, 1.4f, -11.3f});
        MODELS.put("Google Pixel Buds Pro", new float[]{-2.5f, -0.8f, 0.8f, -0.9f, 0.5f, 0.2f, -1.3f, -2.4f, 5.5f, 4.8f});
    }

    static final String PREFIX = "#";
    static boolean isModel(String sel) { return sel != null && sel.startsWith(PREFIX) && MODELS.containsKey(sel.substring(1)); }
}
