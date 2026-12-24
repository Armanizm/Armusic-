package com.arman.musicplayer;

import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.List;

import static com.arman.musicplayer.MainActivity.MP;
import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.WC;

/**
 * v18.8: Settings › Report a problem (and a prompt on the next launch after a crash). The user writes a few words;
 * the app builds a plain-text report (version, phone, Android, language, the saved crashes, the recent app log)
 * and opens the share sheet so it can go to Arman in Telegram. No server, no analytics: nothing leaves the phone
 * unless the user picks where to send it. A long report goes as an attached .txt (ReportProvider) with a short caption.
 */
final class ProblemReport {
    private ProblemReport() {}

    static final int MAX_LOG_LINES = 200;
    /** Longer reports are attached as a file (Telegram captions/messages are limited to about 4000 characters). */
    static final int INLINE_MAX = 3500;

    // ---------------------------------------------------------------- report text (pure, unit-tested)
    static String build(String version, String device, String android, String lang, String description,
                        List<CrashStore.Crash> crashes, String log, java.util.TimeZone tz) {
        return build(version, device, android, lang, description, crashes, log, tz, null);
    }

    /** v19.0: with [names] (may be empty) the crash traces and the log are scrubbed (scrub); null = as they are. */
    static String build(String version, String device, String android, String lang, String description,
                        List<CrashStore.Crash> crashes, String log, java.util.TimeZone tz, java.util.Map<String, String> names) {
        boolean clean = names != null;
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.US);
        if (tz != null) f.setTimeZone(tz);
        StringBuilder sb = new StringBuilder();
        sb.append("Armusic problem report\n");
        sb.append("App: Armusic ").append(nz(version)).append('\n');
        sb.append("Phone: ").append(nz(device)).append('\n');
        sb.append("Android: ").append(nz(android)).append('\n');
        sb.append("Language: ").append(nz(lang)).append('\n');
        sb.append("\nWhat happened:\n").append(description == null || description.trim().isEmpty() ? "(no description)" : description.trim()).append('\n');
        int n = crashes == null ? 0 : crashes.size();
        sb.append("\nCrashes saved: ").append(n).append('\n');
        for (int i = 0; i < n; i++) {
            CrashStore.Crash c = crashes.get(i);
            sb.append("\n--- crash ").append(i + 1).append(" • ").append(f.format(new java.util.Date(c.time)))
              .append(" • thread ").append(c.thread).append(" ---\n").append(c.trace == null ? "" : clean ? scrub(c.trace.trim(), names) : c.trace.trim()).append('\n');
        }
        String l = lastLines(log, MAX_LOG_LINES);
        if (clean) l = scrub(l, names);
        sb.append("\n--- app log (newest first) ---\n").append(l.isEmpty() ? "(empty)" : l).append('\n');
        return sb.toString();
    }

    /** The first max lines (AppLog.text is newest first, so these are the most recent ones). */
    static String lastLines(String log, int max) {
        if (log == null) return "";
        String s = log.trim();
        if (s.isEmpty()) return "";
        String[] ls = s.split("\n", -1);
        if (ls.length <= max) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < max; i++) b.append(ls[i]).append('\n');
        return b.append("… (").append(ls.length - max).append(" older lines left out)").toString();
    }

    /** The short message that goes with an attached report. */
    static String caption(String version, String device, String description) {
        String d = description == null || description.trim().isEmpty() ? "(no description)" : description.trim();
        if (d.length() > 1500) d = d.substring(0, 1500) + "…";
        return "Armusic problem report • " + nz(version) + " • " + nz(device) + "\n" + d + "\n(Full report in the attached file)";
    }

    static boolean inline(String report) { return report.length() <= INLINE_MAX; }

    static String nz(String s) { return s == null || s.isEmpty() ? "?" : s; }

    // ---------------------------------------------------------------- v19.0 privacy scrub (pure, unit-tested)
    static final String P_PATH = "<path>", P_URI = "<content-uri>", P_FILE = "<file-uri>", P_URL = "<url>",
            P_SONG = "<song>", P_ARTIST = "<artist>", P_ALBUM = "<album>", P_FOLDER = "<folder>";
    private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile("(?i)\\b(?:https?|ftp|rtsp|rtmp|icy|mms)://[^\\s\"'<>]+");
    private static final java.util.regex.Pattern CONTENT = java.util.regex.Pattern.compile("(?i)\\bcontent://[^\\s\"'<>]+");
    private static final java.util.regex.Pattern FILE_URI = java.util.regex.Pattern.compile("(?i)\\bfile://[^\\n\"'<>]*?(?=: | \\(|\\)|\\n|\"|'|$)", java.util.regex.Pattern.MULTILINE);
    /** An absolute path on the phone, spaces allowed: it ends at ": ", " (", ")", a quote or the end of the line. */
    private static final java.util.regex.Pattern PATH = java.util.regex.Pattern.compile(
            "(?<![\\w/.:])/(?:storage|sdcard|mnt|data|Music|Download|Downloads|Documents|DCIM|Podcasts|Audiobooks|emulated|external_files|system/media)(?:/[^\\n\"'<>]*?)?(?=: | \\(|\\)|\\n|\"|'|,\\s|$)",
            java.util.regex.Pattern.MULTILINE);
    /** A path ending in a media/document file name, which may itself hold " (" or ": " (greedy within the line). */
    private static final java.util.regex.Pattern PATH_FILE = java.util.regex.Pattern.compile(
            "(?i)(?<![\\w/.:])/(?:storage|sdcard|mnt|data|Music|Download|Downloads|Documents|DCIM|Podcasts|Audiobooks|emulated|external_files|system/media)/[^\\n\"'<>]*\\.(?:mp3|flac|m4a|mp4|aac|ogg|oga|opus|wav|wma|ape|alac|aiff?|mid|midi|amr|3gp|mka|webm|m3u8?|pls|lrc|txt|jpe?g|png|webp|json|zip|db)(?![\\w])");
    /** Common words that are also song titles; replacing them would only mangle the log. */
    private static final java.util.Set<String> STOP = new java.util.HashSet<>(java.util.Arrays.asList(
            "null", "true", "false", "error", "music", "audio", "track", "tracks", "songs", "radio", "sound", "intro", "outro",
            "play", "pause", "stop", "next", "home", "start", "player", "service", "unknown", "<unknown>", "various artists",
            "album", "artist", "title", "file", "files", "media", "local", "online", "podcast", "download", "downloads", "music folder"));

    /** Replaces web addresses, content:// and file:// links and phone paths with placeholders. */
    static String scrubLinks(String s) {
        if (s == null || s.isEmpty()) return s == null ? "" : s;
        s = CONTENT.matcher(s).replaceAll(P_URI);
        s = FILE_URI.matcher(s).replaceAll(P_FILE);
        s = URL.matcher(s).replaceAll(P_URL);
        s = PATH_FILE.matcher(s).replaceAll(P_PATH);
        s = PATH.matcher(s).replaceAll(P_PATH);
        return s;
    }

    /**
     * Replaces each name (song titles, artists, albums, folders from the library) where it stands as a whole
     * word or phrase. Which names count: {@link #scrubbable} (v20.2: short Persian names too). Longest names first, so
     * "Love Song Live" goes before "Love Song".
     */
    static String scrubNames(String s, java.util.Map<String, String> names) {
        if (s == null || s.isEmpty() || names == null || names.isEmpty()) return s == null ? "" : s;
        List<String> keys = new java.util.ArrayList<>();
        for (String k : names.keySet()) {
            if (k == null) continue;
            String t = k.trim();
            if (!scrubbable(t)) continue;
            keys.add(t);
        }
        keys.sort((x, y) -> Integer.compare(y.length(), x.length()));
        for (String k : keys) {
            if (s.indexOf(k) < 0) continue;
            String ph = names.get(k);
            if (ph == null) ph = names.get(k + " ");
            s = replaceWhole(s, k, ph == null ? P_SONG : ph);
        }
        return s;
    }

    private static String replaceWhole(String s, String k, String ph) {
        StringBuilder b = new StringBuilder(s.length());
        int from = 0, i;
        while ((i = s.indexOf(k, from)) >= 0) {
            int e = i + k.length();
            boolean okL = i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1));
            boolean okR = e >= s.length() || !Character.isLetterOrDigit(s.charAt(e));
            b.append(s, from, i).append(okL && okR ? ph : k);
            from = e;
        }
        return b.append(s, from, s.length()).toString();
    }

    /** Name -> placeholder from library songs (titles, artists, albums, folder names). The first kind found wins. */
    static java.util.Map<String, String> namesOf(List<PlayerService.Track> songs) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        if (songs == null) return m;
        for (PlayerService.Track t : songs) {
            if (t == null || t.live) continue;
            put(m, t.title, P_SONG);
            put(m, t.artist, P_ARTIST);
            put(m, t.album, P_ALBUM);
            if (t.folder != null) {
                String f = t.folder;
                int sl = f.lastIndexOf('/');
                put(m, sl >= 0 ? f.substring(sl + 1) : f, P_FOLDER);
            }
        }
        return m;
    }
    private static void put(java.util.Map<String, String> m, String k, String v) {
        if (k == null) return;
        k = k.trim();
        if (!scrubbable(k)) return;
        if (!m.containsKey(k)) m.put(k, v);
        // v20.2 (review N7): the same name as logs often print it: half-space (ZWNJ) as a space or dropped, lower case
        if (k.indexOf('\u200C') >= 0) {
            putVariant(m, k.replace('\u200C', ' '), v);
            putVariant(m, k.replace("\u200C", ""), v);
        }
        if (k.indexOf(' ') > 0) putVariant(m, k.toLowerCase(java.util.Locale.ROOT), v);   // phrases only: one-word lower case is code
    }
    private static void putVariant(java.util.Map<String, String> m, String k, String v) {
        if (scrubbable(k) && !m.containsKey(k)) m.put(k, v);
    }

    /** v20.2 (review N7): 3-letter Latin names that are also code or log words are never scrubbed. */
    private static final java.util.Set<String> STOP_SHORT = new java.util.HashSet<>(java.util.Arrays.asList(
            "the", "and", "for", "run", "get", "set", "add", "new", "log", "map", "key", "app", "bar", "tag", "uri", "url",
            "api", "sdk", "out", "off", "one", "two", "all", "now", "day", "top", "hot", "red", "mix", "max", "min", "end",
            "nan", "pid", "uid", "tid", "gid", "ok", "id", "on", "in", "at", "to", "of", "is", "it", "no", "fm", "mp3",
            "aac", "ogg", "wav", "eq", "dsp", "gc", "ui", "io", "bg", "sql", "dex", "art", "jni", "cpu", "gpu", "ram"));

    /**
     * v20.2 (review N7): which library names are scrubbed. 4+ characters as before (not common words). Shorter
     * names are scrubbed too when they cannot be confused with the code words a crash trace is full of: a name of 2
     * or 3 characters that has a non-Latin letter (Persian, Arabic, ...), or a 3-letter Latin name that starts with a
     * capital and is not a common word (e.g. "Sia", "Eve"). One-letter names and 2-letter Latin names stay.
     */
    static boolean scrubbable(String t) {
        if (t == null) return false;
        t = t.trim();
        String low = t.toLowerCase(java.util.Locale.ROOT);
        if (t.length() >= 4) return !STOP.contains(low);
        if (t.length() < 2 || STOP_SHORT.contains(low)) return false;
        boolean nonLatin = false, hasLetter = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetter(c)) { hasLetter = true; if (c > 0x024F) nonLatin = true; }
        }
        if (!hasLetter) return false;
        if (nonLatin) return true;
        return t.length() == 3 && Character.isUpperCase(t.charAt(0));
    }

    /** The crash traces and the log are scrubbed; the user's own description is kept as written (they see it all). */
    static String scrub(String s, java.util.Map<String, String> names) { return scrubNames(scrubLinks(s), names); }

    // ---------------------------------------------------------------- Android side
    static String device() { return (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim(); }

    static String androidVersion() { return android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")"; }

    /** Builds the scrubbed report. Background thread: it reads the log and the crash files and scrubs names. */
    static String report(MainActivity a, String lang, String version, String description, List<PlayerService.Track> songs) {
        return build(version, device(), androidVersion(), lang, description,
                CrashStore.list(CrashStore.dir(a)), AppLog.text(a), java.util.TimeZone.getDefault(), namesOf(songs));
    }

    /** What will be shared, exactly: the inline message, or the caption plus the attached file's text. */
    static String previewText(String report, String caption) {
        if (inline(report)) return report;
        return Tr.t("Message:") + "\n" + caption + "\n\n" + Tr.t("Attached file (armusic-report.txt):") + "\n" + report;
    }

    /** Shares exactly [r] (already built and shown in the preview). */
    static void share(MainActivity a, String r, String description) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Armusic problem report");
            if (inline(r)) {
                i.putExtra(Intent.EXTRA_TEXT, r);
            } else {
                File d = new File(a.getCacheDir(), ReportProvider.DIR);
                //noinspection ResultOfMethodCallIgnored
                d.mkdirs();
                File f = new File(d, ReportProvider.NAME);
                CrashStore.write(f, r);
                Uri u = ReportProvider.uri(a);
                i.putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TEXT, caption(a.appVersion(), device(), description));
                i.setClipData(android.content.ClipData.newRawUri("Armusic report", u));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            a.startActivity(Intent.createChooser(i, Tr.t("Send the report to Arman")));
        } catch (android.content.ActivityNotFoundException e) {
            a.toast("No app can share this");
        } catch (Throwable t) {
            AppLog.w(a, "problem report", t);
            a.toast("Couldn't prepare the report");
        }
    }

    /** Settings › Report a problem. v19.0: the user sees the whole report (scrubbed) before anything is shared. */
    static void open(final MainActivity a) {
        LinearLayout col = MoreUi.overlayPage(a, Tr.t("Report a problem"));
        TextView intro = a.text("Write in a few words what went wrong, then send the report to Arman (for example in Telegram). It has the app version, your phone model, the Android version and the app's recent errors. Nothing is sent by itself.",
                Ui.TEXT_SMALL, SUB, false);
        col.addView(intro);
        final EditText in = a.input("What happened? A few words are enough");
        in.setSingleLine(false);
        in.setMinLines(3);
        in.setMaxLines(6);
        in.setGravity(Gravity.TOP | Gravity.START);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setContentDescription(Tr.t("Description of the problem"));
        LinearLayout.LayoutParams il = a.lp(MP, WC, 0); il.topMargin = a.dp(12);
        col.addView(in, il);
        int n = CrashStore.list(CrashStore.dir(a)).size();
        String cnt = Tr.on ? Tr.faDigits(String.valueOf(n)) : String.valueOf(n);
        final String saved = Tr.t("Crashes saved on this phone: ") + cnt;
        TextView c = a.text("", Ui.TEXT_SMALL, SUB, false);
        c.setText(saved);
        LinearLayout.LayoutParams cl = a.lp(WC, WC, 0); cl.topMargin = a.dp(10);
        col.addView(c, cl);
        final TextView send = a.pill("Show the report", true);
        send.setContentDescription(Tr.t("Show the report before sending"));
        LinearLayout.LayoutParams sl = a.lp(WC, WC, 0); sl.topMargin = a.dp(14);
        col.addView(send, sl);
        final TextView note = a.text("This is exactly what will be shared. File paths, web addresses and song, artist, album and folder names were replaced with placeholders like <song>.",
                Ui.TEXT_SMALL, SUB, false);
        note.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams nl = a.lp(MP, WC, 0); nl.topMargin = a.dp(12);
        col.addView(note, nl);
        final android.widget.ScrollView sv = new android.widget.ScrollView(a);
        final TextView pv = a.text("", Ui.TEXT_SMALL, MainActivity.TXT, false);
        pv.setTypeface(android.graphics.Typeface.MONOSPACE);
        pv.setTextIsSelectable(true);
        pv.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        pv.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        pv.setBackground(a.round(MainActivity.CARD, a.dp(12)));
        sv.addView(pv);
        sv.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams vl = a.lp(MP, 0, 1); vl.topMargin = a.dp(8);
        col.addView(sv, vl);
        final String[] built = {null};
        final String lang = "fa".equals(a.prefs.getString("lang", "en")) ? "Persian" : "English";
        final String ver = a.appVersion();
        in.addTextChangedListener(new android.text.TextWatcher() {   // a changed description needs a new preview
            @Override public void beforeTextChanged(CharSequence x, int s1, int c1, int a1) {}
            @Override public void onTextChanged(CharSequence x, int s1, int b1, int c1) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                if (built[0] == null) return;
                built[0] = null;
                send.setText(Tr.t("Show the report"));
            }
        });
        send.setOnClickListener(x -> {
            final String desc = in.getText().toString();
            if (built[0] != null) { share(a, built[0], desc); return; }
            send.setEnabled(false);
            final List<PlayerService.Track> songs = new java.util.ArrayList<>(a.lib.localSnap.get());   // v19.1: snapshot
            for (PlayerService.Track t : PlaybackState.get().queue()) songs.add(t);
            AppExecutors.io().execute(() -> {
                String r;
                try { r = report(a, lang, ver, desc, songs); } catch (Throwable t) { AppLog.w("report build", t); r = null; }
                final String fr = r;
                a.ui.post(() -> {
                    send.setEnabled(true);
                    if (fr == null) { a.toast("Couldn't prepare the report"); return; }
                    built[0] = fr;
                    pv.setText(previewText(fr, caption(ver, device(), desc)));
                    note.setVisibility(android.view.View.VISIBLE);
                    sv.setVisibility(android.view.View.VISIBLE);
                    sv.scrollTo(0, 0);
                    send.setText(Tr.t("Send report"));
                    send.setContentDescription(Tr.t("Send the report to Arman"));
                });
            });
        });
    }

    /** Call early in onCreate: after a crash that closed the app, offer the report once. */
    static void launchCheck(final MainActivity a) {
        try {
            final File d = CrashStore.dir(a);
            if (!CrashStore.pending(d)) return;
            final boolean bg = CrashStore.pendingBackground(d);   // v19.0: the app kept running, part of it failed
            CrashStore.clearPending(d);
            a.ui.postDelayed(() -> {
                try {
                    if (a.isFinishing()) return;
                    a.new SBuilder(a).setTitle(Tr.t(bg ? "Armusic ran into an error" : "Armusic closed unexpectedly"))
                            .setMessage(Tr.t(bg ? "Part of Armusic stopped with an error last time. Want to send a short report so it can be fixed?"
                                    : "Armusic closed unexpectedly last time. Want to send a short report so it can be fixed?"))
                            .setPositiveButton(Tr.t("Report a problem"), (dl, w) -> open(a))
                            .setNegativeButton(Tr.t("Not now"), null).show();
                } catch (Throwable t) { AppLog.w("crash prompt", t); }
            }, 1800);
        } catch (Throwable t) { AppLog.w("launchCheck", t); }
    }
}
