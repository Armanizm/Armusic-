package com.arman.musicplayer;

import java.io.File;

/**
 * v24.0: file names for the caches (web answers, covers, saved online songs). The old names used a 32-bit
 * hash, so two different addresses could share one file and show the wrong cover or play the wrong song.
 * The new names use a 64-bit hash; a file under its old name is renamed the first time it is asked for,
 * so nothing already saved is lost or downloaded again.
 */
final class CacheKey {
    private CacheKey() {}

    /** 64-bit FNV-1a over the characters, as hex. */
    static String h64(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; }
        return Long.toHexString(h);
    }

    static String name(String s, String ext) { return "k" + h64(s) + "_" + Integer.toHexString(s.length()) + ext; }

    /** [newName] in [dir]; an old-named copy is moved over to it first. */
    static File pick(File dir, String newName, String oldName) {
        File f = new File(dir, newName);
        if (oldName != null && !f.exists()) {
            File old = new File(dir, oldName);
            if (old.exists() && !old.renameTo(f)) return old;
        }
        return f;
    }
}
