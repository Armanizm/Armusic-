package com.arman.musicplayer;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * v15.1: Settings split into categories. The top level is a list of category cards (plus a search
 * field); each category is its own sub-page. Every page is built once, together, so the existing
 * rows, prefs and listeners work exactly as before; only where they sit changed.
 */
final class SetUi {
    // v20.3: seven pages, in this order (see SettingsLayout)
    static final String[] TITLES = SettingsLayout.PAGES;
    static final String[] SUBS = SettingsLayout.PAGE_SUBS;
    static final int[] ICONS = {R.drawable.ic_play, R.drawable.ic_eq, R.drawable.ic_image,
            R.drawable.ic_library, R.drawable.ic_globe, R.drawable.ic_info, R.drawable.ic_settings};

    final MainActivity a;
    final FrameLayout root;
    final ScrollView home;
    final LinearLayout homeCol, catList, results;
    final EditText search;
    final ScrollView[] pages = new ScrollView[TITLES.length];
    final LinearLayout[] cols = new LinearLayout[TITLES.length];
    /** v20.3: every Settings item, by id, until arrange() places it. */
    final HashMap<String, View> items = new HashMap<>();
    /** Ids registered but not in SettingsLayout, or listed there but never built (both should stay empty). */
    final List<String> unplaced = new ArrayList<>(), missing = new ArrayList<>();
    /** The EN | فا toggle in the header of the page list. */
    LinearLayout langToggle;
    static int langSwitches;   // test hook: how many times the toggle switched language
    int current = -1;
    /** Search index: {title text view, category}. Built on the first search, after translation. */
    List<Object[]> index;

