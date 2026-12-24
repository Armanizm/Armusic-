package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.LinkedHashMap;

/**
 * v18.6: «اکولایزر» screen for the app's own 10-band EQ (Settings › Playback, and the EQ pill on Now Playing).
 * On/off, ten vertical sliders (31 Hz .. 16 kHz, ±12 dB; the frequency axis stays low-to-high left-to-right in RTL,
 * like every graph), pre-amp, built-in presets and saved custom presets (hold one to delete it).
 */
final class Eq10Screen {
    final MainActivity ma; final UiKit kit;
    LinearLayout body;
    View overlay;

    Eq10Screen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    static void open(MainActivity ma) {
        if (ma.eq10 == null) ma.eq10 = new Eq10Screen(ma);
        Eq10Screen s = ma.eq10;
        if (s.overlay == null) {
            ScrollView sv = new ScrollView(ma);
            sv.setVerticalScrollBarEnabled(false);
            s.body = new LinearLayout(ma);
            s.body.setOrientation(LinearLayout.VERTICAL);
            s.body.setPadding(ma.dp(16), 0, ma.dp(16), ma.dp(16));
            sv.addView(s.body);
            s.overlay = ma.pageKit.buildOverlay("10-band equalizer", sv);
            s.overlay.setVisibility(View.GONE);
            ma.rootFrame.addView(s.overlay);
        }
        s.render();
        PageKit.openOverlay(s.overlay);
    }

    static boolean close(MainActivity ma) { return ma.eq10 != null && ma.eq10.overlay != null && PageKit.closeOverlay(ma.eq10.overlay); }

    static String db(float v) { return (v > 0 ? "+" : "") + Eq10.fmt(v) + " " + Tr.t("dB"); }
    static String hz(int i) { return Eq10.FREQS[i] + " " + Tr.t("Hz"); }

    void render() {
        body.removeAllViews();
        final Eq10.State st = Eq10.cur;

        LinearLayout top = ma.eqScreen.card();
        LinearLayout tr = new LinearLayout(ma);
        tr.setGravity(Gravity.CENTER_VERTICAL);
        tr.addView(kit.text("10-band equalizer", Ui.TEXT_SUBTITLE, MainActivity.TXT, true), kit.lp(0, MainActivity.WC, 1));
        Switch sw = new Switch(ma);
        sw.setChecked(st.on);
        sw.setContentDescription(Tr.t("10-band equalizer"));
        ma.settingsScreen.tintSwitch(sw);
        sw.setOnCheckedChangeListener((b, on) -> Eq10.set(ma, Eq10.cur.withOn(on), null));
        tr.addView(sw);
        top.addView(tr);
        top.addView(kit.text("Armusic's own EQ, independent of the phone's. While it is on, the phone equalizer in Equalizer & effects is paused", Ui.TEXT_SMALL, MainActivity.SUB, false));
        if (EqProcessor.noteDue(st.on, EqProcessor.bypassedEncoding) && PlayerService.current() != null) {
            // v19.0: hi-res (24/32-bit) audio passes through the EQ untouched: say so
            TextView by = kit.text("The 10-band EQ is not working on this song: its audio is 24- or 32-bit, which the EQ can't process yet. It plays without EQ.", Ui.TEXT_SMALL, MainActivity.ACCENT2, false);
            by.setPadding(0, kit.dp(8), 0, 0);
            top.addView(by);
        }
        body.addView(top);

        // presets
        LinearLayout pc = ma.eqScreen.card();
        pc.addView(kit.text("Presets", Ui.TEXT_LEAD, MainActivity.TXT, true));
        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ma);
        row.setPadding(0, kit.dp(8), 0, 0);
        String sel = Eq10.selected(ma);
        for (final java.util.Map.Entry<String, float[]> e : Eq10.PRESETS.entrySet())
            row.addView(presetPill(e.getKey(), true, e.getKey().equals(sel), () -> apply(e.getKey(), 0f, e.getValue())));
        final LinkedHashMap<String, float[]> custom = Eq10.custom(ma);
        for (final java.util.Map.Entry<String, float[]> e : custom.entrySet()) {
            final float[] v = e.getValue();
            float[] g = new float[Eq10.N]; System.arraycopy(v, 1, g, 0, Eq10.N);
            TextView p = presetPill(e.getKey(), false, ("*" + e.getKey()).equals(sel), () -> apply("*" + e.getKey(), v[0], g));
            p.setOnLongClickListener(x -> { delete(e.getKey()); return true; });
            row.addView(p);
        }
        TextView save = presetPill("+ Save preset", true, false, this::saveDialog);
        row.addView(save);
        // v24.2: correction for his headphone model (AutoEq measurements)
        boolean hp = HeadphoneEq.isModel(sel);
        row.addView(presetPill(hp ? "🎧 " + sel.substring(1) : "🎧 My headphones", true, hp, this::headphones));
        hs.addView(row);
        pc.addView(hs);
        if (!custom.isEmpty()) pc.addView(kit.text("Hold a saved preset to delete it", Ui.TEXT_SMALL, MainActivity.SUB, false));
        body.addView(pc);

