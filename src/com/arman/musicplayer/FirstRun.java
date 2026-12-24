package com.arman.musicplayer;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v20.0 first-run guide, three short steps: language, which folders count as music, and a Simple / Full app.
 * Shown once on a fresh install (not after an update), skippable at every step, and reachable again from
 * Settings › Backup & help › Setup guide (v20.3).
 */
final class FirstRun {
    static final String DONE = "firstRunDone", STEP = "firstRunStep", FROM_SETTINGS = "firstRunFromSettings";
    static final int STEPS = 3;

    final MainActivity ma; final UiKit kit; final LibraryState lib;
    private FrameLayout root;
    private LinearLayout body;
    private int step;
    private boolean simple;
    private final Map<String, Boolean> folderPick = new LinkedHashMap<>();

    FirstRun(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- pure rules (unit-tested) ----------

    /** Which step to open at start: a step saved before a language switch wins; else step 0 on a fresh install; else none (-1). */
    static int startStep(boolean done, boolean isUpdate, int resumeStep) {
        if (resumeStep >= 0 && resumeStep < STEPS) return resumeStep;
        if (done || isUpdate) return -1;
        return 0;
    }

    /** Folders that usually hold voice notes, call recordings or system sounds start unticked. */
    static boolean suggestHidden(String folder) {
        if (folder == null) return false;
        String f = folder.toLowerCase(Locale.ROOT);
        String[] junk = {"whatsapp", "/recordings", "/recorder", "sound_recorder", "soundrecorder", "voice recorder", "voice notes",
                "voicenotes", "/call", "callrecord", "/notifications", "/ringtones", "/alarms", "/audiorecord"};
        for (String j : junk) if (has(f, j)) return true;
        return false;
    }

    /** v20.5: a "/name" entry must be a whole folder name ("/call" matches /Call and /Call recordings, not /Callisto). */
    static boolean has(String f, String j) {
        if (!j.startsWith("/")) return f.contains(j);
        for (int i = f.indexOf(j); i >= 0; i = f.indexOf(j, i + 1)) {
            int e = i + j.length();
            if (e >= f.length() || !Character.isLetter(f.charAt(e))) return true;
        }
        return false;
    }

    /** Section switches for a preset. Simple keeps the core app (Library, Now Playing, lyrics) plus Radio. */
    static Map<String, Boolean> preset(boolean simple) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (String k : Sections.KEYS) m.put(k, !simple || Sections.RADIO.equals(k));
        return m;
    }

    /** The current switches look like the Simple preset. */
    static boolean looksSimple(Map<String, ?> prefs) {
        for (String k : Sections.KEYS) if (Sections.on(prefs, k) != preset(true).get(k)) return false;
        return true;
    }

    // ---------- show / hide ----------

    boolean isOpen() { return root != null && root.getParent() != null; }

    /** From onCreate: open the guide when it is due (fresh install, or coming back from a language switch inside it). */
    void maybeShow(boolean recreated) {
        boolean isUpdate = false;
        try {
            android.content.pm.PackageInfo pi = ma.getPackageManager().getPackageInfo(ma.getPackageName(), 0);
            isUpdate = pi.lastUpdateTime > pi.firstInstallTime + 1000;
        } catch (Throwable t) { AppLog.w("FirstRun/pkg", t); }
        int at = startStep(ma.prefs.getBoolean(DONE, false), isUpdate, ma.prefs.getInt(STEP, -1));
        if (at < 0) { if (!ma.prefs.getBoolean(DONE, false)) ma.prefs.edit().putBoolean(DONE, true).apply(); return; }
        final int s = at;
        kit.ui.postDelayed(() -> { if (!ma.isFinishing()) open(s); }, recreated ? 300 : 2200);   // after the launch splash
    }

    /** Settings › Setup guide. */
    void openFromSettings() {
        ma.prefs.edit().putBoolean(FROM_SETTINGS, true).apply();
        open(0);
    }

    void open(int at) {
        if (isOpen()) { show(at); return; }
        simple = looksSimple(ma.prefs.getAll());
        root = new FrameLayout(ma);
        root.setBackgroundColor(MainActivity.BG);
        root.setClickable(true);   // nothing underneath takes taps
        ScrollView sv = new ScrollView(ma);
        sv.setFillViewport(true);
        body = new LinearLayout(ma);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(kit.dp(24), kit.dp(48), kit.dp(24), kit.dp(32));
        sv.addView(body);
        root.addView(sv, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        ma.rootFrame.addView(root, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));   // Edge pads it for the bars
        show(at);
    }