    SetUi(final MainActivity a, final FrameLayout root) {
        this.a = a;
        this.root = root;
        // ---- category list (top level)
        home = new ScrollView(a);
        home.setVerticalScrollBarEnabled(false);
        homeCol = new LinearLayout(a);
        homeCol.setOrientation(LinearLayout.VERTICAL);
        homeCol.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(24));
        homeCol.setFocusableInTouchMode(true);   // keeps the search field from taking focus on open
        home.addView(homeCol);
        root.addView(home, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        LinearLayout homeTop = (LinearLayout) topBar("Settings", new View.OnClickListener() {
            @Override public void onClick(View v) { a.closeSettings(); }
        });
        homeTop.addView(new View(a), a.lp(0, 1, 1));   // pushes the toggle to the side opposite the back button
        langToggle = langToggle();
        homeTop.addView(langToggle);
        homeCol.addView(homeTop);

        LinearLayout sc = a.card();
        sc.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        LinearLayout sr = new LinearLayout(a);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.addView(a.icon(R.drawable.ic_search, Ui.ICON_M, MainActivity.SUB));
        search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("Search settings");
        search.setTextColor(MainActivity.TXT);
        search.setHintTextColor(MainActivity.SUB);
        search.setTextSize(Ui.TEXT_LEAD);
        search.setBackground(null);
        search.setPadding(a.dp(10), a.dp(8), a.dp(4), a.dp(8));
        sr.addView(search, a.lp(0, MainActivity.WC, 1));
        final ImageView clear = a.icon(R.drawable.ic_close, 30, MainActivity.SUB);
        clear.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { search.setText(""); }
        });
        sr.addView(clear);
        sc.addView(sr);
        homeCol.addView(sc);

        catList = new LinearLayout(a);
        catList.setOrientation(LinearLayout.VERTICAL);
        homeCol.addView(catList);
        results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setVisibility(View.GONE);
        homeCol.addView(results);

        for (int i = 0; i < TITLES.length; i++) {
            catList.addView(catRow(i));
            // ---- sub-page
            ScrollView sv = new ScrollView(a);
            sv.setVerticalScrollBarEnabled(false);
            sv.setBackgroundColor(0x00000000);   // v15.7: show the settings aurora like Library
            sv.setClickable(true);
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(24));
            sv.addView(col);
            col.addView(topBar(TITLES[i], new View.OnClickListener() {
                @Override public void onClick(View v) { back(); }
            }));
            sv.setVisibility(View.GONE);
            root.addView(sv, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
            pages[i] = sv;
            cols[i] = col;
        }

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            public void onTextChanged(CharSequence s, int x, int y, int z) {}
            public void afterTextChanged(Editable s) {
                try {
                    String q = s.toString().trim();
                    clear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                    filter(q);
                } catch (Throwable t) { AppLog.w("settings search", t); }
            }
        });
    }

    View topBar(String title, View.OnClickListener onBack) {
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, a.dp(14));
        ImageView back = a.icon(R.drawable.ic_back, 40, MainActivity.TXT);
        back.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        back.setBackground(a.round(MainActivity.CARD, Ui.circle(40)));
        back.setContentDescription(Tr.t("Back"));
        back.setOnClickListener(onBack);
        top.addView(back);
        TextView t = a.text(title, Ui.TEXT_DISPLAY, MainActivity.TXT, true);
        t.setPadding(a.dp(14), 0, 0, 0);
        top.addView(t);
        return top;
    }

    View catRow(final int i) {
        LinearLayout c = a.card();
        c.setPadding(a.dp(16), a.dp(14), a.dp(12), a.dp(14));
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = a.icon(ICONS[i], 44, MainActivity.ON_ACC);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // v18.3: the title next to it names it
        ic.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        ic.setBackground(a.gradient(22));
        r.addView(ic);
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(a.dp(14), 0, a.dp(8), 0);
        tx.addView(a.text(TITLES[i], Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
        TextView sub = a.text(SUBS[i], Ui.TEXT_SMALL, MainActivity.SUB, false);
        sub.setMaxLines(2);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(sub);
        r.addView(tx, a.lp(0, MainActivity.WC, 1));
        ImageView ch = a.icon(R.drawable.ic_back, Ui.ICON_S, MainActivity.SUB);
        ch.setRotation(180f);
        ch.setContentDescription(null);
        r.addView(ch);
        c.addView(r);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { open(i, null); }
        });
        Depth.card(c);   // v24.5
        return c;
    }

    /** v20.3: register one Settings item (a row, a button, or a group of views) under its SettingsLayout id. */
    <T extends View> T put(String id, T v) {
        if (v != null) items.put(id, v);
        return v;
    }

    /** A vertical holder for an item made of several views, registered under id. */
    LinearLayout group(String id) {
        LinearLayout g = new LinearLayout(a);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setLayoutParams(new LinearLayout.LayoutParams(MainActivity.MP, MainActivity.WC));
        return put(id, g);
    }

    /** Place every registered item on its page and card, in SettingsLayout order. */
    void arrange() {
        HashMap<String, View> left = new HashMap<>(items);
        for (int p = 0; p < SettingsLayout.SECTIONS.length; p++) {
            for (String[] sec : SettingsLayout.SECTIONS[p]) {
                LinearLayout c = a.card();
                if (sec[0] != null) c.addView(a.text(sec[0], Ui.TEXT_SUBTITLE, MainActivity.TXT, true));
                int n = 0;
                for (int k = 1; k < sec.length; k++) {
                    View v = left.remove(sec[k]);
                    if (v == null) { missing.add(sec[k]); continue; }
                    if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
                    c.addView(v);
                    n++;
                }
                if (n > 0) cols[p].addView(c);
            }
        }
        unplaced.addAll(left.keySet());
        if (!missing.isEmpty() || !unplaced.isEmpty()) AppLog.w("settings layout: missing " + missing + ", unplaced " + unplaced, null);
    }

    // ---------------- language toggle ----------------
    /** v20.3: EN | فا in the Settings header. The current language is bold; the other one switches and rebuilds the screen. */
    LinearLayout langToggle() {
        LinearLayout t = new LinearLayout(a);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        t.setBackground(a.round(MainActivity.CARD, 20));
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);   // always reads EN | فا
        String cur = a.prefs.getString("lang", "en");
        String[][] langs = {{"en", "EN", "English"}, {"fa", "فا", "فارسی"}};
        for (int i = 0; i < langs.length; i++) {
            final String code = langs[i][0];
            boolean on = code.equals(cur);
            TextView b = a.text(langs[i][1], Ui.TEXT_BODY, on ? MainActivity.ON_ACC : MainActivity.SUB, on);
            Tr.raw(b);
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(a.dp(40));
            b.setPadding(a.dp(10), a.dp(6), a.dp(10), a.dp(6));
            if (on) b.setBackground(a.gradient(16));
            b.setContentDescription(langs[i][2]);
            b.setTag("lang:" + code);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchLanguage(code); }
            });
            t.addView(b);
            if (i == 0) {
                TextView bar = a.text("|", Ui.TEXT_SMALL, MainActivity.SUB, false);
                Tr.raw(bar);
                bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                bar.setPadding(a.dp(2), 0, a.dp(2), 0);
                t.addView(bar);
            }
        }
        return t;
    }

    /** Save the language and rebuild the screen (direction and every text are set when it is built). Settings reopens. */
    boolean switchLanguage(String code) {
        if (code.equals(a.prefs.getString("lang", "en"))) return false;
        a.prefs.edit().putString("lang", code).apply();   // in memory at once, so the rebuilt screen reads it
        langSwitches++;
        hideKeyboard();
        a.recreate();
        return true;
    }

    boolean onPage() { return current >= 0; }

    /** Show a category page; when target is set, scroll to it and flash it. */
    void open(final int cat, final View target) {
        if (cat < 0 || cat >= pages.length) return;
        hideKeyboard();
        final ScrollView p = pages[cat];
        if (current >= 0 && current != cat) Motion.hideNow(pages[current]);
        current = cat;
        Motion.settle(p);
        p.scrollTo(0, 0);
        // v17.0 shared transition: the page comes in from the end side (left in Persian), the list steps back
        Motion.enter(p, true, 1f, true);
        if (target == null) Depth.rise(cols[cat]);   // v24.5: the cards rise in one after another
        Motion.exit(home, false, Feel.UNDER, true, new Runnable() {
            @Override public void run() { if (current == cat) home.setVisibility(View.INVISIBLE); }
        });
        if (target != null) {
            p.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        if (current != cat) return;
                        int y = 0;
                        View v = target;
                        while (v != null && v != cols[cat]) {
                            y += v.getTop();
                            Object pr = v.getParent();
                            v = pr instanceof View ? (View) pr : null;
                        }
                        p.smoothScrollTo(0, Math.max(0, y - a.dp(90)));
                        flash(target);
                    } catch (Throwable t) { AppLog.w("settings jump", t); }
                }
            }, 280);
        }
    }

    void flash(final View v) {
        View row = v;
        Object pr = v.getParent();
        Object gp = pr instanceof View ? ((View) pr).getParent() : null;
        if (pr instanceof LinearLayout && gp instanceof LinearLayout
                && ((LinearLayout) pr).getOrientation() == LinearLayout.VERTICAL && ((LinearLayout) pr).getChildCount() <= 2
                && ((LinearLayout) gp).getOrientation() == LinearLayout.HORIZONTAL)
            row = (View) ((View) pr).getParent();   // a switch row: flash the whole row
        final View r = row;
        r.animate().alpha(0.25f).setDuration(180).withEndAction(new Runnable() {
            @Override public void run() {
                r.animate().alpha(1f).setDuration(180).withEndAction(new Runnable() {
                    @Override public void run() { r.animate().alpha(0.25f).setDuration(180).withEndAction(new Runnable() {
                        @Override public void run() { r.animate().alpha(1f).setDuration(260).start(); }
                    }).start(); }
                }).start();
            }
        }).start();
    }

    /** Back inside Settings: from a page to the list. False when already on the list. */
    boolean back() {
        if (current < 0) return false;
        final int cat = current;
        current = -1;
        final ScrollView p = pages[cat];
        // v17.0: the page leaves toward the end side, the list comes back from the start side
        Motion.exit(p, true, 1f, true, new Runnable() {
            @Override public void run() { if (current != cat) p.setVisibility(View.GONE); }
        });
        Motion.settle(home);
        Motion.enter(home, false, Feel.UNDER, true);
        return true;
    }

    /** Straight to the category list, no animation (used when Settings opens or closes). */
    void reset() {
        current = -1;
        for (ScrollView p : pages) { Motion.settle(p); p.animate().cancel(); p.setVisibility(View.GONE); p.setTranslationX(0); p.setAlpha(1f); }
        Motion.settle(home);
        home.animate().cancel();
        home.setVisibility(View.VISIBLE);
        home.setTranslationX(0);
        home.setAlpha(1f);
    }

    /** Jump straight to a page with no slide (restoring state). */
    void showNow(int cat) {
        if (cat < 0 || cat >= pages.length) return;
        reset();
        current = cat;
        pages[cat].setVisibility(View.VISIBLE);
        home.setVisibility(View.INVISIBLE);
    }

    void clearSearch() {
        try { if (search.length() > 0) search.setText(""); } catch (Throwable ignored) { L.d("SetUi/clearSearch", ignored); }
    }

    void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.clearFocus();
        } catch (Throwable ignored) { L.d("SetUi/hideKeyboard", ignored); }
    }

    // ---------------- search ----------------
    void buildIndex() {
        index = new ArrayList<>();
        float minPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.5f, a.getResources().getDisplayMetrics());
        for (int c = 0; c < cols.length; c++) {
            // skip the page's own top bar (child 0)
            for (int k = 1; k < cols[c].getChildCount(); k++) walk(cols[c].getChildAt(k), c, minPx);
        }
    }

    void walk(View v, int cat, float minPx) {
        if (v instanceof EditText) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            CharSequence s = t.getText();
            if (s != null && s.length() >= 3 && s.length() <= 48 && t.getTextSize() >= minPx && s.toString().indexOf('\n') < 0)
                index.add(new Object[]{t, cat});
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), cat, minPx);
        }
    }

    void filter(String q) {
        results.removeAllViews();
        if (q.isEmpty()) { results.setVisibility(View.GONE); catList.setVisibility(View.VISIBLE); return; }
        if (index == null) buildIndex();
        catList.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        String ql = q.toLowerCase(Locale.ROOT);
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        int n = 0;
        if (SettingsLayout.isLanguageQuery(q) || Tr.t("Language").toLowerCase(Locale.ROOT).contains(ql)) {   // v20.3: the header toggle
            results.addView(resultRow(Tr.t("Language") + "  ·  EN | فا", -1, null));
            n++;
        }
        for (Object[] e : index) {
            final TextView t = (TextView) e[0];
            final int cat = (Integer) e[1];
            String s = String.valueOf(t.getText());
            String sl = s.toLowerCase(Locale.ROOT);
            if (!sl.contains(ql)) continue;
            if (!seen.add(cat + "|" + s)) continue;
            results.addView(resultRow(s, cat, t));
            if (++n >= 40) break;
        }
        if (n == 0) {
            TextView none = a.text("No settings match", Ui.TEXT_BODY, MainActivity.SUB, false);
            none.setPadding(a.dp(6), a.dp(12), a.dp(6), a.dp(12));
            results.addView(none);
        }
    }

    View resultRow(String title, final int cat, final TextView target) {
        LinearLayout c = a.card();
        c.setPadding(a.dp(16), a.dp(12), a.dp(12), a.dp(12));
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView tt = a.text(title, Ui.TEXT_LEAD, MainActivity.TXT, false);
        Tr.raw(tt);
        tx.addView(tt);
        tx.addView(a.text(cat >= 0 ? TITLES[cat] : "Settings", Ui.TEXT_SMALL, MainActivity.ACCENT, true));
        r.addView(tx, a.lp(0, MainActivity.WC, 1));
        ImageView ch = a.icon(R.drawable.ic_back, Ui.ICON_S, MainActivity.SUB);
        ch.setRotation(180f);
        ch.setContentDescription(null);
        r.addView(ch);
        c.addView(r);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (cat >= 0) { open(cat, target); return; }
                clearSearch();   // the language toggle is in the header right above
                hideKeyboard();
                if (langToggle != null) flash(langToggle);
            }
        });
        return c;
    }
}
