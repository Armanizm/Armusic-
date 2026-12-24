package com.arman.musicplayer;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.arman.musicplayer.MainActivity.ACCENT;
import static com.arman.musicplayer.MainActivity.BG;
import static com.arman.musicplayer.MainActivity.CARD;
import static com.arman.musicplayer.MainActivity.MP;
import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;

/**
 * v11.0 screens and rows, kept out of MainActivity so it doesn't keep growing:
 * Settings additions, Error report page, radio song heart + "Heard on radio", "Right now" mix,
 * more ambient stations from Radio Browser, sleep timer options, reverb row, sound re-ranking glue.
 */
final class MoreUi {
    private MoreUi() {}

    // ================================================================ Settings
    static void settings(final MainActivity a, final SetUi S) {   // v15.1: rows go to their category pages
        final android.content.SharedPreferences prefs = a.prefs;
        // sound
        S.put("normVol", a.switchRow("Even out volume", "Songs without volume-levelling tags: quiet ones come up and loud ones go down a little (up to 6 dB), measured on your phone",
                prefs.getBoolean("normVol", true), on -> { prefs.edit().putBoolean("normVol", on).apply(); a.toast("Applies from the next song"); }));
        S.put("skipSilence", a.switchRow("Skip silence at start", "Songs on your phone that open with more than 1.5 s of silence start where the music begins",
                prefs.getBoolean("skipSilence", false), on -> prefs.edit().putBoolean("skipSilence", on).apply()));
        S.put("icy", a.switchRow("Radio song titles", "Show the song playing on a radio station, when the station sends it",
                prefs.getBoolean("icy", true), on -> { prefs.edit().putBoolean("icy", on).apply(); if (!on) Icy.stop(); }));

        // online cache
        LinearLayout oc = S.group("offlineCache");
        TextView ot = a.text("Cached for offline", Ui.TEXT_LEAD, TXT, false);
        ot.setPadding(0, a.dp(12), 0, 0);
        oc.addView(ot);
        final TextView size = a.text("", Ui.TEXT_SMALL, SUB, false);
        oc.addView(size);
        final Runnable showSize = () -> AppExecutors.bg().execute(() -> {
            final long b = OnlineCache.size(a);
            final int n = OnlineCache.count(a);
            a.ui.post(() -> Tr.text(size, n + " " + Tr.t("songs") + " • " + mb(b) + "\n" + Tr.t("Full Audius and Jamendo songs you played to the end are kept here, so they play again without internet")));
        });
        showSize.run();
        LinearLayout cr = new LinearLayout(a);
        cr.setPadding(0, a.dp(10), 0, 0);
        final int cur = OnlineCache.capMb(a);
        final List<TextView> cps = new ArrayList<>();
        for (int i = 0; i < OnlineCache.SIZES_MB.length; i++) {
            final int v = OnlineCache.SIZES_MB[i];
            TextView p = a.pill(v == 0 ? "Off" : v >= 1000 ? (v / 1000) + " GB" : v + " MB", v == cur);
            p.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams l = a.lp(0, WC, 1); l.setMarginEnd(a.dp(4));
            cr.addView(p, l);
            cps.add(p);
            p.setOnClickListener(x -> {
                prefs.edit().putInt("ocacheMb", v).apply();
                for (int k = 0; k < cps.size(); k++) a.setPill(cps.get(k), OnlineCache.SIZES_MB[k] == v);
                AppExecutors.bg().execute(() -> { OnlineCache.trim(a); a.ui.post(showSize); });
            });
        }
        oc.addView(cr);
        TextView clr = a.pill("Clear cache", false);
        clr.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams cl = a.lp(WC, WC, 0); cl.topMargin = a.dp(10);
        oc.addView(clr, cl);
        clr.setOnClickListener(x -> a.new SBuilder(a).setMessage("Remove all songs cached for offline?")
                .setPositiveButton("Clear", (d, w) -> AppExecutors.bg().execute(() -> { OnlineCache.clear(a); a.ui.post(() -> { showSize.run(); a.toast("Offline cache cleared"); }); }))
                .setNegativeButton("Cancel", null).show());

        // live wallpaper
        LinearLayout wc = S.group("wallpaper");
        TextView wt = a.text("Live wallpaper", Ui.TEXT_LEAD, TXT, false);
        wt.setPadding(0, a.dp(12), 0, 0);
        wc.addView(wt);
        wc.addView(a.text("Your home screen moves with the music, in your visualizer colours", Ui.TEXT_SMALL, SUB, false));
        LinearLayout wr = new LinearLayout(a);
        wr.setPadding(0, a.dp(10), 0, 0);
        final String[] modes = {"Kaleidoscope", "Breathe"};
        final List<TextView> wps = new ArrayList<>();
        for (int i = 0; i < modes.length; i++) {
            final int k = i;
            TextView p = a.pill(modes[i], prefs.getInt("wpMode", 0) == i);
            p.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams l = a.lp(0, WC, 1); l.setMarginEnd(a.dp(6));
            wr.addView(p, l);
            wps.add(p);
            p.setOnClickListener(x -> { prefs.edit().putInt("wpMode", k).apply(); for (int j = 0; j < wps.size(); j++) a.setPill(wps.get(j), j == k); });
        }
        wc.addView(wr);
        TextView set = a.pill("Set as live wallpaper", true);
        set.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams sl = a.lp(WC, WC, 0); sl.topMargin = a.dp(10);
        wc.addView(set, sl);
        set.setOnClickListener(x -> {
            try {
                Intent i = new Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                i.putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new android.content.ComponentName(a, ArmusicWallpaper.class));
                a.startActivity(i);
            } catch (Exception e) {
                try { a.startActivity(new Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)); }
                catch (Exception e2) { AppLog.w(a, "live wallpaper", e2); a.toast("This phone doesn't offer live wallpapers"); }
            }
        });

        // error report
        LinearLayout ec = S.group("errorReport");
        ec.addView(a.text("Problems the app caught and recovered from. Share it if something misbehaves", Ui.TEXT_SMALL, SUB, false));
        TextView op = a.pill("Open error report", false);
        op.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams ol = a.lp(WC, WC, 0); ol.topMargin = a.dp(10);
        ec.addView(op, ol);
        op.setOnClickListener(x -> openErrorReport(a));
        // v25.6: App health (crashes, freezes, effects, memory, quick fixes)
        TextView ah = a.pill("App health", false);
        ah.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams hl = a.lp(WC, WC, 0); hl.topMargin = a.dp(8);
        ec.addView(ah, hl);
        ah.setOnClickListener(x -> AppHealth.open(a));
        // v18.8: Report a problem (description + crashes + log, shared to Telegram or any app)
        TextView rp = S.put("reportProblem", a.pill("Report a problem", true));   // v20.3: in Backup & help
        rp.setTextSize(Ui.TEXT_SMALL);
        rp.setContentDescription(Tr.t("Report a problem to Arman"));
        LinearLayout.LayoutParams rl = a.lp(WC, WC, 0); rl.topMargin = a.dp(8);
        rp.setLayoutParams(rl);
        rp.setOnClickListener(x -> ProblemReport.open(a));
    }

    static String mb(long b) {
        if (b < 1024 * 1024) return Math.max(0, b / 1024) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }

    // ================================================================ overlay pages (above Settings)
    @android.annotation.SuppressLint("StaticFieldLeak")   // v17.5: cleared in MainActivity.onDestroy
    static View overlay;

    static boolean back(MainActivity a) {
        if (overlay == null || overlay.getParent() == null) return false;
        final View o = overlay;
        overlay = null;
        Motion.exit(o, true, 1f, false, () -> { if (o.getParent() == a.rootFrame) a.rootFrame.removeView(o); });   // v17.0
        return true;
    }

    static LinearLayout overlayPage(final MainActivity a, String title) {
        a.navTok++;
        if (overlay != null && overlay.getParent() != null) { Motion.settle(overlay); if (overlay.getParent() != null) a.rootFrame.removeView(overlay); }
        FrameLayout f = new FrameLayout(a);
        f.setBackgroundColor(BG);
        f.setClickable(true);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(16));
        f.addView(col, new FrameLayout.LayoutParams(MP, MP));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, a.dp(12));
        ImageView bk = a.icon(R.drawable.ic_back, 40, TXT);
        bk.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        bk.setBackground(a.round(CARD, Ui.circle(40)));
        bk.setContentDescription(Tr.t("Back"));
        bk.setOnClickListener(x -> back(a));
        top.addView(bk);
        TextView t = a.text(title, Ui.TEXT_DISPLAY, TXT, true);
        t.setPadding(a.dp(14), 0, 0, 0);
        top.addView(t);
        col.addView(top);
        a.rootFrame.addView(f, new FrameLayout.LayoutParams(MP, MP));
        f.setVisibility(View.GONE);
        Motion.enter(f, true, 1f, false);   // v17.0 shared transition
        overlay = f;
        return col;
    }

    static void openErrorReport(final MainActivity a) {
        LinearLayout col = overlayPage(a, Tr.t("Error report"));
        LinearLayout btns = new LinearLayout(a);
        TextView cp = a.pill("Copy", true), sh = a.pill("Share", false), cl = a.pill("Clear", false);
        for (TextView b : new TextView[]{cp, sh, cl}) { b.setTextSize(Ui.TEXT_SMALL); LinearLayout.LayoutParams l = a.lp(WC, WC, 0); l.setMarginEnd(a.dp(8)); btns.addView(b, l); }
        col.addView(btns);
        ScrollView sv = new ScrollView(a);
        final TextView body = a.text("", Ui.TEXT_SMALL, SUB, false);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setPadding(0, a.dp(12), 0, a.dp(24));
        sv.addView(body);
        col.addView(sv, a.lp(MP, 0, 1));
        final Runnable fill = () -> {
            String s = AppLog.text(a);
            body.setText(s.isEmpty() ? Tr.t("No problems recorded. All good.") : "Armusic " + a.appVersion() + " • Android " + android.os.Build.VERSION.RELEASE + " • " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n\n" + s);
        };
        fill.run();
        cp.setOnClickListener(x -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Armusic error report", body.getText()));
            a.toast("Copied");
        });
        sh.setOnClickListener(x -> {
            try {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Armusic error report").putExtra(Intent.EXTRA_TEXT, body.getText().toString());
                a.startActivity(Intent.createChooser(i, Tr.t("Share error report")));
            } catch (Exception e) { a.toast("No app can share this"); }
        });
        cl.setOnClickListener(x -> a.new SBuilder(a).setMessage("Clear the error report?")
                .setPositiveButton("Clear", (d, w) -> { AppLog.clear(a); fill.run(); a.toast("Error report cleared"); })
                .setNegativeButton("Cancel", null).show());
    }

    // ================================================================ radio: song titles, heart, Heard on radio
    static TextView icyHeart(final MainActivity a) {
        TextView h = a.pill("♥ Save this song", false);
        h.setTextSize(Ui.TEXT_SMALL);
        h.setPadding(a.dp(12), a.dp(4), a.dp(12), a.dp(4));
        h.setVisibility(View.GONE);
        h.setContentDescription(Tr.t("Save the song playing on the radio"));
        h.setOnClickListener(v -> heartRadio(a));
        return h;
    }

    /** Subtitle for the mini player and Now Playing: the radio's current song when known. */
    static String sub(PlayerService.Track t, String fallback) {
        String s = Icy.now(t);
        return s != null && PlayerService.status.isEmpty() ? "♪ " + s : fallback;
    }

    static void heartRadio(final MainActivity a) {
        PlayerService.Track st = PlayerService.current();
        final String song = Icy.now(st);
        if (st == null || song == null) return;
        final String[] at = Icy.split(song);
        try {
            JSONArray h = new JSONArray(a.prefs.getString("heardRadio", "[]"));
            JSONArray nh = new JSONArray();
            JSONObject e = new JSONObject();
            e.put("s", song); e.put("a", at[0]); e.put("t", at[1]); e.put("st", st.title); e.put("at", System.currentTimeMillis());
            nh.put(e);
            for (int i = 0; i < h.length() && nh.length() < 100; i++) if (!song.equalsIgnoreCase(h.getJSONObject(i).optString("s"))) nh.put(h.get(i));
            a.prefs.edit().putString("heardRadio", nh.toString()).apply();
        } catch (Exception e) { AppLog.w(a, "heardRadio", e); }
        if (a.prefs.getBoolean("radioFull", true)) Identify.findOnline(a, at[1], at[0], 0, "From radio");   // v12
        if (!at[0].isEmpty()) {
            PlayerService.Track t = new PlayerService.Track(at[1], at[0], "radio:" + Taste.songId(at[0], at[1]), false);
            t.artist = at[0]; t.source = "Radio song";
            Taste.onlineSignal(a, t, 2);
        }
        a.new SBuilder(a).setTitle(song)
                .setMessage(Tr.t("Saved to Heard on radio") + (at[0].isEmpty() ? "" : ". " + Tr.t("Armusic will lean a little more toward ") + at[0] + "."))
                .setPositiveButton("Find full song", (d, w) -> { a.closeNowPlaying(); a.showTab(1); a.setOnlineMode(0); a.openSearch(at[0].isEmpty() ? at[1] : at[0] + " " + at[1]); })
                .setNeutralButton("Heard on radio", (d, w) -> { a.closeNowPlaying(); a.showTab(1); a.setOnlineMode(0); openHeard(a); })
                .setNegativeButton("Close", null).show();
    }

    static void openHeard(final MainActivity a) {
        LinearLayout col = a.newPage();
        col.addView(a.pageHeader("Heard on radio", "Songs you saved while listening to a station"));
        JSONArray h;
        try { h = new JSONArray(a.prefs.getString("heardRadio", "[]")); } catch (Exception e) { h = new JSONArray(); }
        if (h.length() == 0) { col.addView(a.emptyLine("Tap ♥ in Now Playing while a station shows its song, and it lands here")); return; }
        for (int i = 0; i < h.length(); i++) {
            final JSONObject e = h.optJSONObject(i);
            if (e == null) continue;
            LinearLayout r = new LinearLayout(a);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
            TextView t1 = a.text(e.optString("s"), Ui.TEXT_LEAD, TXT, true);
            t1.setMaxLines(2);
            r.addView(t1);
            r.addView(a.text("📡 " + e.optString("st") + " • " + android.text.format.DateUtils.getRelativeTimeSpanString(e.optLong("at")), Ui.TEXT_SMALL, SUB, false));
            r.setOnClickListener(x -> {
                String ar = e.optString("a"), ti = e.optString("t");
                a.openSearch(ar.isEmpty() ? ti : ar + " " + ti);
            });
            r.setOnLongClickListener(x -> {
                a.new SBuilder(a).setMessage(Tr.t("Remove from Heard on radio?"))
                        .setPositiveButton("Remove", (d, w) -> {
                            try {
                                JSONArray cur = new JSONArray(a.prefs.getString("heardRadio", "[]")), out = new JSONArray();
                                for (int k = 0; k < cur.length(); k++) if (cur.getJSONObject(k).optLong("at") != e.optLong("at")) out.put(cur.get(k));
                                a.prefs.edit().putString("heardRadio", out.toString()).apply();
                            } catch (Exception ex) { AppLog.w(a, "heardRadio remove", ex); }
                            a.popPage(); openHeard(a);
                        }).setNegativeButton("Cancel", null).show();
                return true;
            });
            col.addView(r);
        }
    }

    // ================================================================ Right now (time of day)
    /** Sound each part of the day leans to before he has taught it: [energy, brightness, tempo, pulse, calm]. */
    static final double[][] TOD_SOUND = {
            {0.50, 0.55, 0.50, 0.45, 0.50},   // morning: awake, bright
            {0.55, 0.50, 0.50, 0.45, 0.55},   // afternoon: steady focus
            {0.40, 0.40, 0.40, 0.30, 0.65},   // evening: winding down
            {0.25, 0.30, 0.30, 0.12, 0.82}};  // night: soft, still
    /** Stats.hours buckets (hour/6) that best match each part of day, for songs played before v11.0. */
    static final int[] TOD_FROM_STATS = {1, 2, 3, 0};

    static double share(JSONObject tod, JSONObject hours, String uri, int b) {
        double s = Learn.todShare(tod, uri, b);
        if (s >= 0) return s;
        return Taste.hourShare(hours, uri, TOD_FROM_STATS[b]);
    }

    /** The sound he plays at part [b], learned from what he played then, blended with the default above until there is enough. */
    static double[] todTarget(Context c, List<PlayerService.Track> lib, int b) {
        JSONObject tod = Learn.obj(c, "tod"), hours = Stats.obj(c, "hours"), counts = Stats.obj(c, "counts");
        double[] sum = new double[5]; double wt = 0; int n = 0;
        for (PlayerService.Track t : lib) {
            if (t.uri == null) continue;
            int plays = counts.optInt(t.uri);
            if (plays == 0) continue;
            double sh = share(tod, hours, t.uri, b);
            if (sh <= 0) continue;
            double[] v = Sound.get(c, t.uri);
            if (v == null) continue;
            double w = sh * Math.sqrt(plays);
            for (int i = 0; i < 5; i++) sum[i] += v[i] * w;
            wt += w; n++;
        }
        double[] out = TOD_SOUND[b].clone();
        if (wt > 0) {
            double k = Math.min(1, n / 15.0);
            for (int i = 0; i < 5; i++) out[i] = out[i] * (1 - k) + (sum[i] / wt) * k;
        }
        return out;
    }

    static List<PlayerService.Track> rightNowMix(Context c, Taste.Model m, List<PlayerService.Track> lib, int b, long seed) {
        JSONObject tod = Learn.obj(c, "tod"), hours = Stats.obj(c, "hours"), counts = Stats.obj(c, "counts"), skips = Stats.obj(c, "skips");
        double[] tgt = todTarget(c, lib, b);
        java.util.Random r = new java.util.Random(seed);
        final Map<PlayerService.Track, Double> sc = new HashMap<>();
        List<PlayerService.Track> cand = new ArrayList<>();
        String part = Tr.t(Learn.TOD[b]).toLowerCase(java.util.Locale.ROOT);
        for (PlayerService.Track t : lib) {
            if (t.live || t.uri == null) continue;
            if (skips.optInt(t.uri) >= 3 && counts.optInt(t.uri) < 3) continue;
            double own = m.song.containsKey(t.uri) ? m.song.get(t.uri) : 1;
            if (own < -1) continue;
            double sh = share(tod, hours, t.uri, b);
            if (sh >= 0 && sh < 0.08 && counts.optInt(t.uri) >= 4) continue;   // a song he never plays at this time
            double[] v = Sound.get(c, t.uri);
            double fit = v == null ? 0.25 : Sound.sim(tgt, v);
            double pTime = sh < 0 ? 0 : sh * 3, pSound = fit * 4, pOwn = Math.min(8, Math.max(0, own)) / 8 * 2;
            double s = pTime + pSound + pOwn + r.nextDouble() * 0.8;
            if (pSound < 0.6 && pTime < 0.6 && v != null) continue;   // neither the hour nor the sound fits
            sc.put(t, s);
            cand.add(t);
            String why;
            if (pTime >= pSound && pTime >= pOwn) why = "You often play it in the " + part;
            else if (pSound >= pOwn) why = "Its sound fits your " + part + ": " + Sound.describe(v);
            else why = "One of your favorites";
            Taste.why.put(t.uri, why);
        }
        Collections.sort(cand, (x, y) -> Double.compare(sc.get(y), sc.get(x)));
        List<PlayerService.Track> out = new ArrayList<>();
        Map<String, Integer> per = new HashMap<>();
        for (PlayerService.Track t : cand) {
            if (out.size() >= 40) break;
            String k = Taste.key(t.artist);
            int n = per.containsKey(k) ? per.get(k) : 0;
            if (!Taste.junkArtist(t.artist) && n >= 3) continue;
            per.put(k, n + 1);
            out.add(t);
        }
        // a light shuffle inside groups of 5 keeps the best fits near the top but not always in the same order
        for (int i = 0; i + 1 < out.size(); i += 5) Collections.shuffle(out.subList(i, Math.min(out.size(), i + 5)), r);
        return out;
    }

    /** online = the Online tile: the same mix plus a few full-length online songs in his sound for this time. */
    static void openRightNow(final MainActivity a, final boolean online) {
        final int b = Learn.tod(System.currentTimeMillis());
        a.withTaste(null, 20, m -> {
            final List<PlayerService.Track> lib = a.tasteLib();
            final long seed = Long.parseLong(Stats.day(System.currentTimeMillis())) * 10 + b;
            if (!online) {
                AppExecutors.bg().execute(() -> {
                    final List<PlayerService.Track> out = Taste.allowed(a, rightNowMix(a, m, lib, b, seed));
                    a.ui.post(() -> {
                        if (out.isEmpty()) { a.toast("Nothing here yet"); return; }
                        MainActivity.Album al = new MainActivity.Album();
                        al.name = Tr.t("Right now") + " • " + Tr.t(Learn.TOD[b]) + " • " + out.size();
                        al.key = "smart:21";
                        al.tracks.addAll(out);
                        a.openDetail(al);
                    });
                });
                return;
            }
            final LinearLayout col = a.newPage();
            col.addView(a.pageHeader("Right now", Tr.t(Learn.TOD[b]) + " • " + Tr.t("picked for this time of day")));
            final LinearLayout host = new LinearLayout(a);
            host.setOrientation(LinearLayout.VERTICAL);
            col.addView(host);
            a.loadingLine(host);
            a.net.execute(() -> {
                List<PlayerService.Track> local = Taste.allowed(a, rightNowMix(a, m, lib, b, seed));
                List<PlayerService.Track> on = new ArrayList<>();
                try {
                    JSONObject cache = Taste.cache(a), skips = Stats.obj(a, "skips");
                    List<String> tags = Taste.topTags(Taste.hourProfile(a, cache, lib, TOD_FROM_STATS[b]), 2);
                    if (tags.isEmpty()) tags = Taste.topTags(Taste.profile(cache, m, lib), 2);
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (String tg : tags) {
                        for (PlayerService.Track t : a.audiusTracks("https://api.audius.co/v1/tracks/search?query=" + MainActivity.enc(tg) + "&limit=25&app_name=Armusic")) {
                            if (on.size() >= 10) break;
                            if (t.duration < 90000 || Taste.junkTrack(t) || skips.optInt(t.uri) >= 3 || !seen.add(Taste.songId(t.artist, t.title))) continue;
                            t.desc = "Right now • " + tg;
                            on.add(t);
                        }
                    }
                    on = Taste.allowed(a, on);
                    on = SoundRank.rerank(a, on, todTarget(a, lib, b), false);
                } catch (Exception e) { AppLog.w(a, "Right now online", e); }
                final List<PlayerService.Track> out = new ArrayList<>();
                int i = 0, j = 0;
                while ((i < local.size() && i < 25) || j < on.size()) {
                    if (i < local.size() && i < 25) out.add(local.get(i++));
                    if (i < local.size() && i < 25) out.add(local.get(i++));
                    if (j < on.size()) out.add(on.get(j++));
                }
                a.ui.post(() -> {
                    host.removeAllViews();
                    if (out.isEmpty()) { host.addView(a.emptyLine("Nothing here yet")); return; }
                    a.actionRow(host, out, false);
                    a.addTracks(host, out, out.size(), true);
                });
            });
        });
    }

    // ================================================================ more ambient radio (Radio Browser)
    static final String[] RB_TAGS = {"ambient", "drone", "space", "meditation", "chillout"};

    static double rbScore(JSONObject o, JSONObject counts) {
        String g = (o.optString("tags") + " " + o.optString("name")).toLowerCase(java.util.Locale.ROOT);
        double sc = 0;
        for (String k : MainActivity.SOMA_LIKE) if (g.contains(k)) sc += k.equals("ambient") || k.equals("drone") || k.equals("space") ? 3 : 1;
        if (g.contains("news") || g.contains("talk") || g.contains("spoken") || g.contains("metal") || g.contains("christmas") || g.contains("relig") || g.contains("quran")) sc -= 6;
        sc += Math.sqrt(counts.optInt(o.optString("url_resolved", o.optString("url")))) * 2;
        sc += Math.log10(1 + o.optDouble("votes", 0)) * 0.3;
        return sc;
    }

    static void moreAmbient(final MainActivity a, final LinearLayout host, final java.util.Set<String> somaUrls) {
        a.sectionTitle(host, "More ambient stations");
        final TextView note = a.text("Radio Browser • ambient, drone, space, meditation and chillout", Ui.TEXT_SMALL, SUB, false);
        note.setPadding(a.dp(16), 0, a.dp(16), a.dp(6));
        host.addView(note);
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        host.addView(box);
        a.loadingLine(box);
        a.net.execute(() -> {
            JSONObject counts = Stats.obj(a, "counts");
            Map<String, JSONObject> byUrl = new java.util.LinkedHashMap<>();
            java.util.Set<String> names = new java.util.HashSet<>();
            for (String tag : RB_TAGS) {
                try {
                    JSONArray arr = new JSONArray(MainActivity.get("https://de1.api.radio-browser.info/json/stations/bytag/" + MainActivity.enc(tag)
                            + "?limit=40&hidebroken=true&order=votes&reverse=true"));
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        String u = o.optString("url_resolved", o.optString("url"));
                        if (u.isEmpty() || somaUrls.contains(u) || u.contains("somafm.com")) continue;
                        String nk = Taste.norm(o.optString("name"));
                        if (byUrl.containsKey(u) || (!nk.isEmpty() && !names.add(nk))) continue;
                        byUrl.put(u, o);
                    }
                } catch (Exception e) { AppLog.w(a, "Radio Browser " + tag, e); }
            }
            final List<JSONObject> l = new ArrayList<>(byUrl.values());
            final Map<JSONObject, Double> sc = new HashMap<>();
            for (JSONObject o : l) sc.put(o, rbScore(o, counts));
            Collections.sort(l, (x, y) -> Double.compare(sc.get(y), sc.get(x)));
            final List<PlayerService.Track> q = new ArrayList<>();
            for (JSONObject o : l) {
                if (q.size() >= 40) break;
                String tags = o.optString("tags").replace(",", " • ");
                if (tags.length() > 40) tags = tags.substring(0, 40) + "…";
                String country = o.optString("countrycode");
                PlayerService.Track t = new PlayerService.Track(o.optString("name").trim(), "LIVE" + (tags.isEmpty() ? "" : " • " + tags) + (country.isEmpty() ? "" : " • " + country),
                        o.optString("url_resolved", o.optString("url")), true);
                String fav = o.optString("favicon");
                t.art = fav.startsWith("http") ? fav : null;
                t.artist = o.optString("country"); t.source = "Radio";
                q.add(t);
            }
            a.ui.post(() -> {
                box.removeAllViews();
                if (q.isEmpty()) { box.addView(a.emptyLine("Couldn't reach Radio Browser right now")); return; }
                for (int i = 0; i < q.size(); i++) box.addView(a.trackRow(q, i, true, false));
            });
        });
    }

    // ================================================================ sleep timer options
    static void sleepOptions(final MainActivity a) {
        final boolean[] on = {a.prefs.getBoolean("sleepMove", false)};
        a.new SBuilder(a).setTitle("Sleep timer")
                .setMultiChoiceItems(new String[]{Tr.t("Keep playing while I'm moving")}, on, (d, w, c) -> on[0] = c)
                .setMessage(null)
                .setPositiveButton("Save", (d, w) -> {
                    a.prefs.edit().putBoolean("sleepMove", on[0]).apply();
                    a.toast(on[0] ? "When the timer ends, music keeps going 10 more minutes while your phone moves, and fades after 2 still minutes" : "Sleep timer fades out on time");
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ================================================================ equalizer: reverb
    static View reverbRow(final MainActivity a, final PlayerService s) {
        LinearLayout c = a.card();
        c.addView(a.text("Reverb", Ui.TEXT_SUBTITLE, TXT, true));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setPadding(0, a.dp(12), 0, 0);
        final int cur = AudioFx.reverbPref(a);
        final List<TextView> ps = new ArrayList<>();
        for (int i = 0; i < AudioFx.REVERBS.length; i++) {
            final int k = i;
            TextView p = a.pill(AudioFx.REVERBS[i], i == cur);
            p.setTextSize(Ui.TEXT_SMALL);
            LinearLayout.LayoutParams l = a.lp(WC, WC, 0); l.setMarginEnd(a.dp(8));
            row.addView(p, l);
            ps.add(p);
            p.setOnClickListener(x -> { s.setReverb(k); for (int j = 0; j < ps.size(); j++) a.setPill(ps.get(j), j == k); });
        }
        hs.addView(row);
        c.addView(hs);
        TextView n = a.text("Adds a room or hall around the music. Works best with headphones", Ui.TEXT_SMALL, SUB, false);
        n.setPadding(0, a.dp(6), 0, 0);
        c.addView(n);
        return c;
    }

    // ================================================================ Identify: full song found online
    static PlayerService.Track identMatch(MainActivity a, String title, String artist) {
        try {
            JSONArray h = new JSONArray(a.prefs.getString("identHist", "[]"));
            for (int i = 0; i < h.length(); i++) {
                JSONObject e = h.getJSONObject(i);
                if (!e.has("match") || !title.equals(e.optString("title")) || !artist.equals(e.optString("artist"))) continue;
                JSONArray one = new JSONArray(); one.put(e.getJSONObject("match"));
                List<PlayerService.Track> l = PlayerService.tracksFromJson(one.toString());
                return l.isEmpty() ? null : l.get(0);
            }
        } catch (Exception e) { AppLog.w(a, "identMatch", e); }
        return null;
    }

    // ================================================================ sound re-ranking glue
    /** Re-ranks an online list by sound in the background and hands back the new order (on the UI thread) only if it changed. */
    static void rerankLater(final MainActivity a, final List<PlayerService.Track> list, final Taste.Model m0, final java.util.function.Consumer<List<PlayerService.Track>> done) {
        final List<PlayerService.Track> snap = new ArrayList<>(list);
        final List<PlayerService.Track> lib = a.tasteLib();
        final List<PlayerService.Track> fv = new ArrayList<>(a.lib.favs);
        Thread th = AppExecutors.newThread(() -> {
            try {
                Taste.Model m = m0 != null ? m0 : Taste.build(a, lib, fv);
                double[] his = SoundRank.his(a, m);
                if (his == null) return;
                List<PlayerService.Track> out = SoundRank.rerank(a, snap, his, true);
                if (out.equals(snap)) return;
                a.ui.post(() -> { if (!a.isFinishing() && !a.isDestroyed()) done.accept(out); });
            } catch (Throwable e) { AppLog.w(a, "rerankLater", e); }
        }, "armusic-soundrank");
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    // ================================================================ accessibility
    /** A spoken name for an icon-only button, by its picture. */
    static String desc(int res) {
        if (res == R.drawable.ic_play) return "Play";
        if (res == R.drawable.ic_pause) return "Pause";
        if (res == R.drawable.ic_next) return "Next";
        if (res == R.drawable.ic_prev) return "Previous";
        if (res == R.drawable.ic_heart || res == R.drawable.ic_heart_outline) return "Favorite";
        if (res == R.drawable.ic_more) return "More options";
        if (res == R.drawable.ic_close) return "Close";
        if (res == R.drawable.ic_mic) return "Identify a song";
        if (res == R.drawable.ic_back) return "Back";
        if (res == R.drawable.ic_settings) return "Settings";
        if (res == R.drawable.ic_download) return "Download";
        if (res == R.drawable.ic_delete) return "Delete";
        if (res == R.drawable.ic_eq) return "Equalizer";
        if (res == R.drawable.ic_edit) return "Edit";
        if (res == R.drawable.ic_queue) return "Queue";
        if (res == R.drawable.ic_playlist_add) return "Add to playlist";
        if (res == R.drawable.ic_check) return "Selected";
        if (res == R.drawable.ic_search) return "Search";
        if (res == R.drawable.ic_shuffle) return "Shuffle";
        if (res == R.drawable.ic_repeat || res == R.drawable.ic_repeat_one) return "Repeat";
        if (res == R.drawable.ic_share) return "Share";
        if (res == R.drawable.ic_sort) return "Sort";
        if (res == R.drawable.ic_timer) return "Timer";
        if (res == R.drawable.ic_stats) return "Stats";
        if (res == R.drawable.ic_up) return "Move up";
        if (res == R.drawable.ic_dn || res == R.drawable.ic_down) return "Move down";
        if (res == R.drawable.ic_info) return "Info";
        // v18.3: the rest of the icon set, so no icon the app draws is ever silent under TalkBack
        if (res == R.drawable.ic_album) return "Album";
        if (res == R.drawable.ic_person) return "Artist";
        if (res == R.drawable.ic_library) return "Library";
        if (res == R.drawable.ic_globe) return "Online";
        if (res == R.drawable.ic_note) return "Lyrics";
        if (res == R.drawable.ic_image) return "Artwork";
        if (res == R.drawable.ic_podcast) return "Podcasts";
        if (res == R.drawable.ic_bell) return "Ringtone";
        return null;
    }
}
