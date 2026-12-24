package com.arman.musicplayer;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Drive mode dialog.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class DriveMode {
    final MainActivity ma; final UiKit kit;

    DriveMode(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // v16.8: kept so a rotation can make the big controls fit a short landscape screen
    LinearLayout dCol, dCtr;
    ImageView dPrev, dNext;

    void openDriveMode() {
        ma.drive = new android.app.Dialog(ma, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setBackgroundColor(0xFF000000);
        c.setPadding(kit.dp(24), kit.dp(24), kit.dp(24), kit.dp(24));
        TextView close = kit.text("✕  Exit driving mode", Ui.TEXT_SUBTITLE, MainActivity.SUB, true);
        close.setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(12));
        close.setOnClickListener(v -> ma.drive.dismiss());
        c.addView(close);
        ma.drvTitle = kit.text("", 34, Color.WHITE, true);
        ma.drvTitle.setGravity(Gravity.CENTER); ma.drvTitle.setMaxLines(2); ma.drvTitle.setEllipsize(TextUtils.TruncateAt.END);
        ma.drvTitle.setPadding(0, kit.dp(30), 0, kit.dp(8));
        c.addView(ma.drvTitle, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        ma.drvSub = kit.text("", Ui.TEXT_TITLE, MainActivity.SUB, false);
        ma.drvSub.setGravity(Gravity.CENTER); ma.drvSub.setSingleLine(true); ma.drvSub.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(ma.drvSub, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        LinearLayout ctr = new LinearLayout(ma);
        ctr.setGravity(Gravity.CENTER);
        ctr.setPadding(0, kit.dp(40), 0, kit.dp(40));
        ImageView prev = kit.icon(R.drawable.ic_prev, 110, Color.WHITE);
        ma.drvPlay = kit.icon(R.drawable.ic_play, 150, MainActivity.ON_ACC);
        ImageView next = kit.icon(R.drawable.ic_next, 110, Color.WHITE);
        prev.setPadding(kit.dp(20), kit.dp(20), kit.dp(20), kit.dp(20));
        next.setPadding(kit.dp(20), kit.dp(20), kit.dp(20), kit.dp(20));
        ma.drvPlay.setPadding(kit.dp(34), kit.dp(34), kit.dp(34), kit.dp(34));
        ma.drvPlay.setBackground(kit.gradient(75));
        for (View b : new View[]{prev, ma.drvPlay, next}) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) b.getLayoutParams();
            p.setMargins(kit.dp(10), 0, kit.dp(10), 0);
            ctr.addView(b, p);
        }
        c.addView(ctr);
        // v6.7: progress bar instead of the hint: how much has played and how much is left
        ma.drvTrack = new FrameLayout(ma);
        ma.drvTrack.setBackground(kit.round(0xFF2A2A30, Ui.PILL));
        ma.drvFill = new View(ma);
        ma.drvFill.setBackground(kit.gradient(Ui.PILL));
        ma.drvTrack.addView(ma.drvFill, new FrameLayout.LayoutParams(0, MainActivity.MP));
        LinearLayout.LayoutParams tl = kit.lp(MainActivity.MP, kit.dp(12), 0); tl.setMargins(kit.dp(8), 0, kit.dp(8), 0);
        c.addView(ma.drvTrack, tl);
        LinearLayout times = new LinearLayout(ma);
        times.setPadding(kit.dp(8), kit.dp(10), kit.dp(8), 0);
        ma.drvCur = kit.text("0:00", Ui.TEXT_TITLE, Color.WHITE, true);
        ma.drvLeft = kit.text("-0:00", Ui.TEXT_TITLE, MainActivity.SUB, true);
        ma.drvLeft.setGravity(Gravity.END);
        times.addView(ma.drvCur, kit.lp(0, MainActivity.WC, 1));
        times.addView(ma.drvLeft, kit.lp(0, MainActivity.WC, 1));
        c.addView(times, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        prev.setOnClickListener(v -> { if (PlayerService.current() != null) { Touch.tick(v); PlayerService.send(ma, PlayerService.A_PREV); } });
        next.setOnClickListener(v -> { if (PlayerService.current() != null) { Touch.tick(v); PlayerService.send(ma, PlayerService.A_NEXT); } });
        ma.drvPlay.setOnClickListener(v -> { Touch.tick(v); ma.miniPlayer.togglePlay(); });
        dCol = c; dCtr = ctr; dPrev = prev; dNext = next;
        android.widget.ScrollView dsv = new android.widget.ScrollView(ma);   // v16.8: scrolls instead of clipping when sideways
        dsv.setFillViewport(true);
        dsv.setVerticalScrollBarEnabled(false);
        dsv.setBackgroundColor(0xFF000000);
        dsv.addView(c, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.WC));
        ma.drive.setContentView(dsv);
        Edge.fitDialog(dsv);   // v17.6: Android 15+ keeps the controls off the navigation bar (the black stays edge to edge)
        if (ma.drive.getWindow() != null) { ma.drive.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); ma.settingsScreen.applyBrightness(ma.drive.getWindow()); }
        // v17.0: the whole screen black (cutout, status and navigation bar areas too); the app's own bars come back as they were
        final Edge.Bars appBars = Edge.save(ma.getWindow());
        Edge.black(ma.drive.getWindow(), true);
        Edge.black(ma.getWindow(), false);
        ma.drive.setOnDismissListener(d -> { Edge.restore(ma.getWindow(), appBars); ma.drive = null; dCol = null; dCtr = null; dPrev = null; dNext = null; Rotation.applyOrientation(ma); });
        ma.drive.show();
        if (ma.drive.getWindow() != null) Touch.watch(ma.drive.getWindow().getDecorView());   // v16.9
        Rotation.applyOrientation(ma);   // v16.8: Drive mode may rotate even with "Portrait only"
        relayout();
        if (ma.drive.getWindow() != null) Tr.tree(ma.drive.getWindow().getDecorView());
        updateDrive();
    }

    /** v16.8: smaller buttons and gaps on a short landscape screen; the portrait sizes otherwise. */
    void relayout() {
        if (ma.drive == null || dCol == null) return;
        boolean compact = Rotation.compact(ma);
        dCol.setPadding(kit.dp(24), kit.dp(compact ? 8 : 24), kit.dp(24), kit.dp(compact ? 8 : 24));
        dCtr.setPadding(0, kit.dp(compact ? 12 : 40), 0, kit.dp(compact ? 12 : 40));
        if (ma.drvTitle != null) ma.drvTitle.setPadding(0, kit.dp(compact ? 6 : 30), 0, kit.dp(compact ? 4 : 8));
        size(dPrev, compact ? 84 : 110, compact ? 16 : 20);
        size(dNext, compact ? 84 : 110, compact ? 16 : 20);
        size(ma.drvPlay, compact ? 112 : 150, compact ? 26 : 34);
        if (ma.drvPlay != null) ma.drvPlay.setBackground(kit.gradient(compact ? 56 : 75));
        if (ma.drvTrack != null) ma.drvTrack.post(this::tickDrive);   // the progress fill is a width in px
    }

    void size(View v, int dp, int padDp) {
        if (v == null) return;
        ViewGroup.LayoutParams p = v.getLayoutParams();
        int px = kit.dp(dp);
        if (p != null && (p.width != px || p.height != px)) { p.width = px; p.height = px; v.setLayoutParams(p); }
        int pad = kit.dp(padDp);
        v.setPadding(pad, pad, pad, pad);
    }

    void updateDrive() {
        if (ma.drive == null) return;
        PlayerService.Track t = PlayerService.current();
        PlayerService s = PlayerService.inst;
        ma.drvTitle.setText(t == null ? "Nothing playing" : t.title);
        ma.drvSub.setText(t == null ? "" : TextUtils.isEmpty(t.artist) ? t.subtitle : t.artist);
        Touch.setPlayIcon(ma.drvPlay, s != null && s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);   // v16.9 morph
        ma.drvPlay.setContentDescription(Tr.t(s != null && s.isPlaying() ? "Pause" : "Play"));
        tickDrive();
    }

    void tickDrive() {
        if (ma.drive == null || ma.drvTrack == null) return;
        PlayerService s = PlayerService.inst;
        PlayerService.Track t = PlayerService.current();
        boolean live = t != null && t.live;
        int d = s == null || live ? 0 : s.duration(), p = s == null || live ? 0 : s.position();
        float f = d > 0 ? Math.min(1f, p / (float) d) : 0;
        ViewGroup.LayoutParams l = ma.drvFill.getLayoutParams();
        l.width = (int) (ma.drvTrack.getWidth() * f);
        ma.drvFill.setLayoutParams(l);
        ma.drvCur.setText(live ? "LIVE" : MainActivity.fmt(p));
        ma.drvLeft.setText(live || d <= 0 ? "" : "-" + MainActivity.fmt(Math.max(0, d - p)));
    }
}
