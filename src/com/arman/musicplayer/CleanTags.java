package com.arman.musicplayer;

import java.util.regex.Pattern;

/**
 * v20.7: tidy names for display. Songs saved from Telegram channels and download sites carry their source in the
 * tags ("Telegram: @Pen_Musix", "Ali Darabifar (@Emotional_Collapse)", "Song | t.me/xyz", "Song.mp3") and
 * often no artist tag at all, with "Artist - Title" in the title instead.
 *
 * Only what the app shows changes: the file and its tags are never touched, and the tag editor still writes
 * whatever the user types. Settings › Library › "Tidy song names" (pref {@code cleanTags}, on by default)
 * turns it off. Pure string logic, unit-tested in CleanTagsTest.
 */
final class CleanTags {
    private CleanTags() {}

    static final String UNKNOWN_ARTIST = "Unknown artist";

    private static final Pattern URL = Pattern.compile(
            "(?i)(https?://[^\\s\\)\\]\\}]+|www\\.[^\\s\\)\\]\\}]+|\\b(t|telegram)\\.me/[^\\s\\)\\]\\}]+|\\b[\\w-]+\\.(com|net|org|ir)(/[^\\s\\)\\]\\}]*)?\\b)");
    /** A bracketed part that only names a source: (@x), [t.me/x], {Telegram}, (کانال ...), (Telegram: @x) */
    private static final Pattern BRACKET_SOURCE = Pattern.compile(
            "(?i)[\\(\\[\\{（【][^\\)\\]\\}）】]*(@|telegram|تلگرام|کانال|channel|instagram|اینستاگرام|join)[^\\)\\]\\}）】]*[\\)\\]\\}）】]");
    /** "Telegram: @x", "کانال تلگرام @x", "Channel @x", "IG: @x" */
    private static final Pattern LABEL_HANDLE = Pattern.compile(
            "(?i)(کانال\\s*تلگرام|کانال|تلگرام|telegram\\s*channel|telegram|channel|instagram|اینستاگرام|ig|join)\\s*[:：\\-]?\\s*@[\\w.]+");
    private static final Pattern HANDLE = Pattern.compile("(?<![\\w@])@[A-Za-z0-9_][A-Za-z0-9_.]{2,}");
    private static final Pattern LONE_LABEL = Pattern.compile("(?i)^(telegram|تلگرام|کانال|channel)\\s*[:：]?$");
    private static final Pattern AUDIO_EXT = Pattern.compile("(?i)\\.(mp3|m4a|flac|wav|ogg|opus|aac|wma)$");
    private static final Pattern EMPTY_BRACKETS = Pattern.compile("[\\(\\[\\{（【]\\s*[\\)\\]\\}）】]");
    private static final Pattern EDGE_JUNK = Pattern.compile("^[\\s\\-–—|•:：_~،,]+|[\\s\\-–—|•:：_~،,]+$");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\u00A0]{2,}");

    /** One name (title, artist or album) without its source marks; the original when nothing would be left. */
    static String name(String s) {
        if (s == null) return null;
        String o = s.trim();
        String r = strip(o);
        return r.isEmpty() ? o : r;
    }

    /** The name without source marks; empty when it was nothing but a source ("Telegram: @x"). */
    static String strip(String o) {
        if (o == null) return "";
        o = o.trim();
        if (o.isEmpty()) return o;
        String r = o;
        r = BRACKET_SOURCE.matcher(r).replaceAll(" ");
        r = LABEL_HANDLE.matcher(r).replaceAll(" ");
        r = URL.matcher(r).replaceAll(" ");
        r = HANDLE.matcher(r).replaceAll(" ");
        r = AUDIO_EXT.matcher(r.trim()).replaceAll("");
        r = EMPTY_BRACKETS.matcher(r).replaceAll(" ");
        r = SPACES.matcher(r).replaceAll(" ");
        r = r.replaceAll("\\s*([|•])\\s*([|•]\\s*)+", " $1 ");   // "a | | b" -> "a | b"
        r = EDGE_JUNK.matcher(r).replaceAll("").trim();
        if (r.isEmpty() || LONE_LABEL.matcher(r).matches()) return "";
        return r;
    }

    static boolean unknownArtist(String a) {
        if (a == null) return true;
        String t = a.trim();
        return t.isEmpty() || t.equals("<unknown>") || t.equalsIgnoreCase(UNKNOWN_ARTIST) || t.equalsIgnoreCase("unknown");
    }

    /**
     * Title and artist for display: {title, artist}. With no real artist and a title like "Artist - Title",
     * the part before the first " - " becomes the artist.
     */
    static String[] song(String title, String artist) {
        String t = name(title), a = unknownArtist(artist) ? null : strip(artist);
        if (a == null || a.isEmpty() || unknownArtist(a)) {
            a = UNKNOWN_ARTIST;
            if (t != null) {
                int i = t.indexOf(" - ");
                if (i < 0) i = t.indexOf(" – ");
                if (i > 0 && i < t.length() - 3) {
                    String left = t.substring(0, i).trim(), right = t.substring(i + 3).trim();
                    if (!left.isEmpty() && !right.isEmpty() && left.length() <= 40 && !left.matches("\\d+")) {
                        a = left; t = right;
                    }
                }
            }
        }
        return new String[]{t, a};
    }
}
