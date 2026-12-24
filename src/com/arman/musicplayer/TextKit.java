package com.arman.musicplayer;

import java.net.URLEncoder;

/**
 * v19.3 (coupling step 3) Pure text helpers that lived in MainActivity: time formats, title clean-up for matching
 * and lyrics search, safe file names, URL encoding. No Android state, so any class (and any thread) can use them
 * without a MainActivity. MainActivity keeps thin static delegates so existing callers are unchanged.
 */
final class TextKit {
    private TextKit() {}

    /** 3:07 or 1:02:03 for a position/duration in ms. */
    static String mmss(int ms) {
        int sec = ms / 1000;
        return sec >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
                : String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    /** Minutes:seconds for a long duration (minutes not wrapped into hours). */
    static String fmt(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }

    /** A title reduced to letters and digits, without "(Official video)", "[HD]", "320kbps" and the like, for matching. */
    static String normTitle(String s) {
        if (s == null) return "";
        String l = s.toLowerCase(java.util.Locale.ROOT);
        l = l.replaceAll("\\(.*?\\)|\\[.*?\\]", " ");
        l = l.replaceAll("\\b(official|audio|video|lyrics?|hq|hd|remaster(ed)?|\\d{3}\\s?kbps)\\b", " ");
        l = l.replaceAll("[^\\p{L}\\p{N}]+", "");
        return l;
    }

    /** A readable title without "(Official audio)"-style tags, a leading track number or underscores. */
    static String cleanTitle(String s) {
        if (s == null) return "";
        s = s.replaceAll("(?i)\\((official|lyric|lyrics|audio|video|hd|hq|remaster(ed)?)[^)]*\\)", "")
             .replaceAll("(?i)\\[(official|lyric|lyrics|audio|video|hd|hq)[^]]*]", "")
             .replaceAll("^\\d{1,3}[ .\\-_]+", "")
             .replace('_', ' ').trim();
        return s;
    }

    /** A file name without characters Android/FAT storage refuses, at most 90 characters. */
    static String safeName(String s) {
        s = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return s.length() > 90 ? s.substring(0, 90) : s;
    }

    /** UTF-8 URL encoding; the input unchanged if that fails. */
    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }
}
