package com.arman.musicplayer;

import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import static com.arman.musicplayer.MainActivity.MP;
import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;

/**
 * v25.6: Settings › Diagnostics › App health. One glance at how the app is doing on this phone: crashes and screen
 * freezes this week, what the effects are doing right now and why, memory, storage and the cover cache, with
 * one-tap fixes. Everything is read on the phone; nothing is sent anywhere.
 */
final class AppHealth {
    private AppHealth() {}

    static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;
    static final int GOOD = 0, WATCH = 1, ATTENTION = 2;

    /** Crashes / freezes in the last week → GOOD, WATCH or ATTENTION. Pure. */
    static int verdict(int crashes, int freezes) {
        if (crashes >= 2 || freezes >= 3) return ATTENTION;
        if (crashes == 1 || freezes >= 1) return WATCH;
        return GOOD;
    }

    /** How many entries fall in the last week, split into {crashes, freezes}. Pure. */
    static int[] countWeek(List<CrashStore.Crash> list, long now) {
        int c = 0, f = 0;
        if (list != null) for (CrashStore.Crash x : list) {
            if (x == null || now - x.time > WEEK_MS || x.time > now + 60_000) continue;
            if (x.thread != null && x.thread.contains("freeze")) f++; else c++;
        }
        return new int[]{c, f};
    }

    /** Why the effects are at their current level (English key, translated on screen). Pure. */
    static String effectsReason(int chosen, int phoneState, int stutterCap) {
        if (chosen == Feel.OFF) return "Off (your choice)";
        if (phoneState == Depth.SAVE) return "Paused: battery saver or the phone is hot";
        if (stutterCap < chosen) return stutterCap == Feel.OFF ? "Paused for a few minutes: the phone was stuttering" : "Softer for a few minutes: the phone was stuttering";
        if (phoneState == Depth.LOW && chosen == Feel.LIVELY) return "Softer: battery is low";
        return chosen == Feel.LIVELY ? "Lively, running normally" : "Subtle, running normally";
    }

    static void open(final MainActivity a) {
        LinearLayout col = MoreUi.overlayPage(a, Tr.t("App health"));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        final LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        col.addView(sv, new LinearLayout.LayoutParams(MP, 0, 1f));
        fill(a, body);
    }

