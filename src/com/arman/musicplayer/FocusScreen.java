package com.arman.musicplayer;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;

/**
 * Focus hub: pomodoro, breathe, sound generator.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class FocusScreen {
    final MainActivity ma; final UiKit kit;

    FocusScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // ---------- v7.2 Focus sounds: binaural beats + noise, made inside the app ----------
    // ---------- v7.8 Focus section ----------
    View buildFocus() {
        ma.focusHost = new FrameLayout(ma);
        int prev = ma.pages == ma.spokenPages ? 2 : ma.pages == ma.focusPages ? 3 : 0;
        ma.spokenScreen.useStack(0);
        ma.spokenScreen.useStack(3);
        ma.pageKit.newPage();
        ma.spokenScreen.useStack(prev);
        return ma.focusHost;
    }

    void goFocus() {
        ma.showTab(1); ma.onlineScreen.setOnlineMode(3);
        while (ma.pages.size() > 1) ma.pageKit.popPage();
    }

    void fillFocusHub() {
        LinearLayout col = (LinearLayout) ((ScrollView) ma.focusPages.get(0)).getChildAt(0);
        col.removeAllViews();
        ma.lastGenState = Generator.running || Pomodoro.running;
        col.addView(ma.pageKit.pageHeader("Focus", "Sounds, timer and breathing • all offline"));
        String fs = FocusStats.summary();
        if (!fs.isEmpty()) { TextView st0 = kit.text(fs, Ui.TEXT_SMALL, MainActivity.ACCENT, true); st0.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(10)); col.addView(st0); }
        if (Generator.running || Pomodoro.running) {
            LinearLayout now = new LinearLayout(ma);
            now.setGravity(Gravity.CENTER_VERTICAL);
            now.setBackground(kit.gradient(Ui.LARGE));
            now.setPadding(kit.dp(14), kit.dp(12), kit.dp(10), kit.dp(12));
            TextView nt = kit.text(Pomodoro.running ? (Pomodoro.onBreak ? "On a break" : "Focus timer running") + " • round " + Pomodoro.round + " of " + Pomodoro.rounds : "Focus sounds playing", Ui.TEXT_LEAD, MainActivity.ON_ACC, true);
            now.addView(nt, kit.lp(0, MainActivity.WC, 1));
            TextView st = kit.text("Stop", Ui.TEXT_BODY, MainActivity.ON_ACC, true);
            st.setPadding(kit.dp(14), kit.dp(8), kit.dp(14), kit.dp(8));
            st.setBackground(kit.round(0x33000000, Ui.PILL));
            now.addView(st);
            st.setOnClickListener(x -> { Pomodoro.stop(); Generator.stop(); kit.ui.postDelayed(ma.focusScreen::fillFocusHub, 150); });
            LinearLayout.LayoutParams nl = kit.lp(MainActivity.MP, MainActivity.WC, 0); nl.setMargins(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(10));
            col.addView(now, nl);
        }
        String[][] tiles = {{"Focus sounds", "Binaural, isochronic, rain, ocean"}, {"Focus timer", "Work and break cycles"}, {"Breathe", "Box, 4-7-8, calm breathing"}};
        int[][] tc = {{0xFF4F46E5, 0xFF06B6D4}, {0xFFDB2777, 0xFF9333EA}, {0xFF16A34A, 0xFF0EA5E9}};
        for (int q = 0; q < 3; q++) {
            LinearLayout tv = new LinearLayout(ma);
            tv.setOrientation(LinearLayout.VERTICAL);
            tv.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(14));
            GradientDrawable g2 = new GradientDrawable(GradientDrawable.Orientation.TL_BR, tc[q]);
            g2.setCornerRadius(kit.dp(Ui.MEDIUM));
            tv.setBackground(g2);
            tv.addView(kit.text(tiles[q][0], Ui.TEXT_SUBTITLE, 0xFFFFFFFF, true));
            tv.addView(kit.text(tiles[q][1], Ui.TEXT_SMALL, 0xDDFFFFFF, false));
            LinearLayout.LayoutParams l = kit.lp(MainActivity.MP, MainActivity.WC, 0); l.setMargins(kit.dp(16), 0, kit.dp(16), kit.dp(10));
            col.addView(tv, l);
            Depth.card(tv);   // v24.5
            final int qq = q;
            tv.setOnClickListener(x -> { if (qq == 0) openGenerator(); else if (qq == 1) openPomodoro(); else openBreathe(); });
        }
        ma.pageKit.sectionTitle(col, "One tap");
        TextView bed = kit.pill("🌙 Bedtime: Sleep mix + ocean, off in 45 min", false);
        LinearLayout bedr = new LinearLayout(ma); bedr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        bedr.addView(bed, kit.lp(MainActivity.WC, MainActivity.WC, 0)); col.addView(bedr);
        bed.setOnClickListener(x -> {
            loadGenPrefs();
            Generator.beat = 2f; Generator.noise = 5; Generator.iso = false;
            if (Generator.toneVol == 0) Generator.toneVol = 0.4f;
            if (Generator.noiseVol == 0) Generator.noiseVol = 0.5f;
            long end = System.currentTimeMillis() + 45 * 60000L;
            Generator.stopAt = end; Generator.start();
            PlayerSettings.sleepAt = end; PlayerSettings.sleepEndOfSong = false;
            ma.discoverScreen.playMoodMix(1);
            ma.toast("Bedtime on • everything stops in 45 min");
            kit.ui.postDelayed(ma.focusScreen::fillFocusHub, 200);
        });
        final String[][] quick = {{"Deep sleep", "2", "5", "0"}, {"Deep focus", "16", "2", "0"}, {"Meditate", "6", "4", "0"}, {"Relax", "10", "3", "0"}, {"Study, speakers", "14", "2", "1"}};
        HorizontalScrollView hs = new HorizontalScrollView(ma); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout qr = new LinearLayout(ma); qr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6)); hs.addView(qr);
        for (String[] qd : quick) {
            TextView c = kit.pill(qd[0], false);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            qr.addView(c, l);
            c.setOnClickListener(x -> {
                android.content.SharedPreferences sp = ma.getSharedPreferences("gen", MainActivity.MODE_PRIVATE);
                loadGenPrefs();
                Generator.beat = Float.parseFloat(qd[1]); Generator.noise = Integer.parseInt(qd[2]); Generator.iso = "1".equals(qd[3]);
                if (Generator.toneVol == 0) Generator.toneVol = 0.6f;
                if (Generator.noiseVol == 0) Generator.noiseVol = 0.5f;
                sp.edit().putFloat("beat", Generator.beat).putInt("noise", Generator.noise).putBoolean("iso", Generator.iso).putFloat("tone", Generator.toneVol).putFloat("nv", Generator.noiseVol).apply();
                Generator.stopAt = 0;
                Generator.start();
                ma.toast(qd[0] + " on");
                kit.ui.postDelayed(ma.focusScreen::fillFocusHub, 150);
            });
        }
        col.addView(hs);
        ma.pageKit.sectionTitle(col, "Mixes from your library");
        HorizontalScrollView mh = new HorizontalScrollView(ma); mh.setHorizontalScrollBarEnabled(false);
        LinearLayout mr = new LinearLayout(ma); mr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6)); mh.addView(mr);
        for (int i = 0; i < Taste.MOOD_NAMES.length; i++) {
            final int k = i;
            TextView c = kit.pill(Taste.MOOD_NAMES[i], false);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            mr.addView(c, l);
            c.setOnClickListener(x -> ma.discoverScreen.openMoodMix(k));
        }
        col.addView(mh);
    }

    // ---------- v7.7 focus timer (pomodoro) ----------
    void loadGenPrefs() {
        android.content.SharedPreferences sp = ma.getSharedPreferences("gen", MainActivity.MODE_PRIVATE);
        Generator.beat = sp.getFloat("beat", 10f); Generator.carrier = sp.getFloat("car", 200f);
        Generator.noise = sp.getInt("noise", 0); Generator.toneVol = sp.getFloat("tone", 0.6f);
        Generator.noiseVol = sp.getFloat("nv", 0.5f); Generator.master = sp.getFloat("vol", 0.7f); Generator.iso = sp.getBoolean("iso", false);
    }

    void openPomodoro() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Focus timer", "Work, then a break, with a soft chime between • keeps running if you leave this screen"));
        final android.content.SharedPreferences sp = ma.getSharedPreferences("pomo", MainActivity.MODE_PRIVATE);
        if (!Pomodoro.running) {
            Pomodoro.workMin = sp.getInt("w", 25); Pomodoro.breakMin = sp.getInt("b", 5); Pomodoro.longMin = sp.getInt("l", 15);
            Pomodoro.rounds = sp.getInt("r", 4); Pomodoro.withSounds = sp.getBoolean("snd", true); Pomodoro.pauseMusic = sp.getBoolean("pm", false);
            Pomodoro.withMix = sp.getBoolean("mix", false);
        }
        Pomodoro.startSounds = () -> { loadGenPrefs(); Generator.stopAt = 0; Generator.start(); };
        Pomodoro.startMix = () -> ma.discoverScreen.playMoodMix(0);
        TextView phase = kit.text("", Ui.TEXT_SUBTITLE, MainActivity.SUB, true); phase.setGravity(Gravity.CENTER);
        TextView big = kit.text("", 64, MainActivity.TXT, true); big.setGravity(Gravity.CENTER);
        TextView rd = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false); rd.setGravity(Gravity.CENTER);
        col.addView(phase, kit.lp(MainActivity.MP, MainActivity.WC, 0)); col.addView(big, kit.lp(MainActivity.MP, MainActivity.WC, 0)); col.addView(rd, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        TextView go = kit.pill("", true); go.setTextSize(Ui.TEXT_SUBTITLE);
        TextView sk = kit.pill("Skip", false);
        LinearLayout gr = new LinearLayout(ma); gr.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(8));
        gr.addView(go, kit.lp(0, kit.dp(48), 1)); LinearLayout.LayoutParams skl = kit.lp(MainActivity.WC, kit.dp(48), 0); skl.setMarginStart(kit.dp(8)); gr.addView(sk, skl);
        col.addView(gr);
        Runnable upd = () -> {
            long left = Pomodoro.running ? Math.max(0, Pomodoro.phaseEnd - System.currentTimeMillis()) : Pomodoro.workMin * 60000L;
            long s2 = (left + 999) / 1000;
            big.setText(String.format(java.util.Locale.US, "%02d:%02d", s2 / 60, s2 % 60));
            phase.setText(!Pomodoro.running ? "Ready" : Pomodoro.onBreak ? (Pomodoro.round >= Pomodoro.rounds ? "Long break" : "Break") : "Focus");
            phase.setTextColor(Pomodoro.running && !Pomodoro.onBreak ? MainActivity.ACCENT : MainActivity.SUB);
            Tr.text(rd, "Round " + (Pomodoro.running ? Pomodoro.round : 1) + " of " + Pomodoro.rounds);
            go.setText(Pomodoro.running ? "Stop" : "Start");
            sk.setVisibility(Pomodoro.running ? View.VISIBLE : View.GONE);
        };
        Pomodoro.onChange = () -> { if (ma.resumedNow) kit.ui.post(upd); };   // v23.9: no screen updates while the app is away
        upd.run();
        go.setOnClickListener(x -> { if (Pomodoro.running) Pomodoro.stop(); else Pomodoro.start(); upd.run(); });
        sk.setOnClickListener(x -> Pomodoro.skip());
        String[][] rows = {{"Focus", "w", "15,25,40,50,90"}, {"Break", "b", "3,5,10,15"}, {"Long break", "l", "10,15,20,30"}, {"Rounds", "r", "2,3,4,6"}};
        for (String[] rw : rows) {
            ma.pageKit.sectionTitle(col, rw[0]);
            LinearLayout rr = new LinearLayout(ma); rr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
            HorizontalScrollView hs = new HorizontalScrollView(ma); hs.setHorizontalScrollBarEnabled(false); hs.addView(rr);
            List<TextView> ps = new ArrayList<>();
            final String key = rw[1];
            final String[] vals = rw[2].split(",");
            int cur = key.equals("w") ? Pomodoro.workMin : key.equals("b") ? Pomodoro.breakMin : key.equals("l") ? Pomodoro.longMin : Pomodoro.rounds;
            for (String v : vals) {
                final int n = Integer.parseInt(v);
                TextView c = kit.pill(key.equals("r") ? v : v + " min", n == cur);
                LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
                rr.addView(c, l); ps.add(c);
                c.setOnClickListener(x -> {
                    if (key.equals("w")) Pomodoro.workMin = n; else if (key.equals("b")) Pomodoro.breakMin = n; else if (key.equals("l")) Pomodoro.longMin = n; else Pomodoro.rounds = n;
                    sp.edit().putInt(key, n).apply();
                    for (int j = 0; j < ps.size(); j++) kit.setPill(ps.get(j), Integer.parseInt(vals[j]) == n);
                    upd.run();
                });
            }
            col.addView(hs);
        }
        ma.pageKit.sectionTitle(col, "During focus");
        LinearLayout op = new LinearLayout(ma); op.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
        TextView o1 = kit.pill("Play Focus sounds", Pomodoro.withSounds), o2 = kit.pill("Pause music on breaks", Pomodoro.pauseMusic), o3 = kit.pill("Play my Focus mix", Pomodoro.withMix);
        LinearLayout.LayoutParams ol = kit.lp(MainActivity.WC, MainActivity.WC, 0); ol.setMarginEnd(kit.dp(8));
        LinearLayout.LayoutParams ol2 = kit.lp(MainActivity.WC, MainActivity.WC, 0); ol2.setMarginEnd(kit.dp(8));
        op.addView(o1, ol); op.addView(o3, ol2); op.addView(o2, kit.lp(MainActivity.WC, MainActivity.WC, 0));
        o3.setOnClickListener(x -> { Pomodoro.withMix = !Pomodoro.withMix; sp.edit().putBoolean("mix", Pomodoro.withMix).apply(); kit.setPill(o3, Pomodoro.withMix); });
        HorizontalScrollView ohs = new HorizontalScrollView(ma); ohs.setHorizontalScrollBarEnabled(false); ohs.addView(op);
        col.addView(ohs);
        o1.setOnClickListener(x -> { Pomodoro.withSounds = !Pomodoro.withSounds; sp.edit().putBoolean("snd", Pomodoro.withSounds).apply(); kit.setPill(o1, Pomodoro.withSounds);
            if (Pomodoro.running && !Pomodoro.onBreak) { if (Pomodoro.withSounds) Pomodoro.startSounds.run(); else Generator.stop(); } });
        o2.setOnClickListener(x -> { Pomodoro.pauseMusic = !Pomodoro.pauseMusic; sp.edit().putBoolean("pm", Pomodoro.pauseMusic).apply(); kit.setPill(o2, Pomodoro.pauseMusic); });
        TextView hint = kit.text("Focus sounds use the beat and noise you last chose on the Focus sounds page.", Ui.TEXT_SMALL, MainActivity.SUB, false);
        hint.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(8));
        col.addView(hint);
    }

    // ---------- v7.6 breathing guide ----------
    void openBreathe() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Breathe", "Follow the circle • a soft tap at each change • works over music and Focus sounds"));
        android.content.SharedPreferences sp = ma.getSharedPreferences("gen", MainActivity.MODE_PRIVATE);
        final String[] names = {"Box 4-4-4-4", "Relax 4-7-8", "Calm 5.5-5.5", "Sleep 4-6", "Energy 6-0-2"};
        final float[][] pats = {{4, 4, 4, 4}, {4, 7, 8, 0}, {5.5f, 0, 5.5f, 0}, {4, 0, 6, 0}, {6, 0, 2, 0}};
        final String[] about = {"Steady and clear. Used by divers and pilots to stay calm under pressure.", "Long out-breath slows the heart. Good before sleep, 4 rounds to start.",
                "About 5.5 breaths a minute, the pace where heart rhythm settles most.", "Out-breath longer than in-breath to wind down.", "Quick out-breath to wake up. Stop if you feel dizzy."};
        final int[] sel = {Math.min(sp.getInt("brp", 0), names.length - 1)};
        final int[] mins = {sp.getInt("brm", 5)};
        BreathView bv = new BreathView(ma);
        bv.color = MainActivity.ACCENT; bv.txt = MainActivity.TXT;
        TextView ab = kit.text(about[sel[0]], Ui.TEXT_SMALL, MainActivity.SUB, false);
        ab.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(8));
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pr = new LinearLayout(ma); pr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6)); hs.addView(pr);
        List<TextView> pp = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView c = kit.pill(names[i], i == sel[0]);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            pr.addView(c, l); pp.add(c);
            c.setOnClickListener(x -> {
                sel[0] = k; sp.edit().putInt("brp", k).apply(); ab.setText(about[k]);
                for (int j = 0; j < pp.size(); j++) kit.setPill(pp.get(j), j == k);
                if (bv.running) bv.begin(pats[k], mins[0]);
            });
        }
        col.addView(hs);
        col.addView(ab);
        col.addView(bv, kit.lp(MainActivity.MP, kit.dp(340), 0));
        Rotation.onChange(bv, () -> {   // v16.8: on a short landscape screen the circle shrinks to fit (340 dp otherwise)
            android.content.res.Configuration cf = Rotation.cfg(ma);
            int h = Rotation.compact(ma) ? LandLayout.fitHeightDp(340, cf.screenHeightDp, 110, 200) : 340;
            android.view.ViewGroup.LayoutParams bl = bv.getLayoutParams();
            if (bl != null && bl.height != kit.dp(h)) { bl.height = kit.dp(h); bv.setLayoutParams(bl); }
        });
        LinearLayout mr = new LinearLayout(ma); mr.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8));
        int[] mm = {3, 5, 10, 20, 0};
        List<TextView> mp2 = new ArrayList<>();
        for (int i = 0; i < mm.length; i++) {
            final int m = mm[i];
            TextView c = kit.pill(m == 0 ? "No limit" : m + " min", m == mins[0]);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            mr.addView(c, l); mp2.add(c);
            c.setOnClickListener(x -> {
                mins[0] = m; sp.edit().putInt("brm", m).apply();
                for (int j = 0; j < mp2.size(); j++) kit.setPill(mp2.get(j), mm[j] == m);
            });
        }
        HorizontalScrollView mhs = new HorizontalScrollView(ma); mhs.setHorizontalScrollBarEnabled(false); mhs.addView(mr);
        col.addView(mhs);
        bv.sound = sp.getBoolean("brs", false);
        TextView snd = kit.pill("Sound cues", bv.sound);
        LinearLayout sr2 = new LinearLayout(ma); sr2.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(4));
        sr2.addView(snd, kit.lp(MainActivity.WC, MainActivity.WC, 0)); col.addView(sr2);
        snd.setOnClickListener(x -> { bv.sound = !bv.sound; sp.edit().putBoolean("brs", bv.sound).apply(); kit.setPill(snd, bv.sound); });
        TextView go = kit.pill("Start", true);
        go.setTextSize(Ui.TEXT_SUBTITLE); go.setGravity(Gravity.CENTER);
        LinearLayout gr = new LinearLayout(ma); gr.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8));
        gr.addView(go, kit.lp(MainActivity.MP, kit.dp(48), 0));
        col.addView(gr);
        bv.onEnd = () -> { Tr.text(go, "Start"); ma.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); ma.toast("Nice. " + bv.cycles + " breaths"); };
        go.setOnClickListener(x -> {
            if (bv.running) { bv.end(); Tr.text(go, "Start"); ma.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
            else { bv.begin(pats[sel[0]], mins[0]); Tr.text(go, "Stop"); ma.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        });
        bv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) { bv.end(); ma.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        });
    }

    void openGenerator() { fillGenerator(ma.pageKit.newPage()); }

    void fillGenerator(LinearLayout col) {
        col.removeAllViews();
        col.addView(ma.pageKit.pageHeader("Focus sounds", "Binaural beats and noise • works offline, plays over your music"));
        android.content.SharedPreferences sp = ma.getSharedPreferences("gen", MainActivity.MODE_PRIVATE);
        Generator.beat = sp.getFloat("beat", 10f); Generator.carrier = sp.getFloat("car", 200f);
        Generator.noise = sp.getInt("noise", 0); Generator.toneVol = sp.getFloat("tone", 0.6f);
        Generator.noiseVol = sp.getFloat("nv", 0.5f); Generator.master = sp.getFloat("vol", 0.7f); Generator.iso = sp.getBoolean("iso", false);
        TextView info = kit.text("", Ui.TEXT_BODY, MainActivity.SUB, false);
        info.setPadding(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(10));
        Runnable upd = () -> {
            String[] nn = {"no noise", "white noise", "pink noise", "brown noise", "rain", "ocean waves"};
            info.setText(String.format(java.util.Locale.US, "%.1f Hz %s on a %d Hz tone, %s. %s", Generator.beat, Generator.iso ? "pulses" : "beat", (int) Generator.carrier, nn[Generator.noise],
                    Generator.iso ? "Isochronic pulses work on speakers too." : "Use headphones: each ear gets a slightly different tone."));
        };
        upd.run();
        TextView br = kit.pill("Breathing guide  →", false);
        LinearLayout brr = new LinearLayout(ma); brr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(6));
        brr.addView(br, kit.lp(MainActivity.WC, MainActivity.WC, 0)); col.addView(brr);
        br.setOnClickListener(x -> openBreathe());
        TextView pm = kit.pill("Focus timer  →", false);
        LinearLayout.LayoutParams pml = kit.lp(MainActivity.WC, MainActivity.WC, 0); pml.setMarginStart(kit.dp(8));
        brr.addView(pm, pml);
        pm.setOnClickListener(x -> openPomodoro());
        ma.pageKit.sectionTitle(col, "Brainwave");
        String[][] pre = {{"Delta • Sleep", "2"}, {"Theta • Meditate", "6"}, {"Alpha • Relax", "10"}, {"Beta • Focus", "16"}, {"Gamma • Concentrate", "40"}, {"Tone off", "0"}};
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pr = new LinearLayout(ma);
        pr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        hs.addView(pr);
        List<TextView> pp = new ArrayList<>();
        for (String[] p : pre) {
            float b = Float.parseFloat(p[1]);
            boolean on = b == 0 ? Generator.toneVol == 0 : (Generator.toneVol > 0 && Math.abs(Generator.beat - b) < 0.01);
            TextView c = kit.pill(p[0], on);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            pr.addView(c, l);
            pp.add(c);
            c.setOnClickListener(x -> {
                if (b == 0) Generator.toneVol = 0; else { Generator.beat = b; if (Generator.toneVol == 0) Generator.toneVol = 0.6f; }
                sp.edit().putFloat("beat", Generator.beat).putFloat("tone", Generator.toneVol).apply();
                fillGenerator(col);
            });
        }
        col.addView(hs);
        col.addView(info);
        ma.pageKit.sectionTitle(col, "Noise");
        LinearLayout nr = new LinearLayout(ma);
        nr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        String[] nn = {"Off", "White", "Pink", "Brown", "Rain", "Ocean"};
        HorizontalScrollView nhs = new HorizontalScrollView(ma);
        nhs.setHorizontalScrollBarEnabled(false);
        nhs.addView(nr);
        for (int i = 0; i < nn.length; i++) {
            final int k = i;
            TextView c = kit.pill(nn[i], Generator.noise == i);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            nr.addView(c, l);
            c.setOnClickListener(x -> { Generator.noise = k; if (k > 0 && Generator.noiseVol == 0) Generator.noiseVol = 0.5f; sp.edit().putInt("noise", k).putFloat("nv", Generator.noiseVol).apply(); fillGenerator(col); });
        }
        col.addView(nhs);
        ma.pageKit.sectionTitle(col, "Tone type");
        LinearLayout ty = new LinearLayout(ma);
        ty.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        String[] tn = {"Binaural • headphones", "Isochronic • speakers OK"};
        for (int i = 0; i < 2; i++) {
            final boolean is = i == 1;
            TextView c = kit.pill(tn[i], Generator.iso == is);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            ty.addView(c, l);
            c.setOnClickListener(x -> { Generator.iso = is; sp.edit().putBoolean("iso", is).apply(); fillGenerator(col); });
        }
        col.addView(ty);
        String[] lbl = {"Tone pitch", "Tone volume", "Noise volume", "Overall volume"};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            TextView t = kit.text(lbl[i], Ui.TEXT_BODY, MainActivity.TXT, false);
            t.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), 0);
            col.addView(t);
            int v = k == 0 ? (int) Generator.carrier - 100 : (int) ((k == 1 ? Generator.toneVol : k == 2 ? Generator.noiseVol : Generator.master) * 100);
            SeekBar s = ma.eqScreen.slider(k == 0 ? 300 : 100, v);
            s.setPadding(kit.dp(20), kit.dp(4), kit.dp(20), kit.dp(4));
            col.addView(s);
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int p, boolean u) {
                    if (k == 0) Generator.carrier = 100 + p; else if (k == 1) Generator.toneVol = p / 100f; else if (k == 2) Generator.noiseVol = p / 100f; else Generator.master = p / 100f;
                    upd.run();
                }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {
                    sp.edit().putFloat("car", Generator.carrier).putFloat("tone", Generator.toneVol).putFloat("nv", Generator.noiseVol).putFloat("vol", Generator.master).apply();
                }
            });
        }
        ma.pageKit.sectionTitle(col, "Stop after");
        HorizontalScrollView ths = new HorizontalScrollView(ma);
        ths.setHorizontalScrollBarEnabled(false);
        LinearLayout tr = new LinearLayout(ma);
        tr.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(8));
        ths.addView(tr);
        int[] mins = {0, 15, 30, 60, 90};
        int cur = sp.getInt("timer", 0);
        for (int mn : mins) {
            TextView c = kit.pill(mn == 0 ? "No timer" : mn + " min", cur == mn);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(8));
            tr.addView(c, l);
            c.setOnClickListener(x -> {
                sp.edit().putInt("timer", mn).apply();
                if (Generator.running) Generator.stopAt = mn == 0 ? 0 : System.currentTimeMillis() + mn * 60000L;
                fillGenerator(col);
            });
        }
        col.addView(ths);
        TextView go = kit.pill(Generator.running ? "Stop" : "Start", true);
        go.setGravity(Gravity.CENTER);
        go.setTextSize(Ui.TEXT_SUBTITLE);
        go.setPadding(kit.dp(20), kit.dp(14), kit.dp(20), kit.dp(14));
        LinearLayout.LayoutParams gl = kit.lp(MainActivity.MP, MainActivity.WC, 0);
        gl.setMargins(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(24));
        col.addView(go, gl);
        go.setOnClickListener(x -> {
            if (Generator.running) { Generator.stop(); Tr.text(go, "Start"); }
            else {
                int mn = sp.getInt("timer", 0);
                Generator.stopAt = mn == 0 ? 0 : System.currentTimeMillis() + mn * 60000L;
                Generator.start(); Tr.text(go, "Stop");
            }
        });
    }

    TextView soundNote() {
        TextView n = kit.text("〰 " + Tr.t("Re-ordered by how they sound next to your music"), Ui.TEXT_SMALL, MainActivity.ACCENT, false);
        n.setPadding(kit.dp(16), 0, kit.dp(16), kit.dp(4));
        return n;
    }
}
