package com.arman.musicplayer;

/** v21.8: a subtitle like "محمدرضا شجریان • 4:53" mixes Persian and numbers; in a left-to-right row the
 *  digits glued onto the Persian run and the parts came out in the wrong order ("4:53 • محمدرضا شجریان").
 *  Each part between bullets is isolated (FSI … PDI), so every part keeps its own direction and the parts
 *  stay in reading order. */
final class Bidi {
    private Bidi() { }
    static final char FSI = '\u2068', PDI = '\u2069';
    static final String SEP = " • ";

    static String iso(CharSequence s) {
        if (s == null) return null;
        String t = s.toString();
        if (t.isEmpty() || !hasRtl(t) || t.indexOf(FSI) >= 0) return t;
        StringBuilder b = new StringBuilder(t.length() + 8);
        int from = 0;
        while (true) {
            int k = t.indexOf(SEP, from);
            String part = k < 0 ? t.substring(from) : t.substring(from, k);
            if (!part.isEmpty()) b.append(FSI).append(part).append(PDI);
            if (k < 0) break;
            b.append(SEP);
            from = k + SEP.length();
        }
        return b.toString();
    }

    static boolean hasRtl(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x0590 && c <= 0x08FF) || (c >= 0xFB1D && c <= 0xFDFF) || (c >= 0xFE70 && c <= 0xFEFF)) return true;
        }
        return false;
    }
}