        // bands
        LinearLayout bc = ma.eqScreen.card();
        bc.addView(kit.text("Bands", Ui.TEXT_LEAD, MainActivity.TXT, true));
        LinearLayout bands = new LinearLayout(ma);
        bands.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);   // frequency axis: low on the left, in Persian too
        bands.setPadding(0, kit.dp(10), 0, 0);
        for (int i = 0; i < Eq10.N; i++) {
            final int b = i;
            LinearLayout col = new LinearLayout(ma);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            final TextView val = kit.text(Eq10.fmt(st.g[i]), Ui.TEXT_CAPTION, MainActivity.SUB, false);
            col.addView(val);
            VSlider vs = new VSlider(ma, st.g[i], hz(i));
            vs.listener = v -> {
                val.setText(Eq10.fmt(v));
                Eq10.set(ma, Eq10.cur.withBand(b, v), "");
            };
            col.addView(vs, kit.lp(kit.dp(28), kit.dp(180), 0));
            col.addView(kit.text(Eq10.LABELS[i], Ui.TEXT_CAPTION, MainActivity.TXT, false));
            bands.addView(col, kit.lp(0, MainActivity.WC, 1));
        }
        bc.addView(bands);
        body.addView(bc);

        // pre-amp
        LinearLayout ac = ma.eqScreen.card();
        final TextView pre = kit.text("", Ui.TEXT_LEAD, MainActivity.TXT, true);
        final String pl0 = Tr.t("Pre-amp") + ": " + db(st.pre);
        pre.setText(pl0);
        ac.addView(pre);
        android.widget.SeekBar sb = ma.eqScreen.slider(48, Math.round((st.pre + 12) * 2));
        sb.setContentDescription(Tr.t("Pre-amp") + ", " + db(st.pre));
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar x, int p, boolean u) {
                if (!u) return;
                float v = p / 2f - 12;
                final String pl = Tr.t("Pre-amp") + ": " + db(v);
                pre.setText(pl);
                x.setContentDescription(Tr.t("Pre-amp") + ", " + db(v));
                Eq10.set(ma, Eq10.cur.withPre(v), "");
            }
            public void onStartTrackingTouch(android.widget.SeekBar x) {}
            public void onStopTrackingTouch(android.widget.SeekBar x) {}
        });
        ac.addView(sb);
        ac.addView(kit.text("Boosted bands lower the overall level automatically, so loud songs don't distort", Ui.TEXT_SMALL, MainActivity.SUB, false));
        body.addView(ac);
    }

    TextView presetPill(String name, boolean translate, boolean active, Runnable r) {
        TextView p = kit.pill(name, active);
        if (!translate) p.setText(name);   // a user's own preset name is shown as typed
        p.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams l = kit.lp(MainActivity.WC, MainActivity.WC, 0); l.setMarginEnd(kit.dp(6));
        p.setLayoutParams(l);
        p.setOnClickListener(v -> r.run());
        return p;
    }

    void headphones() {
        final String[] names = HeadphoneEq.MODELS.keySet().toArray(new String[0]);
        ma.new SBuilder(ma).setTitle(Tr.t("My headphones"))
                .setItems(names, (d, w) -> {
                    apply(HeadphoneEq.PREFIX + names[w], 0f, HeadphoneEq.MODELS.get(names[w]).clone());
                    ma.toast(Tr.t("Tuned for") + " " + names[w]);
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }

    void apply(String key, float pre, float[] g) {
        Eq10.set(ma, new Eq10.State(true, pre, g), key);   // picking a preset turns the EQ on
        render();
    }

    void saveDialog() {
        final EditText in = new EditText(ma);
        in.setSingleLine(true);
        in.setHint(Tr.t("Preset name"));
        ma.new SBuilder(ma).setTitle(Tr.t("Save preset")).setView(in)
                .setPositiveButton(Tr.t("Save"), (d, w) -> {
                    String n = Eq10.cleanName(in.getText().toString());
                    if (n.isEmpty()) return;
                    LinkedHashMap<String, float[]> m = Eq10.custom(ma);
                    Eq10.State s = Eq10.cur;
                    float[] v = new float[Eq10.N + 1];
                    v[0] = s.pre; System.arraycopy(s.g, 0, v, 1, Eq10.N);
                    m.put(n, v);
                    Eq10.saveCustom(ma, m);
                    Eq10.p(ma).edit().putString("sel", "*" + n).apply();
                    render();
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }

    void delete(final String name) {
        ma.new SBuilder(ma).setTitle(Tr.t("Delete preset") + " «" + name + "»?")
                .setPositiveButton(Tr.t("Delete"), (d, w) -> {
                    LinkedHashMap<String, float[]> m = Eq10.custom(ma);
                    m.remove(name);
                    Eq10.saveCustom(ma, m);
                    render();
                })
                .setNegativeButton(Tr.t("Cancel"), null).show();
    }

    /** Vertical ±12 dB slider in 0.5 dB steps; drag or tap; TalkBack reads "31 Hz, +3 dB" and can step it. */
    static final class VSlider extends View {
        interface Listener { void changed(float db); }
        Listener listener;
        float value;
        final String name;
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float d;

        VSlider(Context c) { this(c, 0f, ""); }   // tools constructor

        VSlider(Context c, float v, String name) {
            super(c);
            this.value = v; this.name = name;
            d = c.getResources().getDisplayMetrics().density;
            track.setColor((MainActivity.TXT & 0x00FFFFFF) | 0x44000000);
            track.setStrokeWidth(4 * d); track.setStrokeCap(Paint.Cap.ROUND);
            fill.setColor(MainActivity.ACCENT);
            fill.setStrokeWidth(4 * d); fill.setStrokeCap(Paint.Cap.ROUND);
            thumb.setColor(MainActivity.ACCENT2);
            setFocusable(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            describe();
        }

        void describe() { setContentDescription(name + ", " + db(value)); }

        float yFor(float v) { float pad = 10 * d, h = getHeight() - 2 * pad; return pad + h * (Eq10.MAX_DB - v) / (2 * Eq10.MAX_DB); }

        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y0 = yFor(Eq10.MAX_DB), y1 = yFor(-Eq10.MAX_DB), ym = yFor(0), yv = yFor(value);
            c.drawLine(x, y0, x, y1, track);
            c.drawLine(x - 5 * d, ym, x + 5 * d, ym, track);
            if (value != 0) c.drawLine(x, ym, x, yv, fill);
            c.drawCircle(x, yv, 8 * d, thumb);
        }

        void setValue(float v, boolean fromUser) {
            v = Math.round(Eq10.clamp(v) * 2f) / 2f;
            if (v == value) return;
            value = v;
            describe();
            invalidate();
            if (fromUser && listener != null) listener.changed(v);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                float pad = 10 * d, h = getHeight() - 2 * pad;
                setValue(Eq10.MAX_DB - (e.getY() - pad) / h * 2 * Eq10.MAX_DB, true);
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) { performClick(); return true; }
            return true;
        }

        @Override public boolean performClick() { return super.performClick(); }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.SeekBar");
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, -Eq10.MAX_DB, Eq10.MAX_DB, value));
            if (value < Eq10.MAX_DB) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            if (value > -Eq10.MAX_DB) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int action, Bundle args) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { setValue(value + 1, true); announceForAccessibility(getContentDescription()); return true; }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) { setValue(value - 1, true); announceForAccessibility(getContentDescription()); return true; }
            return super.performAccessibilityAction(action, args);
        }
    }
}
