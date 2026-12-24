package com.arman.musicplayer;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v25.7: CUE sheets. A whole album ripped as one file with a .cue next to it (or a CUESHEET tag inside a FLAC)
 * gets its songs as chapters: "Tracks in this file" in the song menu and the chapter buttons jump between them.
 * The file itself plays exactly as before; nothing in the player changes.
 */
final class Cue {
    private Cue() {}

    /** "mm:ss:ff" (75 frames a second) → ms, or -1. Pure. */
    static long index(String s) {
        String[] p = s.trim().split(":");
        if (p.length != 3) return -1;
        try {
            long m = Long.parseLong(p[0]), sec = Long.parseLong(p[1]), f = Long.parseLong(p[2]);
            if (m < 0 || sec < 0 || sec > 59 || f < 0 || f > 74) return -1;
            return m * 60_000 + sec * 1000 + f * 1000 / 75;
        } catch (NumberFormatException e) { return -1; }
    }

    static String unquote(String s) {
        s = s.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        return s.trim();
    }

    /** The songs of a CUE sheet as chapters. [fileName] (may be null) keeps only the tracks of that FILE. Pure. */
    static List<Chapters.Ch> parse(String cue, String fileName) {
        List<Chapters.Ch> out = new ArrayList<>();
        if (cue == null) return out;
        String discBy = "", curFile = null, title = null, by = null;
        int files = 0; boolean inTrack = false, fileOk = true;
        String want = fileName == null ? null : stem(fileName);
        for (String raw : cue.replace("\r", "").split("\n")) {
            String line = raw.trim();
            if (line.startsWith("\uFEFF")) line = line.substring(1);
            String up = line.toUpperCase(Locale.ROOT);
            if (up.startsWith("FILE ")) {
                files++;
                String rest = line.substring(5).trim();
                int q = rest.lastIndexOf('"');
                curFile = q > 0 ? unquote(rest.substring(0, q + 1)) : rest.split("\\s+")[0];
                fileOk = want == null || stem(curFile).equals(want);
                inTrack = false;
            } else if (up.startsWith("TRACK ")) {
                inTrack = true; title = null; by = null;
            } else if (up.startsWith("TITLE ")) {
                if (inTrack) title = unquote(line.substring(6));
            } else if (up.startsWith("PERFORMER ")) {
                if (inTrack) by = unquote(line.substring(10)); else discBy = unquote(line.substring(10));
            } else if (up.startsWith("INDEX 01 ") && inTrack && fileOk) {
                long ms = index(line.substring(9));
                if (ms < 0) continue;
                String name = title == null || title.isEmpty() ? Tr.t("Track") + " " + (out.size() + 1) : title;
                if (by != null && !by.isEmpty() && !by.equalsIgnoreCase(discBy)) name = by + " – " + name;
                if (out.isEmpty() || ms > out.get(out.size() - 1).ms) out.add(new Chapters.Ch(ms, name));
            }
        }
        // A sheet for several files whose names don't match ours says nothing about this file.
        if (want != null && files > 1 && out.isEmpty()) return out;
        return out.size() >= 2 ? out : new ArrayList<>();
    }

    /** File name without folders and extension, lower case. Pure. */
    static String stem(String name) {
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        int d = n.lastIndexOf('.');
        if (d > 0) n = n.substring(0, d);
        return n.toLowerCase(Locale.ROOT).trim();
    }

    static String text(byte[] b) throws Exception {
        String s = new String(b, "UTF-8");
        if (s.indexOf('\uFFFD') >= 0) s = new String(b, "windows-1256");
        return s;
    }

    /** Only long local files are worth a look (an album in one file). */
    static boolean candidate(PlayerService.Track t) {
        return t != null && !t.live && t.duration >= 8 * 60_000 && t.uri != null
                && !"Podcast".equals(t.source) && !"Audiobook".equals(t.source);
    }

    static boolean has(PlayerService.Track t) { return t != null && t.chapIn != null && Chapters.decode(t.chapIn).size() >= 2; }

    private static final java.util.Set<String> checked = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Looks for a sheet in the background once per song; fills t.chapIn when one is found. */
    static void attachAsync(Context c, final PlayerService.Track t) {
        if (!candidate(t) || t.chapIn != null || !checked.add(t.uri)) return;
        final Context app = c.getApplicationContext();
        AppExecutors.bg().execute(() -> {
            try {
                List<Chapters.Ch> l = find(app, t);
                String enc = Chapters.encode(l);
                if (enc != null) { t.chapIn = enc; AppLog.i(app, "Cue: " + l.size() + " tracks in " + stem(t.path == null ? t.title : t.path)); }
            } catch (Throwable e) { AppLog.w("Cue", e); }
        });
    }

    static List<Chapters.Ch> find(Context c, PlayerService.Track t) throws Exception {
        String path = t.path;
        if (path != null) {
            File f = new File(path);
            String name = f.getName();
            int dot = path.lastIndexOf('.');
            List<File> tries = new ArrayList<>();
            if (dot > 0) tries.add(new File(path.substring(0, dot) + ".cue"));
            tries.add(new File(path + ".cue"));
            File dir = f.getParentFile();
            File[] all = dir == null ? null : dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".cue"));
            if (all != null) for (File x : all) if (!tries.contains(x)) tries.add(x);
            for (File x : tries) {
                if (!x.isFile() || !x.canRead() || x.length() > 200_000) continue;
                byte[] b = new byte[(int) x.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(x)) { Lyr.read(in, b); }
                List<Chapters.Ch> l = parse(text(b), name);
                if (!l.isEmpty()) return l;
            }
        }
        return parse(embedded(c, Uri.parse(t.uri)), null);
    }

    /** A CUESHEET Vorbis comment inside a FLAC file. */
    static String embedded(Context c, Uri u) throws Exception {
        if (!"content".equals(u.getScheme()) && !"file".equals(u.getScheme())) return null;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) return null;
            byte[] head = new byte[10];
            if (Lyr.read(in, head) < 10) return null;
            if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') return Lyr.flacTag(in, head, "CUESHEET");
        }
        return null;
    }
}
