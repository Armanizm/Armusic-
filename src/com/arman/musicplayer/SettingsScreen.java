package com.arman.musicplayer;

import android.Manifest;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;

/**
 * Settings screen and its rows (switches, brightness, keep-on).
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class SettingsScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    SettingsScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    // ---------- settings ----------
    void openSettings() { openSettings(-1); }

    /** v15.1: cat is a SetUi category to land on (-1 = the category list). */
    void openSettings(int cat) {
        ma.ensureSettings();
        if (ma.setUi != null) { if (cat >= 0) ma.setUi.showNow(cat); else ma.setUi.reset(); }
        Motion.enter(ma.settingsView, true, 1f, false);   // v17.0 shared transition, from the end side
        if (ma.setAurora != null) { if (ma.liveA != 0) ma.setAurora.setColors(ma.liveA, ma.liveB); ma.setAurora.setRunning(!SafeMode.powerSave(ma)); }
    }
    void closeSettings() {
        if (ma.settingsView == null || !Motion.shown(ma.settingsView)) return;
        if (ma.setUi != null) { ma.setUi.hideKeyboard(); ma.setUi.clearSearch(); }
        final View sv = ma.settingsView;
        Motion.exit(sv, true, 1f, false, () -> {   // v17.0: closes with the same transition, toward the end side
            sv.setVisibility(View.GONE);
            if (ma.setAurora != null) ma.setAurora.setRunning(false);
        });
    }

    View buildSettings() {
        FrameLayout f = new FrameLayout(ma);
        f.setBackgroundColor(MainActivity.BG);
        f.setClickable(true);
        if (ma.prefs.getBoolean("aurora", true)) {   // v15.7: same living background as Library
            try {
                ma.setAurora = new AuroraView(ma, ma.liveA != 0 ? ma.liveA : MainActivity.ACCENT, ma.liveB != 0 ? ma.liveB : MainActivity.ACCENT2, MainActivity.LIGHT);
                ma.setAurora.setEmbers(MainActivity.EMBER);
                if (ma.liveA != 0) ma.setAurora.setColors(ma.liveA, ma.liveB);
                f.addView(ma.setAurora, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
                ma.setAurora.setRunning(false);
            } catch (Throwable t) { ma.setAurora = null; }
        }
        final SetUi S = new SetUi(ma, f);   // v15.1: Settings in categories
        ma.setUi = S;
        // equalizer entry
        LinearLayout er = S.put("phoneEq", new LinearLayout(ma));
        er.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ei = kit.icon(R.drawable.ic_eq, 44, MainActivity.ON_ACC);
        ei.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ei.setBackground(kit.gradient(22));
        er.addView(ei);
        LinearLayout etx = new LinearLayout(ma);
        etx.setOrientation(LinearLayout.VERTICAL);
        etx.setPadding(kit.dp(14), 0, 0, 0);
        etx.addView(kit.text("Equalizer & effects", Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        etx.addView(kit.text("Presets, bands, bass boost, 3D surround", Ui.TEXT_SMALL, MainActivity.SUB, false));
        er.addView(etx, kit.lp(0, MainActivity.WC, 1));
        er.setPadding(0, kit.dp(12), 0, kit.dp(4));
        er.setOnClickListener(v -> { ma.ensureOverlays(); ma.eqScreen.refreshEq(); PageKit.openOverlay(ma.eqOverlay); });

        // v14.8: Jamendo and Last.fm key fields removed from Settings (saved keys still work).
        // v9.2 AudD token for Identify
        LinearLayout ac = S.group("audd");
        ac.addView(kit.text("Identify a song (AudD)", Ui.TEXT_LEAD, MainActivity.TXT, false));
        ac.addView(kit.text("Works without a token for a few searches a day. A token from dashboard.audd.io gives you many more.", Ui.TEXT_SMALL, MainActivity.SUB, false));
        EditText ak = new EditText(ma);
        ak.setSingleLine(true);
        ak.setHint("API token");
        ak.setTextColor(MainActivity.TXT); ak.setHintTextColor(MainActivity.SUB);
        ak.setText(ma.identifyScreen.auddKey());
        ak.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable s) { ma.getSharedPreferences("keys", MainActivity.MODE_PRIVATE).edit().putString("audd", s.toString().trim()).apply(); }
        });
        ac.addView(ak);

        // v20.3: language moved to the EN | فا toggle in the Settings header (SetUi.langToggle)

        // v8.7 autoplay
        S.put("autoplay", switchRow("Autoplay", "When a queue is about to end, keep going with songs you'll like from your library and online",
                ma.prefs.getBoolean("autoplay", true), on -> ma.prefs.edit().putBoolean("autoplay", on).apply()));
        S.put("sessionAuto", switchRow("Follow the session", "Autoplay keeps the mood and sound of what you just played, and what you play while focusing or falling asleep",
                ma.prefs.getBoolean("sessionAuto", true), on -> ma.prefs.edit().putBoolean("sessionAuto", on).apply()));
        // v8.9 why this song
        S.put("showWhy", switchRow("Why this song", "Show a short reason under each song in your mixes",
                ma.prefs.getBoolean("showWhy", true), on -> ma.prefs.edit().putBoolean("showWhy", on).apply()));

        // v10.0 Wi-Fi offline mix
        LinearLayout osc = S.group("offSync");
        osc.addView(switchRow("Offline mix on Wi-Fi", "Once a day, saves about 10 free songs picked for your taste to Music/Armusic/Offline mix. Only on Wi-Fi and while charging, so no mobile data is used",
                ma.prefs.getBoolean("offSync", false), on -> { ma.prefs.edit().putBoolean("offSync", on).putLong("offSyncAt", 0).apply(); if (on) ma.offlineSync(); }));
        osc.addView(switchRow("Only while charging", "Turn off to also save on Wi-Fi when not charging",
                ma.prefs.getBoolean("offSyncCharge", true), on -> ma.prefs.edit().putBoolean("offSyncCharge", on).apply()));

        // floating player
        View floatRow = S.put("floatPlayer", switchRow("Floating player", "A movable bubble with play, pause, next and previous over other apps",
                ma.prefs.getBoolean("floatPlayer", false), on -> {
                    ma.prefs.edit().putBoolean("floatPlayer", on).apply();
                    if (on && !FloatService.canDraw(ma)) {
                        ma.pendingOverlay = true;
                        ma.toast("Allow Armusic to display over other apps, then come back");
                        try { ma.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ma.getPackageName()))); }
                        catch (Exception e) { ma.toast("Couldn't open that setting"); }
                    }
                    FloatService.sync(ma);
                }));
        ma.floatSwitch = (Switch) ((LinearLayout) floatRow).getChildAt(1);
        View fim = S.put("floatMic", switchRow("Floating Identify mic", "A mic bubble over other apps. Tap it to name the song playing around you; long-press to hide",
                IdFloatService.want(ma), on -> {
                    ma.prefs.edit().putBoolean("floatIdentify", on).apply();
                    if (on && !FloatService.canDraw(ma)) {
                        ma.pendingOverlay = true;
                        ma.toast("Allow Armusic to display over other apps, then come back");
                        try { ma.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ma.getPackageName()))); }
                        catch (Exception e) { ma.toast("Couldn't open that setting"); }
                    } else if (on && !ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) ma.askMic(8);
                    IdFloatService.sync(ma);
                }));
        Sections.tag(fim, Sections.IDENTIFY);   // v16.7: hidden with Identify

        // v16.7: Show / hide sections. All on by default; hiding only removes the entry points.
        LinearLayout secC = S.group("sections");
        secC.addView(kit.text("Hide parts of the app you don't use. Nothing is deleted, and you can turn them back on any time.", Ui.TEXT_SMALL, MainActivity.SUB, false));
        for (int si = 0; si < Sections.KEYS.length; si++) {
            final String key = Sections.KEYS[si];
            secC.addView(switchRow(Sections.TITLES[si], Sections.SUBS[si], Sections.on(ma, key), on -> {
                ma.prefs.edit().putBoolean(Sections.pref(key), on).apply();
                Sections.apply(ma);
            }));
        }
        // v20.0: the first-run guide again (language, music folders, Simple / Full)
        LinearLayout guide = S.put("setupGuide", new LinearLayout(ma));   // v20.3: in Backup & help
        guide.setOrientation(LinearLayout.VERTICAL);
        guide.setPadding(0, kit.dp(12), 0, kit.dp(6));
        guide.addView(kit.text("Setup guide", Ui.TEXT_LEAD, MainActivity.ACCENT, true));
        guide.addView(kit.text("Language, music folders and a simple or full app, step by step", Ui.TEXT_SMALL, MainActivity.SUB, false));
        guide.setOnClickListener(v -> ma.firstRun.openFromSettings());

        // themes
        LinearLayout themes = S.group("theme");
        TextView hint = kit.text("Pick a look. The app refreshes instantly.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        hint.setPadding(0, kit.dp(2), 0, kit.dp(8));
        themes.addView(hint);
        int cur = ma.prefs.getInt("theme", 0);
        LinearLayout row = null;
        Object[] wall = MaterialYou.read(ma);   // v17.4: null below Android 12, so the Wallpaper tile is hidden there
        for (int i = 0, slot = 0; i < MainActivity.THEMES.length; i++) {
            Object[] t = MainActivity.THEMES[i];
            if (i == MainActivity.WALLPAPER) { if (wall == null) continue; t = wall; }
            final int col = slot++;
            if (col % 2 == 0) { row = new LinearLayout(ma); themes.addView(row); }
            LinearLayout tile = new LinearLayout(ma);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(12));
            GradientDrawable bg = kit.round((int) t[4], 20);
            bg.setStroke(kit.dp(2), i == cur ? (int) t[1] : (int) t[5]);
            tile.setBackground(bg);
            LinearLayout sw = new LinearLayout(ma);
            sw.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(ma);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{(int) t[1], (int) t[2]});
            g.setShape(GradientDrawable.OVAL);
            dot.setBackground(g);
            sw.addView(dot, kit.lp(kit.dp(30), kit.dp(30), 0));
            View bar = new View(ma);
            bar.setBackground(kit.round((int) t[5], 6));
            LinearLayout.LayoutParams bl = kit.lp(0, kit.dp(12), 1); bl.setMarginStart(kit.dp(8));
            sw.addView(bar, bl);
            if (i == cur) {
                ImageView ck = kit.icon(R.drawable.ic_check, Ui.ICON_M, (int) t[1]);
                LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) ck.getLayoutParams(); cl.setMarginStart(kit.dp(6));
                sw.addView(ck, cl);
            }
            tile.addView(sw);
            TextView n = kit.text((String) t[0], Ui.TEXT_BODY, (int) t[6], true);
            n.setPadding(0, kit.dp(10), 0, 0);
            tile.addView(n);
            LinearLayout.LayoutParams tl = kit.lp(0, MainActivity.WC, 1);
            tl.setMargins(col % 2 == 0 ? 0 : kit.dp(4), kit.dp(4), col % 2 == 0 ? kit.dp(4) : 0, kit.dp(4));
            row.addView(tile, tl);
            final int idx = i;
            tile.setOnClickListener(v -> {
                if (idx == ma.prefs.getInt("theme", 0)) return;
                ma.prefs.edit().putInt("theme", idx).apply();
                ma.recreate();
            });
        }
        // v20.3: one switch for «Colors from album art» + «Colours follow the cover» (both old keys stay; see SettingsLayout)
        S.put("coverColors", switchRow("Colours from the album cover", "Now Playing, the glow, sparks, visualizer and bars take their colours from the playing song's cover",
                SettingsLayout.coverColorsOn(ma.prefs), on -> {
                    SettingsLayout.setCoverColors(ma.prefs, on);
                    if (on) { ma.lastArt = null; ma.onPlayerChanged(); }
                    else { ma.artTint.glideColors(MainActivity.ACCENT, MainActivity.ACCENT2); ma.nowPlayingUi.tintNowPlaying(ma.lastArt); }
                }));
        S.put("vinyl", switchRow("Vinyl cover", "Now Playing shows the cover as a spinning record",
                ma.prefs.getBoolean("vinyl", false), on -> { ma.prefs.edit().putBoolean("vinyl", on).apply(); ma.recreate(); }));
        S.put("npGlass", switchRow("Glass control panel", "The play buttons and the small buttons below them sit on clear 3D glass panels tinted by the cover",
                GlassDeck.enabled(ma), on -> { ma.prefs.edit().putBoolean("npGlass", on).apply(); if (ma.npDeck != null) ma.npDeck.setOnBoth(on); else if (ma.npPillDeck != null) ma.npPillDeck.setOn(on); }));
        {   // v15.5: how see-through the glass panels are, applied live while dragging
            LinearLayout gg = S.group("glassClear");
            LinearLayout gr = new LinearLayout(ma);
            gr.setGravity(Gravity.CENTER_VERTICAL);
            gr.setPadding(0, kit.dp(12), 0, 0);
            LinearLayout gt = new LinearLayout(ma);
            gt.setOrientation(LinearLayout.VERTICAL);
            gt.addView(kit.text("Glass transparency", Ui.TEXT_LEAD, MainActivity.TXT, false));
            gt.addView(kit.text("0% is a solid frosted panel, 100% leaves only a faint glass edge", Ui.TEXT_SMALL, MainActivity.SUB, false));
            gr.addView(gt, kit.lp(0, MainActivity.WC, 1));
            final TextView gv = kit.text(GlassDeck.clarity(ma) + "%", Ui.TEXT_BODY, MainActivity.ACCENT, true);
            Tr.raw(gv);
            gr.addView(gv);
            gg.addView(gr);
            SeekBar gs = ma.eqScreen.slider(20, GlassDeck.clarity(ma) / 5);
            gs.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int v, boolean user) {
                    if (!user) return;
                    int pct = Math.max(0, Math.min(100, v * 5));
                    ma.prefs.edit().putInt("npGlassClear", pct).apply();
                    Tr.text(gv, pct + "%");
                    try {
                        if (ma.npDeck != null) ma.npDeck.refreshClarityBoth();
                        else if (ma.npPillDeck != null) ma.npPillDeck.refreshClarityBoth();
                    } catch (Throwable t) { AppLog.w("glass clarity", t); }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
            gg.addView(gs, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        }
        S.put("spinRing", switchRow("Spinning play button", "While a song plays, a glowing ring in the cover's colours circles the play button",
                PlayRing.enabled(ma), on -> { ma.prefs.edit().putBoolean("npSpinRing", on).apply(); if (ma.npDeck != null) ma.npDeck.setRingOn(on); }));
        S.put("bursts", switchRow("Beat bursts", "Particles fly out from the cover on the beat in Now Playing",
                ma.prefs.getBoolean("bursts", true), on -> { ma.prefs.edit().putBoolean("bursts", on).apply(); ma.recreate(); }));
        S.put("liquidIsland", switchRow("Liquid drop", "A drop falls from the camera onto the cover; pull Now Playing down to stretch it (Android 13+)",
                ma.prefs.getBoolean("liquidIsland", true), on -> { ma.prefs.edit().putBoolean("liquidIsland", on).apply(); ma.recreate(); }));
        S.put("aurora", switchRow("Animated background", "Drifting colour glows and sparks that liven up with the music",
                ma.prefs.getBoolean("aurora", true), on -> { ma.prefs.edit().putBoolean("aurora", on).apply(); ma.recreate(); }));
        final LinearLayout bgC = S.group("bgVis");
        bgC.addView(switchRow("Visualizer background", "While a song plays, a soft blurred visualizer moves behind the whole app",
                BgVis.enabled(ma), on -> { ma.prefs.edit().putBoolean("bgVis", on).apply(); if (!on) BgVis.stop(ma.bgVis); }));
        {
            LinearLayout lv = new LinearLayout(ma);
            lv.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(8));
            final TextView[] lps = new TextView[3];
            for (int k = 0; k < 3; k++) {
                final int kk = k;
                lps[k] = kit.pill(BgVis.LEVEL_NAMES[k], ma.prefs.getInt("bgVisLevel", 1) == k);
                LinearLayout.LayoutParams pl = kit.lp(MainActivity.WC, MainActivity.WC, 0); pl.setMargins(0, 0, kit.dp(6), 0);
                lv.addView(lps[k], pl);
                lps[k].setOnClickListener(x -> {
                    ma.prefs.edit().putInt("bgVisLevel", kk).apply();
                    for (int j = 0; j < 3; j++) kit.setPill(lps[j], j == kk);
                    if (ma.bgVis != null) ma.bgVis.animate().alpha(ma.bgVis.getVisibility() == View.VISIBLE ? BgVis.target(ma) : 0f).setDuration(300).start();
                });
            }
            bgC.addView(lv);
            final String[] bn = new String[MainActivity.VIS.length];
            bn[0] = Tr.t("Same as Now Playing");
            for (int k = 1; k < MainActivity.VIS.length; k++) bn[k] = MainActivity.VIS[k];
            int bgCur = ma.prefs.getInt("bgVisMode", -1) + 1;
            final TextView st = kit.pill(Tr.t("Style") + ": " + bn[Math.max(0, Math.min(bn.length - 1, bgCur))], false);
            LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.setMargins(kit.dp(16), 0, kit.dp(16), kit.dp(10));
            bgC.addView(st, sl);
            st.setOnClickListener(x -> {
                int now = ma.prefs.getInt("bgVisMode", -1) + 1;
                int nx = (now + 1) % bn.length;
                ma.prefs.edit().putInt("bgVisMode", nx - 1).apply();
                Tr.text(st, Tr.t("Style") + ": " + bn[nx]);
            });
        }
        S.put("blurBg", switchRow("Blurred cover background", "Moving, blurred album art behind Now Playing",
                ma.prefs.getBoolean("blurBg", true), on -> { ma.prefs.edit().putBoolean("blurBg", on).apply(); ma.nowPlayingUi.setBackdrop(ma.lastArt); }));
        // v15.0 look and motion
        S.put("glass", switchRow("Glass cards", "See-through frosted cards, mini player, menus and dialogs (real blur behind dialogs on Android 12+)",
                ma.prefs.getBoolean("glass", true), on -> { ma.prefs.edit().putBoolean("glass", on).apply(); ma.recreate(); }));
        S.put("navIsland", switchRow("Floating nav island", "The tab bar floats as a rounded glass pill. Long-press it and drag to move it",
                ma.prefs.getBoolean("navIsland", true), on -> { ma.prefs.edit().putBoolean("navIsland", on).apply(); ma.recreate(); }));
        S.put("navAutoHide", switchRow("Hide nav while scrolling", "The nav island slides away when you scroll down and comes back when you scroll up",
                ma.prefs.getBoolean("navAutoHide", true), on -> { ma.prefs.edit().putBoolean("navAutoHide", on).apply(); if (!on && ma.dock != null) ma.dock.setHidden(false); }));
        {
            TextView navReset = S.put("navReset", kit.pill("Reset nav island position", false));
            navReset.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams nrl = kit.lp(MainActivity.WC, MainActivity.WC, 0); nrl.topMargin = kit.dp(8);
            navReset.setLayoutParams(nrl);
            navReset.setOnClickListener(v -> {
                ma.prefs.edit().putInt("navX", 0).putBoolean("navTop", false).apply();
                if (ma.dock != null) ma.dock.reset();
                ma.toast("Nav island is back in the middle");
            });
        }
        S.put("npDrag", switchRow("Drag up to open the player", "Pull the mini player up with your finger to open Now Playing, pull down to close",
                ma.prefs.getBoolean("npDrag", true), on -> { ma.prefs.edit().putBoolean("npDrag", on).apply(); ma.recreate(); }));
        S.put("splash", switchRow("Launch animation", "A short particle animation of the app icon when Armusic opens (tap to skip)",
                ma.prefs.getBoolean("splash", true), on -> ma.prefs.edit().putBoolean("splash", on).apply()));
        S.put("karaoke", switchRow("Karaoke lyrics", "Synced lyrics light up word by word as they're sung",
                ma.prefs.getBoolean("karaoke", true), on -> { ma.prefs.edit().putBoolean("karaoke", on).apply(); if (ma.lyricsFor != null && ma.lyricsView.getVisibility() == View.VISIBLE) ma.lyricsScreen.openLyrics(ma.lyricsFor); }));
        S.put("lyrBlur", switchRow("Soft focus lyrics", "Lines around the sung one go slightly blurry (Android 12+)",
                ma.prefs.getBoolean("lyrBlur", true), on -> { ma.prefs.edit().putBoolean("lyrBlur", on).apply(); KaraokeLyrics.softenLines(ma, ma.lyricLines, on ? ma.lyricActive : -1); }));

        // library
        S.put("hideShort", switchRow("Hide short clips", "Skip ringtones and voice notes under 30 seconds",
                ma.prefs.getBoolean("hideShort", true), on -> { ma.prefs.edit().putBoolean("hideShort", on).apply(); if (ma.libraryLoader.has(ma.libraryLoader.audioPerm())) ma.libraryLoader.loadLocal(); }));
        S.put("cleanTags", switchRow("Tidy song names", "Hide channel names, @handles and links in titles and artists; split \"Artist - Title\". Files are not changed",
                ma.prefs.getBoolean("cleanTags", true), on -> { ma.prefs.edit().putBoolean("cleanTags", on).apply(); if (ma.libraryLoader.has(ma.libraryLoader.audioPerm())) ma.libraryLoader.loadLocal(); }));
        TextView rescan = S.put("rescan", kit.pill("Rescan music", false));
        rescan.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams rl = kit.lp(MainActivity.WC, MainActivity.WC, 0); rl.topMargin = kit.dp(12);
        rescan.setLayoutParams(rl);
        rescan.setOnClickListener(v -> { SongCache.forgetTags(ma); ma.libraryLoader.askPermissions(); ma.toast("Rescanning your music"); });
        TextView covBtn = S.put("findCovers", kit.pill("Find missing covers", false));
        covBtn.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams cvl = kit.lp(MainActivity.WC, MainActivity.WC, 0); cvl.topMargin = kit.dp(8);
        covBtn.setLayoutParams(cvl);
        S.put("autoCovers", switchRow("Find covers automatically", "After each scan, look up covers for albums without one (uses internet)",
                ma.prefs.getBoolean("autoCovers", true), on -> ma.prefs.edit().putBoolean("autoCovers", on).apply()));
        covBtn.setOnClickListener(v -> ma.libraryLoader.findCovers(true));
        TextView hidBtn = S.put("hiddenDirs", kit.pill("Hidden folders", false));
        hidBtn.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams hbl = kit.lp(MainActivity.WC, MainActivity.WC, 0); hbl.topMargin = kit.dp(8);
        hidBtn.setLayoutParams(hbl);
        hidBtn.setOnClickListener(v -> ma.libraryLoader.manageHiddenDirs());
        TextView fldBtn = S.put("musicFolders", kit.pill("Music folders", false));   // v26.0
        fldBtn.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams fbl = kit.lp(MainActivity.WC, MainActivity.WC, 0); fbl.topMargin = kit.dp(8);
        fldBtn.setLayoutParams(fbl);
        fldBtn.setOnClickListener(v -> Folders.manage(ma));

        LinearLayout bk = S.group("backup");
        TextView bkSub = kit.text("Save playlists, favorites, listening stats and settings to a file, or bring them back on a new phone.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        bkSub.setPadding(0, kit.dp(4), 0, kit.dp(10));
        bk.addView(bkSub);
        LinearLayout bkRow = new LinearLayout(ma);
        TextView ex = kit.pill("Back up", false), im = kit.pill("Restore", false);
        ex.setTextSize(Ui.TEXT_SMALL); im.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams bl = kit.lp(MainActivity.WC, MainActivity.WC, 0); bl.setMarginEnd(kit.dp(8));
        bkRow.addView(ex, bl); bkRow.addView(im);
        bk.addView(bkRow);
        S.put("backupKeys", switchRow("Include API keys in backup", "Off keeps your Jamendo, AudD and Last.fm keys out of the backup file, which sits in plain text in Download",
                ma.prefs.getBoolean("backupKeys", false), on -> ma.prefs.edit().putBoolean("backupKeys", on).apply()));
        // v8.8 weekly auto backup
        S.put("autoBackup", switchRow("Weekly auto backup", "Saves playlists, favorites and everything it learned about your taste to Download/Armusic. Restore it from Backup after reinstalling",
                ma.prefs.getBoolean("autoBackup", true), on -> { ma.prefs.edit().putBoolean("autoBackup", on).apply(); if (on) { ma.prefs.edit().putLong("autoBackupAt", 0).apply(); ma.backupIo.autoBackup(); } }));
        ex.setOnClickListener(v -> ma.backupIo.startExport());
        im.setOnClickListener(v -> ma.backupIo.startImport());

        // visualizer
        LinearLayout vc = S.group("visualizer");
        TextView vtl = kit.text("Now Playing visualizer", Ui.TEXT_LEAD, MainActivity.TXT, false);
        vtl.setPadding(0, kit.dp(12), 0, 0);
        vc.addView(vtl);
        TextView vsub = kit.text("Uses Android's audio permission to react to the music. Nothing is recorded.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        vsub.setPadding(0, kit.dp(4), 0, kit.dp(8));
        vc.addView(vsub);
        LinearLayout vg = new LinearLayout(ma);
        vg.setOrientation(LinearLayout.VERTICAL);
        ma.visPills.clear();
        LinearLayout vrow = null;
        for (int i = 0; i < MainActivity.VIS.length; i++) {
            if (i % 3 == 0) { vrow = new LinearLayout(ma); vg.addView(vrow); }
            TextView c = kit.pill(MainActivity.VIS[i], i == ma.visMode);
            c.setTextSize(Ui.TEXT_SMALL);
            c.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cl = kit.lp(0, MainActivity.WC, 1); cl.setMargins(0, 0, kit.dp(6), kit.dp(6));
            vrow.addView(c, cl);
            final int idx = i;
            c.setOnClickListener(x -> ma.nowPlayingUi.setVis(idx));
            ma.visPills.add(c);
        }
        vc.addView(vg);
        // v6.7: colour schemes for the visualizers (Rainbow was the only one)
        TextView vcl = kit.text("Colours", Ui.TEXT_LEAD, MainActivity.TXT, false);
        vcl.setPadding(0, kit.dp(10), 0, kit.dp(6));
        vc.addView(vcl);
        final List<TextView> palPills = new ArrayList<>();
        LinearLayout prow = null;
        for (int i = 0; i < VisualizerView.PALETTES.length; i++) {
            if (i % 3 == 0) { prow = new LinearLayout(ma); vc.addView(prow); }
            TextView c = kit.pill(i == 1 ? "Cover colours" : VisualizerView.PALETTES[i], i == VisualizerView.palette);   // v14: "Theme" already follows the cover
            c.setTextSize(Ui.TEXT_SMALL);
            c.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cl = kit.lp(0, MainActivity.WC, 1); cl.setMargins(0, 0, kit.dp(6), kit.dp(6));
            prow.addView(c, cl);
            palPills.add(c);
            final int idx = i;
            c.setOnClickListener(x -> {
                VisualizerView.palette = idx;
                ma.prefs.edit().putInt("vizPal", idx).apply();
                for (int j = 0; j < palPills.size(); j++) kit.setPill(palPills.get(j), j == idx);
                if (ma.npVis != null) ma.npVis.invalidate();
            });
        }
        int padN = (3 - VisualizerView.PALETTES.length % 3) % 3;
        for (int i = 0; i < padN && prow != null; i++) prow.addView(new View(ma), kit.lp(0, 1, 1));
        S.put("visCycle", switchRow("Change visualizer with each song", "Now Playing moves to a new visualizer when a new song starts",
                ma.prefs.getBoolean("visCycle", false), on -> ma.prefs.edit().putBoolean("visCycle", on).apply()));

        // player
        S.put("keepOn", switchRow("Keep screen on", "While the Now Playing screen is open",
                ma.prefs.getBoolean("keepOn", false), on -> { ma.prefs.edit().putBoolean("keepOn", on).apply(); applyKeepOn(); }));
        // v6.7: screen brightness inside Armusic (0 = follow the phone)
        final LinearLayout brG = S.group("brightness");
        LinearLayout brRow = new LinearLayout(ma);
        brRow.setGravity(Gravity.CENTER_VERTICAL);
        brRow.setPadding(0, kit.dp(12), 0, 0);
        LinearLayout brTx = new LinearLayout(ma);
        brTx.setOrientation(LinearLayout.VERTICAL);
        brTx.addView(kit.text("Screen brightness", Ui.TEXT_LEAD, MainActivity.TXT, false));
        brTx.addView(kit.text("While Armusic is open. All the way left follows the phone", Ui.TEXT_SMALL, MainActivity.SUB, false));
        brRow.addView(brTx, kit.lp(0, MainActivity.WC, 1));
        final TextView brVal = kit.text(brightLabel(ma.prefs.getInt("bright", 0)), Ui.TEXT_BODY, MainActivity.ACCENT, true);
        brRow.addView(brVal);
        brG.addView(brRow);
        SeekBar br = ma.eqScreen.slider(100, ma.prefs.getInt("bright", 0));
        br.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int v, boolean user) {
                if (!user) return;
                ma.prefs.edit().putInt("bright", v).apply();
                brVal.setText(brightLabel(v));
                applyBrightness(ma.getWindow());
                if (ma.drive != null && ma.drive.getWindow() != null) applyBrightness(ma.drive.getWindow());
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        brG.addView(br, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        // v16.8: Screen rotation. Auto follows the phone's auto-rotate; Portrait only is the old behaviour.
        // Drive mode always follows the phone, so it can go sideways in a car holder.
        final LinearLayout rotG = S.group("rotation");
        LinearLayout rotTx = new LinearLayout(ma);
        rotTx.setOrientation(LinearLayout.VERTICAL);
        rotTx.setPadding(0, kit.dp(14), 0, 0);
        rotTx.addView(kit.text("Screen rotation", Ui.TEXT_LEAD, MainActivity.TXT, false));
        rotTx.addView(kit.text("Auto turns with the phone when auto-rotate is on. Drive mode always can", Ui.TEXT_SMALL, MainActivity.SUB, false));
        rotG.addView(rotTx);
        LinearLayout rotRow = new LinearLayout(ma);
        rotRow.setPadding(0, kit.dp(8), 0, 0);
        final String[] rotNames = {"Auto", "Portrait only"};
        final int[] rotVals = {LandLayout.AUTO, LandLayout.PORTRAIT_ONLY};
        final TextView[] rotPills = new TextView[rotNames.length];
        for (int ri = 0; ri < rotNames.length; ri++) {
            final int val = rotVals[ri];
            rotPills[ri] = kit.pill(rotNames[ri], Rotation.pref(ma) == val);
            LinearLayout.LayoutParams rlp = kit.lp(0, MainActivity.WC, 1);
            rlp.setMargins(kit.dp(4), 0, kit.dp(4), 0);
            rotRow.addView(rotPills[ri], rlp);
            rotPills[ri].setOnClickListener(v -> {
                ma.prefs.edit().putInt(LandLayout.PREF, val).apply();
                for (int k = 0; k < rotPills.length; k++) kit.setPill(rotPills[k], rotVals[k] == val);
                Rotation.applyOrientation(ma);
            });
        }
        rotG.addView(rotRow);
        // v16.9: touch feel. Haptic feedback (light tick on play/pause, next/previous, like) and how much things move.
        S.put("haptic", switchRow("Haptic feedback", "A light tick on play/pause, next, previous and like. Follows the phone's touch vibration setting",
                ma.prefs.getBoolean(Feel.PREF_HAPTIC, true), on -> ma.prefs.edit().putBoolean(Feel.PREF_HAPTIC, on).apply()));
        final LinearLayout anG = S.group("animations");
        LinearLayout anTx = new LinearLayout(ma);
        anTx.setOrientation(LinearLayout.VERTICAL);
        anTx.setPadding(0, kit.dp(14), 0, 0);
        anTx.addView(kit.text("Animations", Ui.TEXT_LEAD, MainActivity.TXT, false));
        anTx.addView(kit.text("How buttons and icons move when you touch them. Off also when the phone's animations are off", Ui.TEXT_SMALL, MainActivity.SUB, false));
        anG.addView(anTx);
        LinearLayout anRow = new LinearLayout(ma);
        anRow.setPadding(0, kit.dp(8), 0, 0);
        final String[] anNames = {"Off", "Subtle", "Lively"};
        final int[] anVals = {Feel.OFF, Feel.SUBTLE, Feel.LIVELY};
        final TextView[] anPills = new TextView[anNames.length];
        int anCur = ma.prefs.getInt(Feel.PREF_ANIM, Feel.DEFAULT_LEVEL);
        for (int ai = 0; ai < anNames.length; ai++) {
            final int val = anVals[ai];
            anPills[ai] = kit.pill(anNames[ai], anCur == val);
            LinearLayout.LayoutParams alp = kit.lp(0, MainActivity.WC, 1);
            alp.setMargins(kit.dp(4), 0, kit.dp(4), 0);
            anRow.addView(anPills[ai], alp);
            anPills[ai].setOnClickListener(v -> {
                ma.prefs.edit().putInt(Feel.PREF_ANIM, val).apply();
                for (int k = 0; k < anPills.length; k++) kit.setPill(anPills[k], anVals[k] == val);
                Touch.relevel(ma);
            });
        }
        anG.addView(anRow);
        // v17.3: app font. Vazirmatn (bundled, default) or the phone's own font; the screen reopens to apply it.
        final LinearLayout fnG = S.group("font");
        LinearLayout fnTx = new LinearLayout(ma);
        fnTx.setOrientation(LinearLayout.VERTICAL);
        fnTx.setPadding(0, kit.dp(16), 0, 0);
        fnTx.addView(kit.text("Font", Ui.TEXT_LEAD, MainActivity.TXT, false));
        fnTx.addView(kit.text("Vazirmatn is clear in Persian and English. Phone font uses your phone's own font", Ui.TEXT_SMALL, MainActivity.SUB, false));
        fnG.addView(fnTx);
        LinearLayout fnRow = new LinearLayout(ma);
        fnRow.setPadding(0, kit.dp(8), 0, 0);
        final String[] fnNames = {"Vazirmatn", "Phone font"};
        final String[] fnVals = {Fonts.VAZIR, Fonts.SYSTEM};
        final String fnCur = ma.prefs.getString(Fonts.PREF, Fonts.VAZIR);
        for (int fi = 0; fi < fnNames.length; fi++) {
            final String val = fnVals[fi];
            TextView fp = kit.pill(fnNames[fi], val.equals(fnCur) || (fi == 0 && !Fonts.SYSTEM.equals(fnCur)));
            LinearLayout.LayoutParams flp = kit.lp(0, MainActivity.WC, 1);
            flp.setMargins(kit.dp(4), 0, kit.dp(4), 0);
            fnRow.addView(fp, flp);
            fp.setOnClickListener(v -> {
                String now = ma.prefs.getString(Fonts.PREF, Fonts.VAZIR);
                if (val.equals(now) || (Fonts.VAZIR.equals(val) && !Fonts.SYSTEM.equals(now))) return;
                ma.prefs.edit().putString(Fonts.PREF, val).apply();
                Fonts.reset();
                ma.recreate();
            });
        }
        fnG.addView(fnRow);
        S.put("smoothPause", switchRow("Smooth pause", "Fade out when pausing and fade in when resuming",
                ma.prefs.getBoolean("smoothPause", true), on -> ma.prefs.edit().putBoolean("smoothPause", on).apply()));
        S.put("resume", switchRow("Continue where you left off", "Reopen with your last song, queue and position",
                ma.prefs.getBoolean("resume", true), on -> ma.prefs.edit().putBoolean("resume", on).apply()));
        S.put("autoPlayHp", switchRow("Play when headphones connect", "Wired, USB or Bluetooth. Works while Armusic is open or paused in the notification",
                ma.prefs.getBoolean("autoPlayHp", false), on -> ma.prefs.edit().putBoolean("autoPlayHp", on).apply()));
        S.put("shake", switchRow("Shake to skip", "Shake your phone to jump to the next song while music plays",
                ma.prefs.getBoolean("shake", false), on -> { ma.prefs.edit().putBoolean("shake", on).apply(); if (PlayerService.inst != null) PlayerService.inst.updateShake(); }));
        S.put("lyrOffline", switchRow("Save lyrics offline", "Keep lyrics you open so they show without internet",
                ma.prefs.getBoolean("lyrOffline", true), on -> ma.prefs.edit().putBoolean("lyrOffline", on).apply()));
        S.put("podNotify", switchRow("New episode alerts", "Check the podcasts you follow a few times a day",
                ma.prefs.getBoolean("podNotify", true), on -> { ma.prefs.edit().putBoolean("podNotify", on).apply(); PodcastCheckJob.schedule(ma); }));
        S.put("podAutoDl", switchRow("Auto-download new episodes", "On Wi-Fi, save new episodes of the podcasts you follow for offline listening",
                ma.prefs.getBoolean("podAutoDl", false), on -> ma.prefs.edit().putBoolean("podAutoDl", on).apply()));
        S.put("gapless", switchRow("Gapless playback", "No silence between songs on your phone (off while crossfade is on)",
                ma.prefs.getBoolean("gapless", true), on -> ma.prefs.edit().putBoolean("gapless", on).apply()));
        final LinearLayout xg = S.group("xfade");
        TextView xl = kit.text("Crossfade", Ui.TEXT_LEAD, MainActivity.TXT, false);
        xl.setPadding(0, kit.dp(14), 0, 0);
        xg.addView(xl);
        TextView xs = kit.text("Blend the end of a song into the next one", Ui.TEXT_SMALL, MainActivity.SUB, false);
        xg.addView(xs);
        LinearLayout xr = new LinearLayout(ma);
        xr.setPadding(0, kit.dp(8), 0, 0);
        int[] xopts = {0, 2, 4, 6, 8, 12};
        TextView[] xp = new TextView[xopts.length];
        int curX = ma.prefs.getInt("xfade", 0);
        for (int i = 0; i < xopts.length; i++) {
            xp[i] = kit.pill(xopts[i] == 0 ? "Off" : xopts[i] + "s", xopts[i] == curX);
            xp[i].setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams xl2 = kit.lp(0, MainActivity.WC, 1); xl2.setMarginEnd(kit.dp(4));
            xp[i].setGravity(Gravity.CENTER);
            xr.addView(xp[i], xl2);
            final int val = xopts[i];
            xp[i].setOnClickListener(v -> {
                ma.prefs.edit().putInt("xfade", val).apply();
                PlayerSettings.crossfade = val;
                for (int k = 0; k < xp.length; k++) kit.setPill(xp[k], xopts[k] == val);
            });
        }
        xg.addView(xr);
        TextView eq10 = S.put("eq10", kit.pill("10-band equalizer", false));   // v18.6 app EQ
        eq10.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams ql = kit.lp(MainActivity.WC, MainActivity.WC, 0); ql.topMargin = kit.dp(12);
        eq10.setLayoutParams(ql);
        eq10.setOnClickListener(v -> Eq10Screen.open(ma));
        volumeLevelling(S.group("rgMode"), S.group("preamp"));
        // v20.6 (N3): hi-res path with the app EQ; off = the old 16-bit path
        S.put("hiRes", switchRow("Hi-res audio through the EQ", "Plays 24-bit and 32-bit songs at full quality, with the 10-band EQ and balance still working. Turn off if a song sounds wrong. Applies from the next song",
                Eq10.hiRes, on -> Eq10.setHiRes(ma, on)));
        TextView favClear = S.put("clearFavs", kit.pill("Clear favorites", false));
        favClear.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams fl = kit.lp(MainActivity.WC, MainActivity.WC, 0); fl.topMargin = kit.dp(12);
        favClear.setLayoutParams(fl);
        favClear.setOnClickListener(v -> ma.new SBuilder(ma)
                .setMessage("Remove all favorites?")
                .setPositiveButton("Remove", (d, w) -> { this.lib.favs.clear(); ma.saveFavs(); ma.libraryScreen.filterLibrary(); ma.onPlayerChanged(); ma.toast("Favorites cleared"); })
                .setNegativeButton("Cancel", null).show());

        MoreUi.settings(ma, S);   // v11.0: sound, offline cache, live wallpaper, error report
        ExtraFeatures.settings(ma, S);



        // about
        LinearLayout ab = S.group("about");
        TextView at = kit.text("Armusic " + appVersion() + "\nDownloads are saved to Music/Armusic.\nOnline sources: Deezer (30-second previews), Radio Browser, SomaFM, Audius, Jamendo (via Openverse), ccMixter and the Internet Archive. Lyrics: LRCLIB.\n\nDeveloped by Arman Zamani\narman.zamani68@gmail.com", Ui.TEXT_SMALL, MainActivity.SUB, false);
        at.setPadding(0, kit.dp(6), 0, 0);
        at.setLineSpacing(0, 1.2f);
        ab.addView(at);
        // v2.9: in-app update from GitHub
        TextView upd = kit.pill("Check for updates", true);
        upd.setOnClickListener(v -> Updater.manualCheck(ma));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = kit.dp(12);
        ab.addView(upd, ulp);
        S.arrange();   // v20.3: every item onto its page and card (SettingsLayout)
        S.reset();
        return f;
    }
    void tintSwitch(Switch sw) {
        int offThumb = MainActivity.SUB;
        int offTrack = (MainActivity.SUB & 0x00FFFFFF) | 0x40000000;
        int onTrack = (MainActivity.ACCENT & 0x00FFFFFF) | 0xB0000000;
        sw.setThumbTintList(new ColorStateList(MainActivity.SW_STATES, new int[] { MainActivity.ACCENT2, offThumb }));
        sw.setTrackTintList(new ColorStateList(MainActivity.SW_STATES, new int[] { onTrack, offTrack }));
    }

    String appVersion() {
        try { return ma.getPackageManager().getPackageInfo(ma.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    View switchRow(String title, String sub, boolean value, MainActivity.BoolSetter setter) {
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, kit.dp(10), 0, 0);
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(kit.text(title, Ui.TEXT_LEAD, MainActivity.TXT, false));
        tx.addView(kit.text(sub, Ui.TEXT_SMALL, MainActivity.SUB, false));
        row.addView(tx, kit.lp(0, MainActivity.WC, 1));
        Switch sw = new Switch(ma);
        sw.setChecked(value);
        tintSwitch(sw);
        sw.setOnCheckedChangeListener((b, on) -> { if (b.getTag() == null) setter.set(on); });
        row.addView(sw);
        return row;
    }

    static String brightLabel(int v) { return v <= 0 ? Tr.t("Auto") : v + "%"; }

    void applyBrightness(android.view.Window w) {
        if (w == null) return;
        int v = ma.prefs.getInt("bright", 0);
        android.view.WindowManager.LayoutParams a = w.getAttributes();
        a.screenBrightness = v <= 0 ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.02f, v / 100f);
        w.setAttributes(a);
    }

    void applyKeepOn() {
        boolean on = ma.prefs.getBoolean("keepOn", false) && ma.nowPlaying != null && ma.nowPlaying.getVisibility() == View.VISIBLE;
        if (on) ma.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else ma.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    static String fmtLen(String len) {
        try {
            if (len.contains(":")) return len;
            return MainActivity.fmt((long) (Double.parseDouble(len) * 1000));
        } catch (Exception e) { return len; }
    }

    /** v18.4 Volume levelling (ReplayGain): Off / Track / Album (album gain when an album plays in order) + pre-amp. */
    void volumeLevelling(LinearLayout pl, LinearLayout preG) {
        TextView vl = kit.text("Volume levelling", Ui.TEXT_LEAD, MainActivity.TXT, false);
        vl.setPadding(0, kit.dp(14), 0, 0);
        pl.addView(vl);
        pl.addView(kit.text("Uses ReplayGain tags in your songs, so every song plays at a similar volume. Album keeps an album's own loud and quiet parts when you play it in order", Ui.TEXT_SMALL, MainActivity.SUB, false));
        LinearLayout row = new LinearLayout(ma);
        row.setPadding(0, kit.dp(8), 0, 0);
        final String[] names = {"Off", "Track", "Album"};
        final TextView[] pills = new TextView[3];
        int cur = ma.prefs.getInt("rgMode", Rg.TRACK);
        for (int i = 0; i < 3; i++) {
            pills[i] = kit.pill(names[i], i == cur);
            pills[i].setTextSize(Ui.TEXT_SMALL);
            pills[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams l = kit.lp(0, MainActivity.WC, 1); l.setMarginEnd(kit.dp(4));
            row.addView(pills[i], l);
            final int val = i;
            pills[i].setOnClickListener(v -> {
                ma.prefs.edit().putInt("rgMode", val).apply();
                for (int k = 0; k < pills.length; k++) kit.setPill(pills[k], k == val);
                ma.toast("Applies from the next song");
            });
        }
        pl.addView(row);
        final TextView pre = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
        pre.setPadding(0, kit.dp(10), 0, 0);
        preG.addView(kit.text("Pre-amp", Ui.TEXT_LEAD, MainActivity.TXT, false));   // v20.3: pre-amp sits in Advanced
        final int p0 = Math.max(-6, Math.min(6, ma.prefs.getInt("rgPre", 0)));
        final Runnable show = () -> {
            int v = ma.prefs.getInt("rgPre", 0);
            final String label = Tr.t("Pre-amp") + ": " + (v > 0 ? "+" : "") + v + " dB";
            pre.setText(label);
        };
        show.run();
        preG.addView(pre);
        android.widget.SeekBar sb = ma.eqScreen.slider(12, p0 + 6);
        sb.setContentDescription(Tr.t("Pre-amp"));
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar x, int p, boolean u) {
                if (!u) return;
                ma.prefs.edit().putInt("rgPre", p - 6).apply();
                show.run();
            }
            public void onStartTrackingTouch(android.widget.SeekBar x) {}
            public void onStopTrackingTouch(android.widget.SeekBar x) {}
        });
        preG.addView(sb);
    }
}
