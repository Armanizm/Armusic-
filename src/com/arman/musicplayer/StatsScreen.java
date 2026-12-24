package com.arman.musicplayer;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Listening stats and the weekly recap card.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class StatsScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    StatsScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    /** v9.1: a recap card for the last 7 days, also used as the shared picture. */
    @SuppressWarnings("unchecked")
    View weekRecap(long weekMs, long prevMs, boolean withShare) {
        Object[] w = Stats.week(ma);
        java.util.Map<String, Integer> s = (java.util.Map<String, Integer>) w[0], a = (java.util.Map<String, Integer>) w[2];
        java.util.Map<String, String> n = (java.util.Map<String, String>) w[1];
        int[] b = (int[]) w[3]; int plays = (Integer) w[4];
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(kit.dp(20), kit.dp(16), kit.dp(20), kit.dp(16));
        c.setBackground(kit.gradient(Ui.LARGE));
        LinearLayout.LayoutParams cl = kit.lp(MainActivity.MP, MainActivity.WC, 0); cl.topMargin = kit.dp(14);
        c.setLayoutParams(cl);
        c.addView(kit.text("Your week", Ui.TEXT_SMALL, MainActivity.ON_ACC, true));
        c.addView(kit.text(fmtListen(weekMs) + " • " + plays + " plays", Ui.TEXT_TITLE, MainActivity.ON_ACC, true));
        if (prevMs > 0) {
            int pct = (int) Math.round((weekMs - prevMs) * 100.0 / prevMs);
            c.addView(kit.text("vs last week: " + (pct >= 0 ? "▲ " + pct : "▼ " + (-pct)) + "%", Ui.TEXT_SMALL, MainActivity.ON_ACC, false));
        }
        int bi = 0; for (int q = 1; q < 4; q++) if (b[q] > b[bi]) bi = q;
        if (plays > 0) c.addView(kit.text("Most listening: " + Tr.t(Stats.BUCKETS[bi]), Ui.TEXT_SMALL, MainActivity.ON_ACC, false));
        List<String> ts = new ArrayList<>(s.keySet());
        java.util.Collections.sort(ts, (x, y) -> Integer.compare(s.get(y), s.get(x)));
        if (!ts.isEmpty()) {
            TextView h = kit.text("Top songs", Ui.TEXT_BODY, MainActivity.ON_ACC, true); h.setPadding(0, kit.dp(10), 0, kit.dp(2)); c.addView(h);
            for (int i = 0; i < Math.min(3, ts.size()); i++) {
                String nm = n.containsKey(ts.get(i)) ? n.get(ts.get(i)) : "?";
                TextView r = kit.text((i + 1) + ". " + nm + " • " + s.get(ts.get(i)), Ui.TEXT_SMALL, MainActivity.ON_ACC, false);
                r.setSingleLine(true); r.setEllipsize(TextUtils.TruncateAt.END); c.addView(r);
            }
        }
        List<String> as = new ArrayList<>(a.keySet());
        java.util.Collections.sort(as, (x, y) -> Integer.compare(a.get(y), a.get(x)));
        if (!as.isEmpty()) {
            TextView h = kit.text("Top artists", Ui.TEXT_BODY, MainActivity.ON_ACC, true); h.setPadding(0, kit.dp(10), 0, kit.dp(2)); c.addView(h);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(3, as.size()); i++) sb.append(i == 0 ? "" : " • ").append(as.get(i));
            TextView r = kit.text(sb.toString(), Ui.TEXT_SMALL, MainActivity.ON_ACC, false); r.setMaxLines(2); c.addView(r);
        }
        if (plays == 0) c.addView(kit.text("Your recap fills in as you listen this week.", Ui.TEXT_SMALL, MainActivity.ON_ACC, false));
        if (withShare && plays > 0) {
            TextView sh = kit.text("Share my week", Ui.TEXT_SMALL, MainActivity.ACCENT, true);
            sh.setBackground(kit.round(0xFFFFFFFF, Ui.PILL));
            sh.setPadding(kit.dp(14), kit.dp(8), kit.dp(14), kit.dp(8));
            LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.topMargin = kit.dp(12);
            final long wm = weekMs, pm = prevMs;
            sh.setOnClickListener(x -> shareWeek(wm, pm));
            c.addView(sh, sl);
        }
        return c;
    }

    void shareWeek(long weekMs, long prevMs) {
        if (Build.VERSION.SDK_INT < 29) { ma.toast("Sharing needs Android 10 or newer"); return; }
        try {
            View v = weekRecap(weekMs, prevMs, false);
            LinearLayout frame = new LinearLayout(ma);
            frame.setOrientation(LinearLayout.VERTICAL);
            frame.setBackgroundColor(MainActivity.BG);
            frame.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(16));
            frame.addView(v);
            TextView foot = kit.text("Armusic", Ui.TEXT_SMALL, MainActivity.SUB, true); foot.setPadding(0, kit.dp(10), 0, 0); foot.setGravity(Gravity.END);
            frame.addView(foot, kit.lp(MainActivity.MP, MainActivity.WC, 0));
            Tr.tree(frame);
            int wpx = kit.dp(360);
            frame.measure(View.MeasureSpec.makeMeasureSpec(wpx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            frame.layout(0, 0, frame.getMeasuredWidth(), frame.getMeasuredHeight());
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(frame.getMeasuredWidth(), frame.getMeasuredHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            frame.draw(new android.graphics.Canvas(bm));
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, "armusic-week-" + Stats.day(System.currentTimeMillis()) + ".png");
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Armusic");
            Uri u = ma.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (u == null) { ma.toast("Couldn't save the picture"); return; }
            try (java.io.OutputStream os = ma.getContentResolver().openOutputStream(u)) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, os); }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ma.startActivity(Intent.createChooser(i, "Share my week"));
        } catch (Exception e) { ma.toast("Couldn't share"); }
    }

    void showStats() {
        JSONObject counts = Stats.obj(ma, "counts"), artists = Stats.obj(ma, "artists"), days = Stats.obj(ma, "days");
        ScrollView sv = new ScrollView(ma);
        LinearLayout col = new LinearLayout(ma);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(kit.dp(24), kit.dp(8), kit.dp(24), kit.dp(8));
        sv.addView(col);
        long now = System.currentTimeMillis(), week = 0, max = 1;
        long[] per = new long[7];
        String[] lab = new String[7];
        for (int i = 6; i >= 0; i--) {
            long t = now - i * 86400000L;
            per[6 - i] = days.optLong(Stats.day(t));
            lab[6 - i] = Tr.on ? Jalali.weekday(t).substring(0, 1) : new java.text.SimpleDateFormat("EEE", java.util.Locale.US).format(new java.util.Date(t));
            week += per[6 - i];
            max = Math.max(max, per[6 - i]);
        }
        col.addView(kit.text(fmtListen(week) + " this week", Ui.TEXT_TITLE, MainActivity.TXT, true));
        col.addView(kit.text(fmtListen(per[6]) + " today • " + Stats.p(ma).getInt("total", 0) + " plays all time", Ui.TEXT_SMALL, MainActivity.SUB, false));
        LinearLayout bars = new LinearLayout(ma);
        bars.setGravity(Gravity.BOTTOM);
        bars.setPadding(0, kit.dp(14), 0, kit.dp(4));
        for (int i = 0; i < 7; i++) {
            LinearLayout c = new LinearLayout(ma);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            View b = new View(ma);
            b.setBackground(i == 6 ? kit.gradient(Ui.SMALL) : kit.round(MainActivity.CARD2, Ui.SMALL));
            int hh = Math.max(kit.dp(4), (int) (kit.dp(90) * per[i] / max));
            LinearLayout.LayoutParams bl = kit.lp(kit.dp(18), hh, 0);
            c.addView(b, bl);
            TextView tl = kit.text(lab[i], Ui.TEXT_CAPTION, MainActivity.SUB, false);
            tl.setPadding(0, kit.dp(4), 0, 0);
            c.addView(tl);
            bars.addView(c, kit.lp(0, kit.dp(115), 1));
        }
        col.addView(bars);
        // v9.1 this week recap
        long prevWeek = 0;
        for (int i = 7; i < 14; i++) prevWeek += days.optLong(Stats.day(now - i * 86400000L));
        final View weekCard = weekRecap(week, prevWeek, true);
        col.addView(weekCard);
        // top songs
        List<PlayerService.Track> pool = new ArrayList<>(lib.allLocal);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PlayerService.Track t : pool) seen.add(t.uri);
        for (PlayerService.Track t : lib.favs) if (seen.add(t.uri)) pool.add(t);
        for (MainActivity.Album a : lib.playlists) for (PlayerService.Track t : a.tracks) if (seen.add(t.uri)) pool.add(t);
        List<PlayerService.Track> top = new ArrayList<>();
        for (PlayerService.Track t : pool) if (Stats.count(counts, t) > 0) top.add(t);
        java.util.Collections.sort(top, (a, b) -> Integer.compare(Stats.count(counts, b), Stats.count(counts, a)));
        TextView h1 = kit.text("Top songs", Ui.TEXT_SUBTITLE, MainActivity.TXT, true); h1.setPadding(0, kit.dp(16), 0, kit.dp(6)); col.addView(h1);
        if (top.isEmpty()) col.addView(kit.text("Nothing yet. A song counts after 30 seconds.", Ui.TEXT_SMALL, MainActivity.SUB, false));
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            PlayerService.Track t = top.get(i);
            col.addView(kit.text((i + 1) + ".  " + t.title + "  —  " + Stats.count(counts, t) + " plays", Ui.TEXT_BODY, MainActivity.TXT, false));
        }
        List<String> an = new ArrayList<>();
        java.util.Iterator<String> it = artists.keys();
        while (it.hasNext()) an.add(it.next());
        java.util.Collections.sort(an, (a, b) -> Integer.compare(artists.optInt(b), artists.optInt(a)));
        TextView h2 = kit.text("Top artists", Ui.TEXT_SUBTITLE, MainActivity.TXT, true); h2.setPadding(0, kit.dp(16), 0, kit.dp(6)); col.addView(h2);
        if (an.isEmpty()) col.addView(kit.text("Nothing yet.", Ui.TEXT_SMALL, MainActivity.SUB, false));
        for (int i = 0; i < Math.min(5, an.size()); i++)
            col.addView(kit.text((i + 1) + ".  " + an.get(i) + "  —  " + artists.optInt(an.get(i)) + " plays", Ui.TEXT_BODY, MainActivity.TXT, false));
        ma.new SBuilder(ma).setTitle("Your listening").setView(sv)
                .setPositiveButton("Close", null)
                .setNeutralButton("Reset", (d, w) -> ma.new SBuilder(ma).setTitle("Reset listening stats?")
                        .setPositiveButton("Reset", (d2, w2) -> { Stats.clear(ma); ma.toast("Stats cleared"); })
                        .setNegativeButton("Cancel", null).show())
                .show();
    }

    static String fmtListen(long ms) {
        long m = ms / 60000;
        if (m < 60) return m + " min";
        return (m / 60) + " h " + (m % 60) + " min";
    }
}
