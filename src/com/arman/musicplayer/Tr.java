package com.arman.musicplayer;

/** Persian UI dictionary. Keys are the exact English UI strings. */
final class Tr {
    /** v22.7: the last 1500 lines worked out from prefixes and templates (regexes are too slow to rerun while scrolling). */
    static final java.util.Map<String, String> MEMO = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 1500; }
    });

    static final java.util.HashMap<String,String> FA = new java.util.HashMap<>();
    static final java.util.ArrayList<String> PRE = new java.util.ArrayList<>();
    static boolean on;
    // v24.1: the Persian words live in fa.tsv (a resource file) instead of 1,300 lines of code. They are read once,
    // only when Persian is on, so the English app never builds the dictionary and the code itself is smaller.
    private static volatile boolean loaded;
    static void ensure() {
        if (loaded) return;
        synchronized (Tr.class) {
            if (loaded) return;
            try (java.io.InputStream in = Tr.class.getResourceAsStream("/com/arman/musicplayer/fa.tsv")) {
                if (in != null) readTsv(new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8), 32768));
                else AppLog.w("Tr", new IllegalStateException("fa.tsv missing"));
            } catch (Throwable t) { AppLog.w("Tr", t); }
            loaded = true;
        }
    }
    static void readTsv(java.io.BufferedReader r) throws java.io.IOException {
        String line;
        while ((line = r.readLine()) != null) {
            if (line.length() < 3 || line.charAt(1) != '\t') continue;
            int tab = line.indexOf('\t', 2);
            String a = un(tab < 0 ? line.substring(2) : line.substring(2, tab)), b = tab < 0 ? null : un(line.substring(tab + 1));
            switch (line.charAt(0)) {
                case 'F': if (b != null) FA.put(a, b); break;
                case 'P': PRE.add(a); break;
                case 'T': if (b != null) tpl(a, b); break;
                default: break;
            }
        }
    }
    static String un(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder o = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { char n = s.charAt(++i); o.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n); }
            else o.append(c);
        }
        return o.toString();
    }
    /** The dictionary, loaded. */
    static java.util.Map<String, String> fa() { ensure(); return FA; }
    /** v18.3 plurals: "1 song" / "5 songs" in English; Persian counts take the singular noun ("۵ آهنگ" style, digits kept). */
    static String count(int n, String one, String other) {
        String w = n == 1 ? one : other;
        if (on) { ensure(); String f = FA.get(w); if (f != null) w = f; }
        return (on ? faDigits(String.valueOf(n)) : String.valueOf(n)) + " " + w;
    }
    /** v18.7: Persian digits for numbers shown in Persian UI. */
    static String faDigits(String d) {
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) { char c = d.charAt(i); b.append(c >= '0' && c <= '9' ? (char) ('\u06F0' + (c - '0')) : c); }
        return b.toString();
    }
    /** Translate an exact string, or a known prefix like "Added " / "Title: ". */
    static String t(CharSequence cs) {
        if (!on || cs == null) return cs == null ? null : cs.toString();
        String s = cs.toString();
        ensure();
        String v = FA.get(s); if (v != null) return v;
        String m0 = MEMO.get(s); if (m0 != null) return m0;   // v22.7: each line is worked out once, not on every pass
        String r0 = build(s);
        MEMO.put(s, r0);
        return r0;
    }

    private static String build(String s) {
        // v14.7: sentences built from pieces ("Live Ambient radio • full songs", "Added to “Chill”").
        // v27.5: tried before the prefixes, so "Finding Jazz stations…" uses its whole-line template, not "Finding " + English.
        try {
            for (Object[] tp : TPL) {
                java.util.regex.Matcher m = ((java.util.regex.Pattern) tp[0]).matcher(s);
                if (!m.matches()) continue;
                String r = (String) tp[1];
                for (int g = m.groupCount(); g >= 1; g--) { String part = m.group(g) == null ? "" : m.group(g); String tr = FA.get(part); if (tr == null && part.matches("\\d+")) tr = faDigits(part); r = r.replace("$" + g, tr != null ? tr : part); }
                return r;
            }
        } catch (Throwable ignored) { L.d("Tr/t", ignored); }
        for (String k : PRE) if (s.startsWith(k)) { String r = FA.get(k) + s.substring(k.length()); if (r.endsWith(" min")) r = r.substring(0, r.length() - 4) + " دقیقه"; return r; }
        try {
            if (s.contains(" • ")) {   // translate each known piece of a "A • B • C" line
                String[] parts = s.split(" • ", -1);
                boolean any = false;
                for (int i = 0; i < parts.length; i++) { String tr = FA.get(parts[i]); if (tr != null) { parts[i] = tr; any = true; } }
                if (any) return android.text.TextUtils.join(" • ", parts);
            }
        } catch (Throwable ignored) { L.d("Tr/t", ignored); }
        return s;
    }
    static final java.util.ArrayList<Object[]> TPL = new java.util.ArrayList<>();
    static void tpl(String re, String fa) { TPL.add(new Object[]{java.util.regex.Pattern.compile(re), fa}); }
    /** Views that show the user's own content (song titles, artist names) are never translated. */
    static final java.util.Set<android.view.View> RAW = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<android.view.View, Boolean>());
    static <T extends android.view.View> T raw(T v) { if (v != null) RAW.add(v); return v; }
    /** v27.5: sets a line built in code, translated at once in Persian (no English flash before the next tree walk);
     *  views marked raw (song titles, artist names) are set exactly as given. Lint-clean replacement for setText. */
    static void text(android.widget.TextView tv, CharSequence s) {
        if (tv == null) return;
        tv.setText(on && !RAW.contains(tv) ? cs(s) : s);
    }
    static CharSequence cs(CharSequence c) { if (!on || c == null || c instanceof android.text.Spanned) return c; return t(c); }
    /** v22.7: the same walk, skipping hidden screens (Settings, Now Playing while closed); they are translated when shown. */
    static void visibleTree(android.view.View v) {
        if (!on || v == null || v.getVisibility() != android.view.View.VISIBLE) return;
        if (RAW.contains(v)) return;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) visibleTree(g.getChildAt(i));
        } else tree(v);
    }
    /** Walk a view tree and translate every TextView whose text is a known UI string. */
    static void tree(android.view.View v) {
        if (!on || v == null) return;
        if (RAW.contains(v)) return;
        if (v instanceof android.widget.TextView) { android.widget.TextView tv = (android.widget.TextView) v; CharSequence c = tv.getText(); if (c != null && c.length() > 0 && !(c instanceof android.text.Spanned)) { String n = t(c); if (!n.contentEquals(c)) tv.setText(n); } CharSequence h = tv.getHint(); if (h != null) { String n = t(h); if (!n.contentEquals(h)) tv.setHint(n); } }
        if (v instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) tree(g.getChildAt(i)); }
    }
    static void menu(android.view.Menu m) { if (!on || m == null) return; for (int i = 0; i < m.size(); i++) { android.view.MenuItem it = m.getItem(i); it.setTitle(t(it.getTitle())); if (it.hasSubMenu()) menu(it.getSubMenu()); } }
}