    private static void fill(final MainActivity a, final LinearLayout body) {
        body.removeAllViews();
        long now = System.currentTimeMillis();
        int[] cw = countWeek(CrashStore.list(CrashStore.dir(a)), now);
        int v = verdict(cw[0], cw[1]);
        TextView head = a.text(v == GOOD ? "Everything looks good" : v == WATCH ? "Mostly fine, worth a look" : "Needs attention",
                Ui.TEXT_TITLE, TXT, true);
        body.addView(head);
        body.addView(a.text(v == GOOD ? "No crashes or freezes this week." : "If it keeps happening, send a report so it can be fixed.",
                Ui.TEXT_SMALL, SUB, false));

        section(a, body, "This week");
        row(a, body, "Crashes", String.valueOf(cw[0]));
        row(a, body, "Screen freezes", String.valueOf(cw[1]));

        section(a, body, "Hidden errors");   // v25.9: errors the app caught without crashing
        java.util.List<String[]> areas = AppLog.topAreas(a, 3);
        if (areas.isEmpty()) row(a, body, "This week", Tr.t("No hidden errors"));
        else for (String[] ar : areas) row(a, body, ar[0], ar[1]);

        section(a, body, "Smoothness");   // v27.7: slow frames this session, worst places first
        int fp = FrameStats.pct(JankGuard.stats.slow, JankGuard.stats.frames);
        row(a, body, "Slow frames", fp < 0 ? Tr.t("Not measured yet") : num(fp) + "%");
        for (String[] w : JankGuard.stats.worst(3)) row(a, body, w[0], Tr.on ? Tr.faDigits(w[1]) : w[1]);

        section(a, body, "Covers");   // v27.7: helps find covers that blink or come late
        int ip = CoverStats.instantPct(CoverStats.asked.get(), CoverStats.instant.get());
        row(a, body, "Shown instantly", ip < 0 ? Tr.t("Not measured yet") : num(ip) + "%");
        row(a, body, "Came late", num(CoverStats.late.get()) + (CoverStats.late.get() > 0
                ? " • " + num((int) CoverStats.avgLate(CoverStats.lateMsTotal.get(), CoverStats.late.get())) + " ms" : ""));
        row(a, body, "Slower than half a second", num(CoverStats.slow.get()));
        row(a, body, "Blinks avoided", num(CoverStats.kept.get()));

        section(a, body, "Effects");
        int chosen = Touch.level(a);
        row(a, body, "Now", Tr.t(effectsReason(chosen, Depth.phoneState(a), JankGuard.cap())));

        section(a, body, "Phone");
        Runtime rt = Runtime.getRuntime();
        row(a, body, "Memory used", MoreUi.mb(rt.totalMemory() - rt.freeMemory()) + " / " + MoreUi.mb(rt.maxMemory()));
        try { row(a, body, "Free storage", MoreUi.mb(new android.os.StatFs(a.getFilesDir().getPath()).getAvailableBytes())); } catch (Throwable ignored) { }
        row(a, body, "Cover cache", MoreUi.mb(ImageLoader.cache.size()) + " / " + MoreUi.mb(ImageLoader.cache.maxSize()));
        try {
            java.io.File sp = new java.io.File(a.getApplicationInfo().dataDir, "shared_prefs");
            long sz = 0; java.io.File[] fs = sp.listFiles();
            if (fs != null) for (java.io.File f : fs) sz += f.length();
            row(a, body, "Settings data", MoreUi.mb(sz));
        } catch (Throwable ignored) { }
        row(a, body, "Version", a.appVersion());

        section(a, body, "Quick fixes");
        fix(a, body, "Reload covers", () -> {
            ImageLoader.missing.clear();
            ImageLoader.cache.evictAll();
            a.toast(Tr.t("Covers will load again"));
            fill(a, body);
        });
        fix(a, body, "Turn effects back on", () -> {
            JankGuard.reset();
            a.toast(Tr.t("Effects are back to your setting"));
            fill(a, body);
        });
        fix(a, body, "Open error report", () -> MoreUi.openErrorReport(a));
        fix(a, body, "Report a problem", () -> ProblemReport.open(a));
    }

    private static String num(long n) { return Tr.on ? Tr.faDigits(String.valueOf(n)) : String.valueOf(n); }

    private static void section(MainActivity a, LinearLayout body, String title) {
        TextView t = a.text(title, Ui.TEXT_SMALL, MainActivity.ACCENT, true);
        LinearLayout.LayoutParams lp = a.lp(MP, WC, 0); lp.topMargin = a.dp(18); lp.bottomMargin = a.dp(4);
        body.addView(t, lp);
    }

    private static void row(MainActivity a, LinearLayout body, String label, String value) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, a.dp(6), 0, a.dp(6));
        r.addView(a.text(label, Ui.TEXT_BODY, TXT, false), a.lp(0, WC, 1f));
        TextView val = new TextView(a);
        val.setText(value); val.setTextSize(Ui.TEXT_BODY); val.setTextColor(SUB);
        Fonts.weight(val, Ui.W_BOLD);
        val.setGravity(Gravity.END);
        r.addView(val, a.lp(0, WC, 1.4f));
        body.addView(r, a.lp(MP, WC, 0));
    }

    private static void fix(MainActivity a, LinearLayout body, String label, Runnable run) {
        TextView p = a.pill(label, false);
        p.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams lp = a.lp(WC, WC, 0); lp.topMargin = a.dp(8);
        p.setOnClickListener(x -> { try { run.run(); } catch (Throwable t) { AppLog.w("AppHealth", t); } });
        body.addView(p, lp);
    }
}
