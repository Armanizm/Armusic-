package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v27.7: slow frames by place (Library, Now playing, Settings…) this session, for App health. Only frames the
 * app really draws are counted, so an idle screen adds nothing. Thread: the main thread writes, App health reads.
 */
final class FrameStats {
    static final int MIN_FRAMES = 120;   // fewer than this is too little to judge a place
    final Map<String, int[]> byPlace = new HashMap<>();   // place -> {frames, slow}
    int frames, slow;

    synchronized void add(String place, boolean isSlow) {
        if (place == null || place.isEmpty()) place = "Other";
        int[] c = byPlace.get(place);
        if (c == null) { c = new int[2]; byPlace.put(place, c); }
        c[0]++; frames++;
        if (isSlow) { c[1]++; slow++; }
    }

    /** Percent of slow frames, 0..100; -1 with nothing to judge. Pure. */
    static int pct(int slow, int frames) { return frames <= 0 ? -1 : Math.round(slow * 100f / frames); }

    /** The places with the most stutter (by share of slow frames, enough frames only), worst first. */
    synchronized List<String[]> worst(int n) {
        List<Map.Entry<String, int[]>> l = new ArrayList<>();
        for (Map.Entry<String, int[]> e : byPlace.entrySet()) if (e.getValue()[0] >= MIN_FRAMES && e.getValue()[1] > 0) l.add(e);
        l.sort((a, b) -> Float.compare(b.getValue()[1] / (float) b.getValue()[0], a.getValue()[1] / (float) a.getValue()[0]));
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, l.size()); i++) {
            int[] c = l.get(i).getValue();
            out.add(new String[]{l.get(i).getKey(), pct(c[1], c[0]) + "%"});
        }
        return out;
    }

    synchronized void reset() { byPlace.clear(); frames = 0; slow = 0; }
}
