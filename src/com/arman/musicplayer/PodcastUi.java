package com.arman.musicplayer;

import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** v24.2: chapters list and per-podcast settings dialogs. */
final class PodcastUi {
    final MainActivity ma; final UiKit kit;
    PodcastUi(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    /** Chapters of [t]; tap one to jump there. */
    void chapters(final PlayerService.Track t) {
        if (t == null) return;
        AppExecutors.io().execute(() -> {
            final List<Chapters.Ch> l = Chapters.load(t);
            kit.ui.post(() -> {
                if (ma.isFinishing()) return;
                if (l.size() < 2) { ma.toast("This episode has no chapters"); return; }
                boolean playingThis = PlayerService.current() == t || (PlayerService.current() != null && t.uri != null && t.uri.equals(PlayerService.current().uri));
                long pos = playingThis && PlayerService.inst != null ? PlayerService.inst.position() : -1;
                int cur = pos >= 0 ? Chapters.indexAt(l, pos) : -1;
                String[] items = new String[l.size()];
                for (int i = 0; i < l.size(); i++) items[i] = (i == cur ? "▶ " : "") + Chapters.clock(l.get(i).ms) + "   " + l.get(i).title;
                ma.new SBuilder(ma).setTitle(Tr.t("Chapters"))
                        .setItems(items, (d, w) -> jump(t, l.get(w).ms))
                        .setNegativeButton(Tr.t("Close"), null).show();
            });
        });
    }

    void jump(PlayerService.Track t, long ms) {
        PlayerService s = PlayerService.inst;
        PlayerService.Track c = PlayerService.current();
        if (s != null && c != null && t.uri != null && t.uri.equals(c.uri)) {
            s.seekTo((int) ms);
            if (!s.isPlaying()) PlayerService.direct(ma, PlayerService.A_TOGGLE);
        } else {
            List<PlayerService.Track> q = new ArrayList<>(); q.add(t);
            PlayerService.playQueue(ma, q, 0);
            PlayerService.PS.setResumePos((int) ms);
        }
    }

    /** Next (+1) or previous (-1) chapter of what's playing. False when it has no chapters yet. */
    boolean step(int dir) {
        PlayerService s = PlayerService.inst; PlayerService.Track t = PlayerService.current();
        if (s == null || t == null) return false;
        if (t.chapIn == null && t.chapUrl != null) {   // chapters file not read yet: read it, then step
            AppExecutors.io().execute(() -> { Chapters.load(t); kit.ui.post(() -> { if (t.chapIn != null) step(dir); else ma.toast("This episode has no chapters"); }); });
            return true;
        }
        if (t.chapIn == null) return false;
        List<Chapters.Ch> l = Chapters.decode(t.chapIn);
        if (l.size() < 2) return false;
        int i = Chapters.indexAt(l, s.position());
        if (dir < 0 && i >= 0 && s.position() - l.get(i).ms > 3000) { s.seekTo((int) l.get(i).ms); }
        else {
            int j = Math.max(0, Math.min(l.size() - 1, i + dir));
            s.seekTo((int) l.get(j).ms);
            ma.toast(l.get(j).title);
        }
        return true;
    }

    /** Speed, skip intro and skip outro for one show. */
    void settings(final String show) {
        final String k = PodSettings.key(show);
        if (k == null) return;
        final float[] sp = {PodSettings.speed(ma, k)};
        final int[] in = {PodSettings.introSec(ma, k)}, out = {PodSettings.outroSec(ma, k)};
        LinearLayout col = new LinearLayout(ma);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), kit.dp(4));
        String[] spL = new String[PodSettings.SPEEDS.length];
        for (int i = 0; i < spL.length; i++) spL[i] = PodSettings.SPEEDS[i] == 0 ? Tr.t("Normal") : num(PodSettings.SPEEDS[i]) + "x";
        int spSel = 0; for (int i = 0; i < PodSettings.SPEEDS.length; i++) if (Math.abs(PodSettings.SPEEDS[i] - sp[0]) < 0.01f) spSel = i;
        row(col, Tr.t("Speed for this podcast"), spL, spSel, i -> sp[0] = PodSettings.SPEEDS[i]);
        row(col, Tr.t("Skip intro"), secs(PodSettings.INTROS), idx(PodSettings.INTROS, in[0]), i -> in[0] = PodSettings.INTROS[i]);
        row(col, Tr.t("Skip outro"), secs(PodSettings.OUTROS), idx(PodSettings.OUTROS, out[0]), i -> out[0] = PodSettings.OUTROS[i]);
        TextView n = kit.text(Tr.t("Skipping applies when an episode starts from the beginning, and moves on to the next episode at the outro."), Ui.TEXT_SMALL, MainActivity.SUB, false);
        n.setPadding(0, kit.dp(10), 0, 0);
        col.addView(n);
        ma.new SBuilder(ma).setTitle(show).setView(col)
                .setPositiveButton(Tr.t("Save"), (d, w) -> {
                    PodSettings.set(ma, k, sp[0], in[0], out[0]);
                    PlayerService s = PlayerService.inst; PlayerService.Track c = PlayerService.current();
                    if (s != null && k.equals(PodSettings.key(c))) s.podSpeedNow();
                    ma.toast("Saved");
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }

    interface Pick { void on(int i); }

    private void row(LinearLayout col, String title, String[] labels, int sel, Pick pick) {
        col.addView(kit.text(title, Ui.TEXT_BODY, MainActivity.TXT, true));
        HorizontalScrollView hs = new HorizontalScrollView(ma); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(ma); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, kit.dp(6), 0, kit.dp(12));
        final List<TextView> ps = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int ii = i;
            TextView p = kit.pill(labels[i], i == sel);
            LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(6));
            r.addView(p, l); ps.add(p);
            p.setOnClickListener(x -> { for (int j = 0; j < ps.size(); j++) kit.setPill(ps.get(j), j == ii); pick.on(ii); });
        }
        hs.addView(r); col.addView(hs);
    }

    static int idx(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }
    static String num(float f) { String s = f == (int) f ? String.valueOf((int) f) : String.valueOf(f); return Tr.on ? Tr.faDigits(s) : s; }
    static String[] secs(int[] a) {
        String[] r = new String[a.length];
        for (int i = 0; i < a.length; i++) {
            if (a[i] == 0) { r[i] = Tr.t("Off"); continue; }
            String n = Tr.on ? Tr.faDigits(String.valueOf(a[i])) : String.valueOf(a[i]);
            r[i] = Tr.on ? n + " ثانیه" : n + " s";
        }
        return r;
    }
}
