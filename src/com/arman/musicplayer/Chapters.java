package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v24.2: podcast chapters, from three keyless places: a Podcasting 2.0 chapters file (podcast:chapters),
 * Podlove chapters inside the feed (psc:chapter), and the "12:34 Topic" lines many shows put in their notes.
 */
final class Chapters {
    private Chapters() {}

    static final class Ch {
        final long ms; final String title;
        Ch(long ms, String title) { this.ms = ms; this.title = title; }
    }

    /** "1:02:03", "12:34", "75" (seconds), "00:01:02.500" -> ms, or -1. */
    static long parseTime(String s) {
        if (s == null) return -1;
        s = digits(s.trim());
        if (s.isEmpty()) return -1;
        try {
            double sec = 0;
            for (String part : s.split(":")) sec = sec * 60 + Double.parseDouble(part);
            return sec < 0 ? -1 : Math.round(sec * 1000);
        } catch (NumberFormatException e) { return -1; }
    }

    /** Persian and Arabic digits -> 0-9. */
    static String digits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            else if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            b.append(c);
        }
        return b.toString();
    }

    private static final Pattern LINE = Pattern.compile("^[\\s\\-–—•*\\[(]*((?:\\d{1,2}:)?\\d{1,2}:\\d{2})[\\])]?\\s*[\\-–—:|.)]*\\s*(.{2,120}?)\\s*$");
    private static final Pattern TRAIL = Pattern.compile("^\\s*(.{2,120}?)\\s*[\\-–—(\\[]+\\s*((?:\\d{1,2}:)?\\d{1,2}:\\d{2})[\\])]?\\s*$");

    /** "12:34 Topic" (or "Topic - 12:34") lines in episode notes; needs 3 or more, in time order. */
    static List<Ch> fromText(String notes) {
        List<Ch> out = new ArrayList<>();
        if (notes == null || notes.isEmpty()) return out;
        if (stamps(notes) < 3) return out;   // cheap check first: most notes have no timestamps at all
        String t = notes.replaceAll("(?i)<br\\s*/?>|</p>|</li>|</div>|<p[^>]*>|<li[^>]*>", "\n")
                .replaceAll("<[^>]+>", "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"");
        t = digits(t);
        long last = -1;
        for (String line : t.split("\n")) {
            if (line.length() > 200) continue;
            String time = null, title = null;
            Matcher m = LINE.matcher(line);
            if (m.find()) { time = m.group(1); title = m.group(2); }
            else { Matcher m2 = TRAIL.matcher(line); if (m2.find()) { title = m2.group(1); time = m2.group(2); } }
            if (time == null) continue;
            long ms = parseTime(time);
            if (ms < 0 || ms <= last) continue;
            out.add(new Ch(ms, title.trim()));
            last = ms;
        }
        if (out.size() < 3) out.clear();
        return out;
    }

    static boolean dig(char c) { return (c >= '0' && c <= '9') || (c >= '\u06F0' && c <= '\u06F9') || (c >= '\u0660' && c <= '\u0669'); }

    /** How many "d:dd" spots the text has (stops counting at 3). */
    static int stamps(String s) {
        int n = 0;
        for (int i = 1; i + 2 < s.length() && n < 3; i++)
            if (s.charAt(i) == ':' && dig(s.charAt(i - 1)) && dig(s.charAt(i + 1)) && dig(s.charAt(i + 2))) n++;
        return n;
    }

    /** Podcasting 2.0 JSON chapters. */
    static List<Ch> fromJson(String json) {
        List<Ch> out = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONObject(json).optJSONArray("chapters");
            if (a == null) return out;
            long last = -1;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null || !o.optBoolean("toc", true)) continue;
                long ms = Math.round(o.optDouble("startTime", -1) * 1000);
                String title = o.optString("title", "").trim();
                if (ms < 0 || ms <= last || title.isEmpty()) continue;
                out.add(new Ch(ms, title)); last = ms;
            }
        } catch (Exception e) { AppLog.w("Chapters json", e); }
        return out;
    }

    static String encode(List<Ch> l) {
        if (l == null || l.size() < 2) return null;
        StringBuilder b = new StringBuilder();
        for (Ch c : l) b.append(c.ms).append('\t').append(c.title.replace('\n', ' ').replace('\t', ' ')).append('\n');
        return b.toString();
    }

    static List<Ch> decode(String s) {
        List<Ch> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            try { out.add(new Ch(Long.parseLong(line.substring(0, tab)), line.substring(tab + 1))); } catch (NumberFormatException ignored) { L.d("Chapters", ignored); }
        }
        return out;
    }

    /** Index of the chapter playing at [pos], or -1 before the first. */
    static int indexAt(List<Ch> l, long pos) {
        int k = -1;
        for (int i = 0; i < l.size(); i++) if (l.get(i).ms <= pos + 500) k = i; else break;
        return k;
    }

    /** The chapters of [t], from what it carries. A chapters file is fetched once (background thread only). */
    static List<Ch> load(PlayerService.Track t) {
        if (t == null) return new ArrayList<>();
        if (t.chapIn != null) return decode(t.chapIn);
        List<Ch> l = new ArrayList<>();
        if (t.chapUrl != null) {
            try { l = fromJson(Net.get(t.chapUrl)); } catch (Exception e) { AppLog.w("Chapters fetch", e); }
        }
        if (l.size() < 2 && t.desc != null) l = fromText(t.desc);
        String enc = encode(l);
        if (enc != null) t.chapIn = enc;
        return l;
    }

    static String clock(long ms) {
        long s = ms / 1000;
        String r = s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
        return Tr.on ? Tr.faDigits(r) : r;
    }
}