    /** Back key: one step back, or leave the guide (same as Skip) on the first step. */
    boolean back() {
        if (!isOpen()) return false;
        if (step > 0) show(step - 1); else finish(false);
        return true;
    }

    private void finish(boolean applyLook) {
        boolean fromSettings = ma.prefs.getBoolean(FROM_SETTINGS, false);
        boolean changed = false;
        if (applyLook) {
            Map<String, Boolean> p = preset(simple);
            android.content.SharedPreferences.Editor e = ma.prefs.edit();
            for (Map.Entry<String, Boolean> en : p.entrySet()) {
                if (Sections.on(ma, en.getKey()) != en.getValue()) changed = true;
                e.putBoolean(Sections.pref(en.getKey()), en.getValue());
            }
            e.apply();
            Sections.apply(ma);
        }
        ma.prefs.edit().putBoolean(DONE, true).remove(STEP).remove(FROM_SETTINGS).apply();
        if (root != null && root.getParent() != null) ((android.view.ViewGroup) root.getParent()).removeView(root);
        root = null;
        if (fromSettings && changed && ma.settingsView != null) ma.recreate();   // Settings switches show the new choice
    }

    private void show(int s) {
        step = Math.max(0, Math.min(STEPS - 1, s));
        ma.prefs.edit().putInt(STEP, step).apply();   // survives the restart a language switch needs
        body.removeAllViews();
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView dots = kit.text(stepLabel(step), Ui.TEXT_SMALL, MainActivity.SUB, true);
        Tr.raw(dots);
        top.addView(dots, kit.lp(0, MainActivity.WC, 1));
        TextView skip = kit.text("Skip", Ui.TEXT_BODY, MainActivity.SUB, true);
        skip.setPadding(kit.dp(12), kit.dp(10), kit.dp(4), kit.dp(10));
        skip.setOnClickListener(v -> finish(false));
        top.addView(skip);
        body.addView(top);
        if (step == 0) stepLanguage(); else if (step == 1) stepFolders(); else stepLook();
        body.addView(new View(ma), kit.lp(MainActivity.MP, 0, 1));
        LinearLayout nav = new LinearLayout(ma);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, kit.dp(24), 0, 0);
        if (step > 0) {
            TextView b = kit.pill("Back", false);
            b.setOnClickListener(v -> show(step - 1));
            nav.addView(b);
        }
        nav.addView(new View(ma), kit.lp(0, 1, 1));
        TextView next = kit.pill(step == STEPS - 1 ? "Finish" : "Next", true);
        next.setOnClickListener(v -> {
            if (step == 1) applyFolders();
            if (step == STEPS - 1) finish(true); else show(step + 1);
        });
        nav.addView(next);
        body.addView(nav);
        if (Tr.on) Tr.tree(body);
    }

    static String stepLabel(int step) {
        return Tr.on ? "مرحله‌ی " + Tr.faDigits(String.valueOf(step + 1)) + " از " + Tr.faDigits(String.valueOf(STEPS))
                : "Step " + (step + 1) + " of " + STEPS;
    }

    private void title(String t, String sub) {
        TextView h = kit.text(t, Ui.TEXT_TITLE, MainActivity.TXT, true);
        h.setPadding(0, kit.dp(28), 0, kit.dp(8));
        body.addView(h);
        if (sub != null) {
            TextView s = kit.text(sub, Ui.TEXT_BODY, MainActivity.SUB, false);
            s.setPadding(0, 0, 0, kit.dp(18));
            body.addView(s);
        }
    }

    private void stepLanguage() {
        title("Welcome to Armusic", "Pick the app's language. You can change it later with the EN | فا button at the top of Settings.");
        String cur = ma.prefs.getString("lang", "en");
        String[][] langs = {{"en", "English"}, {"fa", "فارسی"}};
        for (String[] l : langs) {
            TextView p = Tr.raw(kit.pill(l[1], l[0].equals(cur)));
            p.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14));
            LinearLayout.LayoutParams lp = kit.lp(MainActivity.MP, MainActivity.WC, 0); lp.bottomMargin = kit.dp(10);
            p.setOnClickListener(v -> {
                if (l[0].equals(ma.prefs.getString("lang", "en"))) return;
                ma.prefs.edit().putString("lang", l[0]).putInt(STEP, 0).apply();
                ma.recreate();   // the guide reopens at this step in the new language
            });
            body.addView(p, lp);
        }
    }

    /** Folders in the library plus the ones already hidden (unticked). */
    static List<String> folderChoices(List<MainActivity.Album> folders, java.util.Set<String> hidden) {
        List<String> out = new ArrayList<>();
        for (MainActivity.Album f : folders) if (f.artist != null && !out.contains(f.artist)) out.add(f.artist);
        for (String h : hidden) if (!out.contains(h)) out.add(h);
        return out;
    }

    private void stepFolders() {
        title("Which folders are music?", "Untick folders with voice notes, call recordings or other sounds. Their files stay on the phone; they just won't show in your library. Change this later in Settings › Library.");
        if (!ma.libraryLoader.has(ma.libraryLoader.audioPerm())) {
            TextView allow = kit.pill("Allow access to music", true);
            allow.setOnClickListener(v -> ma.libraryLoader.askPermissions());
            body.addView(allow, kit.lp(MainActivity.WC, MainActivity.WC, 0));
            return;
        }
        java.util.Set<String> hidden = ma.libraryLoader.hiddenDirs();
        List<String> dirs = folderChoices(lib.folders, hidden);
        if (dirs.isEmpty()) {
            body.addView(kit.text("Looking for music on this phone…", Ui.TEXT_BODY, MainActivity.SUB, false));
            return;
        }
        Map<String, Integer> counts = new java.util.HashMap<>();
        for (MainActivity.Album f : lib.folders) counts.put(f.artist, f.tracks.size());
        for (String d : dirs) {
            if (!folderPick.containsKey(d)) folderPick.put(d, !hidden.contains(d) && !suggestHidden(d));
            CheckBox cb = new CheckBox(ma);
            Integer n = counts.get(d);
            final String label = d.substring(d.lastIndexOf('/') + 1) + (n != null ? "  •  " + Tr.count(n, "song", "songs") : "");
            cb.setText(label);
            Tr.raw(cb);
            cb.setTextColor(MainActivity.TXT);
            cb.setButtonTintList(ColorStateList.valueOf(MainActivity.ACCENT));
            cb.setChecked(folderPick.get(d));
            cb.setOnCheckedChangeListener((b, c) -> folderPick.put(d, c));
            body.addView(cb);
            TextView path = Tr.raw(kit.text(d, Ui.TEXT_SMALL, MainActivity.SUB, false));
            path.setPadding(kit.dp(32), 0, 0, kit.dp(8));
            body.addView(path);
        }
    }

    private void applyFolders() {
        if (folderPick.isEmpty()) return;
        java.util.Set<String> hidden = ma.libraryLoader.hiddenDirs();
        boolean changed = false;
        for (Map.Entry<String, Boolean> e : folderPick.entrySet()) {
            boolean hide = !e.getValue();
            if (hide != hidden.contains(e.getKey())) { ma.libraryLoader.setHiddenDir(e.getKey(), hide); changed = true; }
        }
        if (changed) ma.libraryLoader.loadLocal();
    }

    private void stepLook() {
        title("Simple or full?", "Choose how much of the app you see. Nothing is deleted, and you can switch any part on or off in Settings › Show / hide sections.");
        option("Simple", "Library, Now Playing, lyrics and radio. Calm and focused.", true);
        option("Full", "Everything: online music, podcasts, Focus, stats, taste, Discover and more.", false);
    }

    private void option(String name, String sub, boolean isSimple) {
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(kit.dp(18), kit.dp(16), kit.dp(18), kit.dp(16));
        boolean on = simple == isSimple;
        c.setBackground(on ? kit.gradient(Ui.MEDIUM) : kit.round(MainActivity.CARD, Ui.MEDIUM));
        c.addView(kit.text(name, Ui.TEXT_SUBTITLE, on ? MainActivity.ON_ACC : MainActivity.TXT, true));
        c.addView(kit.text(sub, Ui.TEXT_SMALL, on ? MainActivity.ON_ACC : MainActivity.SUB, false));
        c.setOnClickListener(v -> { simple = isSimple; show(step); });
        LinearLayout.LayoutParams lp = kit.lp(MainActivity.MP, MainActivity.WC, 0); lp.bottomMargin = kit.dp(12);
        body.addView(c, lp);
    }

    /** The library finished a scan: refresh the folder step if it is showing. */
    void onLibraryLoaded() { if (isOpen() && step == 1) show(1); }
}
