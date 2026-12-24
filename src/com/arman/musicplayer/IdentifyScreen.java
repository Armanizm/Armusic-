package com.arman.musicplayer;

import android.Manifest;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Song identification (AudD / local), results and history.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class IdentifyScreen {
    final MainActivity ma; final UiKit kit;

    IdentifyScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    String auddKey() { return ma.getSharedPreferences("keys", MainActivity.MODE_PRIVATE).getString("audd", ""); }

    void openIdentify() {
        LinearLayout col = ma.pageKit.newPage();
        col.addView(ma.pageKit.pageHeader("Identify a song", "Hold the phone near the music"));
        LinearLayout c = new LinearLayout(ma);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, kit.dp(20), 0, kit.dp(8));
        // v10.1: the button pulses inside its own frame, with rings rippling out, so nothing leaves the box
        FrameLayout idFrame = new FrameLayout(ma);
        idFrame.setClipChildren(false);
        ma.idRings = new View[2];
        for (int k = 0; k < 2; k++) {
            View rg = new View(ma);
            GradientDrawable rd = new GradientDrawable();
            rd.setShape(GradientDrawable.OVAL);
            rd.setStroke(kit.dp(2), k == 0 ? MainActivity.ACCENT : MainActivity.ACCENT2);
            rd.setColor(((k == 0 ? MainActivity.ACCENT : MainActivity.ACCENT2) & 0xFFFFFF) | 0x1A000000);
            rg.setBackground(rd);
            rg.setAlpha(0f);
            ma.idRings[k] = rg;
            idFrame.addView(rg, new FrameLayout.LayoutParams(kit.dp(140), kit.dp(140), Gravity.CENTER));
        }
        ma.idButton = kit.text("🎙", 44, MainActivity.ON_ACC, true);
        ma.idButton.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{MainActivity.ACCENT, MainActivity.ACCENT2});
        g.setShape(GradientDrawable.OVAL);
        ma.idButton.setBackground(g);
        ma.idButton.setElevation(kit.dp(6));
        idFrame.addView(ma.idButton, new FrameLayout.LayoutParams(kit.dp(140), kit.dp(140), Gravity.CENTER));
        c.addView(idFrame, kit.lp(kit.dp(220), kit.dp(220), 0));
        ma.idStatus = kit.text("Tap to listen", Ui.TEXT_LEAD, MainActivity.SUB, true);
        ma.idStatus.setGravity(Gravity.CENTER);
        ma.idStatus.setPadding(kit.dp(20), kit.dp(14), kit.dp(20), 0);
        c.addView(ma.idStatus, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        ma.idButton.setOnClickListener(x -> {
            if (ma.idBusy) { stopListening(); return; }   // v28.0: a second tap stops listening or searching
            if (!ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) { ma.askMic(7); return; }
            startListening();
        });
        TextView fl = kit.pill(IdFloatService.want(ma) ? "Floating mic: on" : "Floating mic over other apps", IdFloatService.want(ma));
        LinearLayout.LayoutParams fll = kit.lp(MainActivity.WC, MainActivity.WC, 0); fll.setMargins(0, kit.dp(12), 0, 0);
        c.addView(fl, fll);
        fl.setOnClickListener(x -> toggleFloatId());
        col.addView(c);
        ma.idResult = new LinearLayout(ma);
        ma.idResult.setOrientation(LinearLayout.VERTICAL);
        col.addView(ma.idResult);
        int unk = 0;
        for (PlayerService.Track t : ma.smartMixes.tasteLib()) if (needsName(t)) unk++;
        if (unk > 0) {
            ma.pageKit.sectionTitle(col, "Songs on your phone without a name");
            final LinearLayout uh = new LinearLayout(ma);
            uh.setOrientation(LinearLayout.VERTICAL);
            TextView go = kit.pill(Tr.t("Name them") + " (" + unk + ")", true);
            LinearLayout.LayoutParams gl = kit.lp(MainActivity.WC, MainActivity.WC, 0); gl.setMargins(kit.dp(16), kit.dp(4), kit.dp(16), kit.dp(6));
            uh.addView(go, gl);
            go.setOnClickListener(x -> nameUnknownSongs(uh));
            col.addView(uh);
        }
        ma.idHistory = new LinearLayout(ma);
        ma.idHistory.setOrientation(LinearLayout.VERTICAL);
        col.addView(ma.idHistory);
        renderIdHistory();
    }

    void toggleFloatId() {
        boolean on = !IdFloatService.want(ma);
        ma.prefs.edit().putBoolean("floatIdentify", on).apply();
        if (on && !FloatService.canDraw(ma)) {
            ma.pendingOverlay = true;
            ma.toast("Allow Armusic to display over other apps, then come back");
            try { ma.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ma.getPackageName()))); }
            catch (Exception e) { ma.toast("Couldn't open that setting"); }
        } else if (on && !ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO)) ma.askMic(8);
        IdFloatService.sync(ma);
        if (on) ma.toast("Tap the mic bubble over any app to name the song. Long-press it to hide");
        if (ma.pages.size() > 0) { ma.pageKit.popPage(); openIdentify(); }
    }

    /** v28.0: which listen is current; a stopped one's late result is dropped. */
    int idTok;

    void stopListening() {
        if (!ma.idBusy) return;
        Identify.cancel();
        idTok++;
        ma.idBusy = false;
        idPulse(false);
        if (ma.idButton != null) { ma.idButton.animate().cancel(); ma.idButton.setScaleX(1f); ma.idButton.setScaleY(1f); }
        if (ma.idStatus != null) ma.idStatus.setText(Tr.t("Stopped. Tap to listen again"));
    }

    void idPulse(boolean on) {
        if (ma.idRings == null) return;
        for (int k = 0; k < ma.idRings.length; k++) {
            final View r = ma.idRings[k];
            r.animate().cancel();
            if (!on) { r.setAlpha(0f); r.setScaleX(1f); r.setScaleY(1f); continue; }
            final Runnable[] loop = new Runnable[1];
            loop[0] = () -> {
                if (!ma.idBusy) { r.setAlpha(0f); return; }
                r.setScaleX(1f); r.setScaleY(1f); r.setAlpha(0.85f);
                r.animate().scaleX(1.5f).scaleY(1.5f).alpha(0f).setDuration(1300).withEndAction(loop[0]).start();
            };
            kit.ui.postDelayed(loop[0], k * 650L);
        }
    }

    void startListening() {
        if (ma.idBusy || ma.idStatus == null) return;
        ma.idBusy = true;
        ma.idStatus.setText(Tr.t("Listening… tap to stop"));
        final int tok = ++idTok;
        ma.idResult.removeAllViews();
        idPulse(true);
        final android.animation.ObjectAnimator sx = android.animation.ObjectAnimator.ofFloat(ma.idButton, "scaleX", 0.96f, 1.06f);
        final android.animation.ObjectAnimator sy = android.animation.ObjectAnimator.ofFloat(ma.idButton, "scaleY", 0.96f, 1.06f);
        for (android.animation.ObjectAnimator a : new android.animation.ObjectAnimator[]{sx, sy}) {
            a.setDuration(600); a.setRepeatMode(android.animation.ValueAnimator.REVERSE); a.setRepeatCount(android.animation.ValueAnimator.INFINITE); a.start();
        }
        ma.net.execute(() -> {
            String err = null; JSONObject res = null;
            try {   // v28.0: same path and messages as the floating mic; the cause of a failure goes to the app log
                res = Identify.listen(ma, 10, () -> kit.ui.post(() -> { if (ma.idStatus != null && tok == idTok) ma.idStatus.setText(Tr.t("Searching… tap to stop")); }));
                if (res == null) err = "Couldn't recognise it. Move closer to the music and try again.";
            } catch (Exception e) { AppLog.w("identify", e); err = Identify.errText(e); }
            final String fe = err; final JSONObject fr = res;
            kit.ui.post(() -> {
                sx.cancel(); sy.cancel();
                if (tok != idTok) return;   // stopped meanwhile: the Stop tap already reset the screen
                ma.idBusy = false;
                idPulse(false);
                if (ma.idButton != null) { ma.idButton.setScaleX(1f); ma.idButton.setScaleY(1f); }
                if (ma.idStatus == null) return;
                if (fe != null) { ma.idStatus.setText(Tr.t(fe)); return; }
                ma.idStatus.setText(Tr.t("Found it!"));
                showIdResult(fr, true);
            });
        });
    }

    /** v10.0: the AudD upload lives in Identify (with a retry for weak connections). */
    String postAudd(byte[] wav) throws Exception { return Identify.post(wav, auddKey()); }

    /** v9.4: name a song on the phone from its own sound, then offer to fix its tags. */
    JSONObject recogniseLocal(PlayerService.Track t) throws Exception {
        byte[] wav = Sound.clipWav(ma, Uri.parse(t.uri), t.duration, 12);
        if (wav == null) throw new java.io.IOException("decode");
        JSONObject o = new JSONObject(postAudd(wav));
        if ("error".equals(o.optString("status"))) {
            JSONObject e = o.optJSONObject("error");
            throw new IllegalStateException(String.valueOf(e == null ? 0 : e.optInt("error_code")));
        }
        return o.optJSONObject("result");
    }

    static String idErr(Exception e) {
        if (e instanceof java.io.IOException && "decode".equals(e.getMessage())) return "Couldn't read this file";
        return Identify.errText(e);   // v28.0: one set of messages for every recognition path
    }

    void identifyLocal(final PlayerService.Track t) {
        ma.toast("Identifying…");
        ma.net.execute(() -> {
            JSONObject r = null; String err = null;
            try { r = recogniseLocal(t); if (r == null) err = "Couldn't recognise this song"; } catch (Exception e) { err = idErr(e); }
            final JSONObject fr = r; final String fe = err;
            kit.ui.post(() -> { if (fe != null) ma.toast(Tr.t(fe)); else offerTags(t, fr); });
        });
    }

    void offerTags(final PlayerService.Track t, final JSONObject r) {
        final String title = r.optString("title"), artist = r.optString("artist"), album = r.optString("album");
        String rd = r.optString("release_date", "");
        final String year = rd.length() >= 4 ? rd.substring(0, 4) : "";
        String genre = "";
        JSONObject am = r.optJSONObject("apple_music");
        if (am != null && am.optJSONArray("genreNames") != null && am.optJSONArray("genreNames").length() > 0) genre = am.optJSONArray("genreNames").optString(0);
        if ("Music".equals(genre)) genre = "";
        final String fg = genre;
        ma.new SBuilder(ma)
            .setTitle(title)
            .setMessage(artist + (album.isEmpty() ? "" : "\n" + album) + (year.isEmpty() ? "" : " • " + year) + "\n\n" + Tr.t("Now:") + " " + t.title + " — " + t.artist)
            .setPositiveButton("Save tags", (d, w) -> ma.tagEditor.requestEdit(t, new String[]{title, artist, album, year, fg}))
            .setNegativeButton("Cancel", null).show();
    }

    /**
     * v17.7: look up every candidate first (progress + Cancel, no questions), then one review list with
     * checkboxes and one "Apply to N songs" button that asks for write access once for all of them.
     * Before 17.7 each recognised song had its own Save tags button, confirm dialog and system write dialog.
     * The lookup limit is unchanged: 5 per run on the shared free AudD key, 40 with the user's own token.
     */
    volatile boolean fixCancel;

    void nameUnknownSongs(final LinearLayout host) {
        final List<PlayerService.Track> todo = new ArrayList<>();
        for (PlayerService.Track t : ma.smartMixes.tasteLib()) if (needsName(t)) todo.add(t);
        if (todo.isEmpty()) { ma.toast("All your songs already have names"); return; }
        final int total = TagFixPlan.lookupLimit(!auddKey().isEmpty(), todo.size());
        final int waiting = todo.size();
        final List<PlayerService.Track> run = new ArrayList<>(todo.subList(0, total));
        fixCancel = false;
        host.removeAllViews();
        final TextView st = kit.text(TagFixPlan.progress(0, total, Tr.on), Ui.TEXT_BODY, MainActivity.SUB, false);
        st.setPadding(kit.dp(Ui.L), kit.dp(Ui.S), kit.dp(Ui.L), kit.dp(Ui.XS));
        host.addView(st);
        ma.pageKit.skeleton(host, Math.min(3, total));
        final TextView cancel = kit.pill("Cancel", false);
        LinearLayout.LayoutParams cl = kit.lp(MainActivity.WC, MainActivity.WC, 0); cl.setMargins(kit.dp(Ui.L), kit.dp(Ui.S), kit.dp(Ui.L), kit.dp(Ui.S));
        host.addView(cancel, cl);
        cancel.setOnClickListener(x -> { fixCancel = true; cancel.setEnabled(false); cancel.setAlpha(0.5f); });
        final List<TagFixPlan.Proposal> found = new ArrayList<>();
        final List<String> unknown = new ArrayList<>();
        ma.net.execute(() -> {
            int n = 0; String stop = null;
            outer:
            for (List<PlayerService.Track> group : TagFixPlan.batches(run, 5)) {   // groups of 5, as before
                for (PlayerService.Track t : group) {
                    if (fixCancel) break outer;
                    JSONObject r = null; String err = null;
                    try { r = recogniseLocal(t); } catch (Exception e) { err = idErr(e); }
                    n++;
                    TagFixPlan.Proposal p = TagFixPlan.fromAudd(t, t.uri, t.title, t.artist, t.album, r);
                    synchronized (found) {
                        if (TagFixPlan.matched(p)) found.add(p); else unknown.add(t.title);
                    }
                    final int fn = n;
                    kit.ui.post(() -> st.setText(TagFixPlan.progress(fn, total, Tr.on)));
                    if (err != null && !err.startsWith("Couldn't")) { stop = err; break outer; }
                }
            }
            final String fs = stop; final boolean cancelled = fixCancel;
            kit.ui.post(() -> showFixReview(host, found, unknown, fs, cancelled, total, waiting));
        });
    }

    void showFixReview(final LinearLayout host, final List<TagFixPlan.Proposal> found, final List<String> unknown,
                       String stop, boolean cancelled, int total, int waiting) {
        host.removeAllViews();
        // songs whose tags already say what the lookup found go with the unrecognised ones
        final List<TagFixPlan.Proposal> list = new ArrayList<>();
        final List<String> notChanged = new ArrayList<>(unknown);
        for (TagFixPlan.Proposal p : found) { if (TagFixPlan.diff(p).isEmpty()) notChanged.add(p.cur[0]); else list.add(p); }
        if (stop != null) note(host, stop, MainActivity.ACCENT);
        else if (cancelled) note(host, "Stopped. Here is what was checked so far.", MainActivity.SUB);
        if (waiting > total && stop == null)
            note(host, Tr.on ? TagFixPlan.num(total, true) + " آهنگ از " + TagFixPlan.num(waiting, true) + " بررسی شد. برای بقیه دوباره «اسم‌گذاری» را بزن" + (auddKey().isEmpty() ? "؛ با توکن رایگان AudD در تنظیمات، هر بار تا ۴۰ آهنگ." : ".")
                    : "Checked " + total + " of " + waiting + ". Tap Name them again for the rest" + (auddKey().isEmpty() ? "; with a free AudD token in Settings, up to 40 at a time." : "."), MainActivity.SUB);
        if (list.isEmpty()) {
            LinearLayout empty = new LinearLayout(ma);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            host.addView(empty, kit.lp(MainActivity.MP, MainActivity.WC, 0));
            ma.pageKit.fillEmpty(empty, R.drawable.ic_mic, found.isEmpty() ? "Done. None of these could be recognised." : "Nothing changed", null, null);
            if (!notChanged.isEmpty()) unmatchedFold(host, notChanged);
            Tr.tree(host);
            return;
        }
        // top bar: select all / none, count
        LinearLayout bar = new LinearLayout(ma);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(kit.dp(Ui.L), kit.dp(Ui.S), kit.dp(Ui.L), kit.dp(Ui.S));
        TextView all = kit.pill("Select all", false), none = kit.pill("None", false);
        bar.addView(all);
        LinearLayout.LayoutParams nl = kit.lp(MainActivity.WC, MainActivity.WC, 0); nl.setMarginStart(kit.dp(Ui.S));
        bar.addView(none, nl);
        final TextView count = Tr.raw(kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false));
        count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bar.addView(count, kit.lp(0, MainActivity.WC, 1));
        host.addView(bar);
        final TextView apply = Tr.raw(kit.pill("", true));
        final List<android.widget.CheckBox> boxes = new ArrayList<>();
        final Runnable refresh = () -> {
            int sel = TagFixPlan.countSelected(list);
            count.setText(TagFixPlan.selectedLabel(sel, list.size(), Tr.on));
            apply.setText(TagFixPlan.applyLabel(sel, Tr.on));
            apply.setEnabled(sel > 0); apply.setAlpha(sel > 0 ? 1f : 0.5f);
            for (int k = 0; k < boxes.size(); k++) if (boxes.get(k).isChecked() != list.get(k).selected) boxes.get(k).setChecked(list.get(k).selected);
        };
        all.setOnClickListener(x -> { TagFixPlan.selectAll(list, true); refresh.run(); });
        none.setOnClickListener(x -> { TagFixPlan.selectAll(list, false); refresh.run(); });
        for (final TagFixPlan.Proposal p : list) host.addView(fixRow(p, boxes, refresh));
        LinearLayout.LayoutParams al = kit.lp(MainActivity.MP, MainActivity.WC, 0); al.setMargins(kit.dp(Ui.L), kit.dp(Ui.M), kit.dp(Ui.L), kit.dp(Ui.S));
        host.addView(apply, al);
        apply.setOnClickListener(x -> {
            final List<TagFixPlan.Proposal> sel = TagFixPlan.selected(list);
            if (sel.isEmpty()) return;
            apply.setEnabled(false);
            ma.tagEditor.requestFix(sel, res -> showFixSummary(host, res));
            kit.ui.postDelayed(() -> apply.setEnabled(true), 1500);
        });
        if (!notChanged.isEmpty()) unmatchedFold(host, notChanged);
        Tr.tree(host);
        refresh.run();
    }

    private void note(LinearLayout host, String s, int color) {
        TextView t = kit.text(s, Ui.TEXT_SMALL, color, false);
        t.setPadding(kit.dp(Ui.L), kit.dp(Ui.S), kit.dp(Ui.L), kit.dp(Ui.XS));
        host.addView(t);
    }

    private View fixRow(final TagFixPlan.Proposal p, List<android.widget.CheckBox> boxes, Runnable refresh) {
        LinearLayout wrap = new LinearLayout(ma);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(ma);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(kit.dp(Ui.S), kit.dp(Ui.ROW_PAD_V), kit.dp(Ui.L), kit.dp(Ui.ROW_PAD_V));
        final android.widget.CheckBox cb = new android.widget.CheckBox(ma);
        cb.setChecked(p.selected);
        cb.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
        cb.setContentDescription(Tr.t("Select"));
        cb.setOnCheckedChangeListener((v, on) -> { if (p.selected != on) { p.selected = on; refresh.run(); } });
        boxes.add(cb);
        row.addView(cb, kit.lp(kit.dp(Ui.TOUCH_MIN), kit.dp(Ui.TOUCH_MIN), 0));
        ImageView art = kit.art(Ui.SMALL);
        ImageLoader.load(ma, p.cover, art, R.drawable.art_placeholder, 120);
        LinearLayout.LayoutParams ap = kit.lp(kit.dp(Ui.ROW_ART - 8), kit.dp(Ui.ROW_ART - 8), 0); ap.setMarginEnd(kit.dp(Ui.M));
        row.addView(art, ap);
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView nw = Tr.raw(kit.text(p.neu[0] + " — " + p.neu[1], Ui.TEXT_BODY, MainActivity.TXT, true));
        nw.setMaxLines(2); nw.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(nw);
        String al = p.neu[2] + (p.neu[3].isEmpty() ? "" : (p.neu[2].isEmpty() ? "" : " • ") + p.neu[3]);
        if (!al.isEmpty()) { TextView a2 = Tr.raw(kit.text(al, Ui.TEXT_SMALL, MainActivity.SUB, false)); a2.setSingleLine(true); a2.setEllipsize(TextUtils.TruncateAt.END); tx.addView(a2); }
        TextView was = Tr.raw(kit.text(Tr.t("Now:") + " " + p.cur[0] + (p.cur[1].isEmpty() ? "" : " — " + p.cur[1]), Ui.TEXT_SMALL, MainActivity.SUB, false));
        was.setSingleLine(true); was.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(was);
        if (p.score < TagFixPlan.CONFIDENT) tx.addView(kit.text("Not sure about this match. Check before ticking.", Ui.TEXT_CAPTION, MainActivity.ACCENT, false));
        row.addView(tx, kit.lp(0, MainActivity.WC, 1));
        wrap.addView(row);
        final LinearLayout detail = new LinearLayout(ma);
        detail.setOrientation(LinearLayout.VERTICAL);
        detail.setPaddingRelative(kit.dp(Ui.TOUCH_MIN + Ui.S), 0, kit.dp(Ui.L), kit.dp(Ui.S));
        detail.setVisibility(View.GONE);
        for (TagFixPlan.Change c : TagFixPlan.diff(p)) {
            detail.addView(kit.text(TagFixPlan.FIELDS[c.field], Ui.TEXT_CAPTION, MainActivity.SUB, true));
            if (!c.from.isEmpty()) {
                TextView f = Tr.raw(kit.text(c.from, Ui.TEXT_SMALL, MainActivity.SUB, false));
                f.setPaintFlags(f.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                detail.addView(f);
            }
            detail.addView(Tr.raw(kit.text(c.to, Ui.TEXT_SMALL, MainActivity.TXT, true)));
        }
        wrap.addView(detail);
        row.setOnClickListener(x -> { p.expanded = !p.expanded; detail.setVisibility(p.expanded ? View.VISIBLE : View.GONE); });
        return wrap;
    }

    private void unmatchedFold(LinearLayout host, final List<String> names) {
        ma.pageKit.fold(host, Tr.on ? "شناسایی نشد یا تغییری لازم نبود (" + TagFixPlan.num(names.size(), true) + ")" : "Not recognised or nothing to change (" + names.size() + ")", "Tap to see them", box -> {
            for (String n : names) {
                TextView t = Tr.raw(kit.text(n, Ui.TEXT_SMALL, MainActivity.SUB, false));
                t.setAlpha(0.7f); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding(kit.dp(Ui.L), kit.dp(Ui.XS), kit.dp(Ui.L), kit.dp(Ui.XS));
                box.addView(t);
            }
        });
    }

    void showFixSummary(final LinearLayout host, List<TagFixPlan.Proposal> done) {
        int ok = 0;
        final List<TagFixPlan.Proposal> bad = new ArrayList<>();
        for (TagFixPlan.Proposal p : done) if (p.error == null) ok++; else bad.add(p);
        host.removeAllViews();
        note(host, TagFixPlan.summary(ok, bad.size(), Tr.on), MainActivity.TXT);
        MainActivity.SBuilder b = ma.new SBuilder(ma);
        b.setTitle(TagFixPlan.summary(ok, bad.size(), Tr.on));
        b.setPositiveButton("OK", null);
        if (!bad.isEmpty()) b.setNeutralButton("See errors", (d, w) -> showFixErrors(bad));
        b.show();
    }

    void showFixErrors(List<TagFixPlan.Proposal> bad) {
        LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(Ui.XL), kit.dp(Ui.S), kit.dp(Ui.XL), 0);
        for (TagFixPlan.Proposal p : bad) {
            TextView t = Tr.raw(kit.text(p.cur[0], Ui.TEXT_BODY, MainActivity.TXT, true));
            t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(t);
            TextView e = kit.text(p.error, Ui.TEXT_SMALL, MainActivity.SUB, false);
            e.setPadding(0, 0, 0, kit.dp(Ui.S));
            box.addView(e);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(ma);
        sv.addView(box);
        ma.new SBuilder(ma).setTitle("Errors").setView(sv).setPositiveButton("OK", null).show();
    }

    static boolean needsName(PlayerService.Track t) {
        if (t.live || t.uri == null || !t.uri.startsWith("content://media")) return false;
        String a = t.artist == null ? "" : t.artist, ti = t.title == null ? "" : t.title.toLowerCase(java.util.Locale.ROOT);
        return a.startsWith("Unknown") || a.trim().isEmpty() || ti.matches("(track|audio|rec|aud|voice)[ _-]?\\d+.*") || ti.matches("[\\d _-]+");
    }

    void showIdResult(JSONObject r, boolean fresh) {
        final String title = r.optString("title"), artist = r.optString("artist"), album = r.optString("album");
        final String art = Identify.idArt(r), prev = Identify.idPreview(r), link = r.optString("song_link", "");
        if (fresh) {
            // v11.0: one shared path with the floating mic (history, taste, and the full-song search for "Identified")
            Identify.remember(ma, r);
            renderIdHistory();
        }
        ma.idResult.removeAllViews();
        LinearLayout c = ma.eqScreen.card();
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView a = kit.art(Ui.MEDIUM);
        ImageLoader.load(ma, art, a, R.drawable.art_placeholder, 300);
        top.addView(a, kit.lp(kit.dp(84), kit.dp(84), 0));
        LinearLayout tx = new LinearLayout(ma);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(kit.dp(14), 0, 0, 0);
        tx.addView(kit.text(title, Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        tx.addView(kit.text(artist, Ui.TEXT_BODY, MainActivity.TXT, false));
        if (!album.isEmpty()) tx.addView(kit.text(album, Ui.TEXT_SMALL, MainActivity.SUB, false));
        top.addView(tx, kit.lp(0, MainActivity.WC, 1));
        c.addView(top);
        LinearLayout btns = new LinearLayout(ma);
        btns.setPadding(0, kit.dp(12), 0, 0);
        TextView full = kit.pill("Find full song", true);
        full.setOnClickListener(x -> ma.searchScreen.openSearch(artist + " " + title));
        btns.addView(full);
        if (prev != null && !prev.isEmpty()) {
            TextView pv = kit.pill("Preview", false);
            LinearLayout.LayoutParams pl = kit.lp(MainActivity.WC, MainActivity.WC, 0); pl.setMarginStart(kit.dp(8));
            pv.setOnClickListener(x -> {
                PlayerService.Track t = new PlayerService.Track(title, artist + " • preview", prev, false);
                t.artist = artist; t.art = art; t.source = "Deezer";
                PlayerService.playQueue(ma, java.util.Collections.singletonList(t), 0);
            });
            btns.addView(pv, pl);
        }
        final PlayerService.Track fullT = MoreUi.identMatch(ma, title, artist);
        if (fullT != null) {   // v11.0: the full song was found on Audius/Jamendo
            TextView pf = kit.pill("▶ Play full song", false);
            LinearLayout.LayoutParams pfl = kit.lp(MainActivity.WC, MainActivity.WC, 0); pfl.setMarginStart(kit.dp(8));
            pf.setOnClickListener(x -> PlayerService.playQueue(ma, java.util.Collections.singletonList(fullT), 0));
            btns.addView(pf, pfl);
        }
        TextView more = kit.pill("Songs like this", false);
        LinearLayout.LayoutParams ml = kit.lp(MainActivity.WC, MainActivity.WC, 0); ml.setMarginStart(kit.dp(8));
        more.setOnClickListener(x -> ma.searchScreen.openSearch(artist));
        btns.addView(more, ml);
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(btns);
        c.addView(hs);
        if (!link.isEmpty()) {
            TextView ol = kit.text("Open in other apps ↗", Ui.TEXT_SMALL, MainActivity.ACCENT, true);
            ol.setPadding(0, kit.dp(10), 0, 0);
            ol.setOnClickListener(x -> { try { ma.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))); } catch (Exception ignored) { AppLog.w("IdentifyScreen/showIdResult", ignored); } });
            c.addView(ol);
        }
        ma.idResult.addView(c);
        Tr.tree(c);
    }

    void renderIdHistory() {
        if (ma.idHistory == null) return;
        ma.idHistory.removeAllViews();
        JSONArray h;
        try { h = new JSONArray(ma.prefs.getString("identHist", "[]")); } catch (Exception e) { return; }
        if (h.length() == 0) return;
        ma.pageKit.sectionTitle(ma.idHistory, "Your finds");
        for (int i = 0; i < h.length(); i++) {
            final JSONObject e = h.optJSONObject(i);
            if (e == null) continue;
            LinearLayout r = new LinearLayout(ma);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(6));
            ImageView a = kit.art(Ui.MEDIUM);
            ImageLoader.load(ma, e.optString("art", null), a, R.drawable.art_placeholder, 120);
            r.addView(a, kit.lp(kit.dp(44), kit.dp(44), 0));
            LinearLayout tx = new LinearLayout(ma);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(kit.dp(12), 0, 0, 0);
            TextView t1 = kit.text(e.optString("title"), Ui.TEXT_BODY, MainActivity.TXT, true); t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            TextView t2 = kit.text(e.optString("artist") + " • " + android.text.format.DateUtils.getRelativeTimeSpanString(e.optLong("at")), Ui.TEXT_SMALL, MainActivity.SUB, false);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1); tx.addView(t2);
            r.addView(tx, kit.lp(0, MainActivity.WC, 1));
            r.setOnClickListener(x -> { if (ma.idResult != null) { showIdResult(e, false); if (ma.idStatus != null) ma.idStatus.setText(Tr.t("Tap to listen")); } });
            ma.idHistory.addView(r);
        }
    }
}
