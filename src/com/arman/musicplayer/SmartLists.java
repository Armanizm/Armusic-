package com.arman.musicplayer;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * v20.1 smart playlists screen parts: the list (Library › Playlists › Smart playlists), opening one as a song list,
 * and the rule editor (name, up to four "field + condition + value" rows, all/any, sort, limit).
 * The rules themselves are in {@link SmartRules}.
 */
final class SmartLists {
    static final String KEY_PREFIX = "smart:rule:";
    static final int MAX_CONDS = 4;
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    SmartLists(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    static boolean isRuleList(MainActivity.Album a) { return a != null && a.key != null && a.key.startsWith(KEY_PREFIX); }

    /** The library a smart playlist looks at: local songs, plus favourites and playlist songs that are not in it. */
    static List<PlayerService.Track> pool(List<PlayerService.Track> local, List<PlayerService.Track> favs, List<MainActivity.Album> pls) {
        List<PlayerService.Track> out = new ArrayList<>(local);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PlayerService.Track t : local) seen.add(t.uri);
        for (PlayerService.Track t : favs) if (t.uri != null && seen.add(t.uri)) out.add(t);
        for (MainActivity.Album a : pls) for (PlayerService.Track t : a.tracks) if (t.uri != null && seen.add(t.uri)) out.add(t);
        return out;
    }

    void showList() {
        final List<SmartRules.Rule> all = SmartRules.all(ma);
        String[] items = new String[all.size() + 1];
        for (int i = 0; i < all.size(); i++) items[i] = all.get(i).name;
        items[all.size()] = "+  New smart playlist";
        ma.new SBuilder(ma).setTitle("Smart playlists")
                .setItems(items, (d, w) -> { if (w == all.size()) edit(null); else open(all.get(w)); })
                .setNegativeButton("Close", null).show();
    }

    void open(SmartRules.Rule r) {
        final List<PlayerService.Track> pool = pool(lib.localSnap.get(), new ArrayList<>(lib.favs), new ArrayList<>(lib.playlists));
        final List<PlayerService.Track> favs = new ArrayList<>(lib.favs);
        AppExecutors.bg().execute(() -> {
            SmartRules.Ctx x = SmartRules.Ctx.of(pool, Stats.obj(ma, "counts"), Stats.obj(ma, "last"), favs, System.currentTimeMillis());
            final List<PlayerService.Track> songs = SmartRules.eval(r, x);
            kit.ui.post(() -> {
                if (ma.isFinishing()) return;
                if (songs.isEmpty()) { ma.toast("No songs match this smart playlist yet"); if (!r.builtin) edit(r); return; }
                MainActivity.Album a = new MainActivity.Album();
                a.key = KEY_PREFIX + r.name;
                a.name = Tr.on ? Tr.t(r.name) : r.name;
                a.artist = SmartRules.describe(r);
                a.tracks.addAll(songs);
                a.art = LibraryLoader.groupArt(songs);
                ma.libraryScreen.openDetail(a);
            });
        });
    }

    SmartRules.Rule ruleOf(MainActivity.Album a) {
        if (!isRuleList(a)) return null;
        return SmartRules.find(SmartRules.all(ma), a.key.substring(KEY_PREFIX.length()));
    }

    void delete(SmartRules.Rule r) {
        ma.new SBuilder(ma).setTitle("Delete this smart playlist?")
                .setMessage("Only the rules are removed. No songs are deleted.")
                .setPositiveButton("Delete", (d, w) -> {
                    List<SmartRules.Rule> all = SmartRules.all(ma);
                    SmartRules.Rule f = SmartRules.find(all, r.name);
                    if (f != null && !f.builtin) { all.remove(f); SmartRules.saveUser(ma, all); }
                    ma.libraryLoader.closeDetail();
                    ma.toast("Smart playlist deleted");
                }).setNegativeButton("Cancel", null).show();
    }

    // ---------- editor ----------
    private static int next(String[] a, String cur) { int i = Arrays.asList(a).indexOf(cur); return (i + 1) % a.length; }

    void edit(SmartRules.Rule src) { edit(src, src != null && !src.builtin ? src.name : null); }

    /** [oldName]: the saved list being edited (null for a new one); [src] may hold unsaved edits. */
    void edit(SmartRules.Rule src, final String oldName) {
        final SmartRules.Rule r = new SmartRules.Rule();
        if (src != null && !src.builtin) {
            r.name = src.name; r.any = src.any; r.limit = src.limit; r.sort = src.sort;
            for (SmartRules.Cond c : src.conds) r.add(c.field, c.op, c.value);
        } else {
            r.sort = "title";
            r.add(SmartRules.YEAR, SmartRules.GT, "2000");
        }
        ScrollView sv = new ScrollView(ma);
        final LinearLayout box = new LinearLayout(ma);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), kit.dp(4));
        sv.addView(box);
        final EditText name = kit.input("Name");
        name.setSingleLine(true);
        Tr.raw(name).setText(r.name);
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            r.name = name.getText().toString();
            box.removeAllViews();
            box.addView(name);
            TextView match = kit.pill(r.any ? "Songs that match ANY rule" : "Songs that match ALL rules", true);
            match.setOnClickListener(v -> { r.any = !r.any; render[0].run(); });
            LinearLayout.LayoutParams ml = kit.lp(MainActivity.WC, MainActivity.WC, 0); ml.setMargins(0, kit.dp(12), 0, kit.dp(6));
            box.addView(match, ml);
            for (int i = 0; i < r.conds.size(); i++) {
                final SmartRules.Cond c = r.conds.get(i);
                LinearLayout row = new LinearLayout(ma);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(kit.dp(10), kit.dp(8), kit.dp(10), kit.dp(8));
                row.setBackground(kit.round(MainActivity.CARD2, Ui.MEDIUM));
                LinearLayout pills = new LinearLayout(ma);
                int fi = Arrays.asList(SmartRules.FIELDS).indexOf(c.field);
                TextView f = kit.pill(SmartRules.FIELD_LABELS[Math.max(0, fi)], false);
                f.setOnClickListener(v -> {
                    r.name = name.getText().toString();
                    c.field = SmartRules.FIELDS[next(SmartRules.FIELDS, c.field)];
                    c.op = SmartRules.opsFor(c.field)[0];
                    c.value = SmartRules.FAV.equals(c.field) ? "yes" : "";
                    render[0].run();
                });
                pills.addView(f);
                TextView o = kit.pill(SmartRules.opLabel(c.field, c.op), false);
                o.setOnClickListener(v -> { r.name = name.getText().toString(); String[] ops = SmartRules.opsFor(c.field); c.op = ops[next(ops, c.op)]; render[0].run(); });
                LinearLayout.LayoutParams ol = kit.lp(MainActivity.WC, MainActivity.WC, 0); ol.setMarginStart(kit.dp(6));
                pills.addView(o, ol);
                row.addView(pills);
                LinearLayout vr = new LinearLayout(ma);
                vr.setGravity(android.view.Gravity.CENTER_VERTICAL);
                if (SmartRules.FAV.equals(c.field)) {
                    TextView yn = kit.pill(SmartRules.isNo(c.value) ? "No" : "Yes", true);
                    yn.setOnClickListener(v -> { r.name = name.getText().toString(); c.value = SmartRules.isNo(c.value) ? "yes" : "no"; render[0].run(); });
                    vr.addView(yn);
                    vr.addView(new View(ma), kit.lp(0, 1, 1));
                } else {
                    EditText val = kit.input(SmartRules.numeric(c.field) ? "Number" : "Text");
                    val.setSingleLine(true);
                    if (SmartRules.numeric(c.field)) val.setInputType(InputType.TYPE_CLASS_NUMBER);
                    Tr.raw(val).setText(c.value);
                    val.addTextChangedListener(new android.text.TextWatcher() {
                        public void beforeTextChanged(CharSequence s, int a, int b, int cc) {}
                        public void onTextChanged(CharSequence s, int a, int b, int cc) {}
                        public void afterTextChanged(android.text.Editable s) { c.value = s.toString(); }
                    });
                    vr.addView(val, kit.lp(0, MainActivity.WC, 1));
                }
                if (r.conds.size() > 1) {
                    TextView rm = kit.pill("Remove", false);
                    rm.setOnClickListener(v -> { r.name = name.getText().toString(); r.conds.remove(c); render[0].run(); });
                    vr.addView(rm);
                }
                row.addView(vr);
                LinearLayout.LayoutParams rl = kit.lp(MainActivity.MP, MainActivity.WC, 0); rl.bottomMargin = kit.dp(8);
                box.addView(row, rl);
            }
            if (r.conds.size() < MAX_CONDS) {
                TextView add = kit.pill("+  Add a rule", false);
                add.setTextColor(MainActivity.ACCENT);
                add.setOnClickListener(v -> { r.name = name.getText().toString(); r.add(SmartRules.GENRE, SmartRules.HAS, ""); render[0].run(); });
                box.addView(add, kit.lp(MainActivity.WC, MainActivity.WC, 0));
            }
            int si = Math.max(0, Arrays.asList(SmartRules.SORTS).indexOf(r.sort));
            TextView sort = kit.pill(SmartRules.SORT_LABELS[si], false);
            sort.setOnClickListener(v -> { r.name = name.getText().toString(); r.sort = SmartRules.SORTS[(si + 1) % SmartRules.SORTS.length]; render[0].run(); });
            LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.setMargins(0, kit.dp(12), 0, 0);
            box.addView(kit.text("Order", Ui.TEXT_SMALL, MainActivity.SUB, false), sl);
            box.addView(sort, kit.lp(MainActivity.WC, MainActivity.WC, 0));
            final EditText limit = kit.input("Most songs (empty = all)");
            limit.setSingleLine(true);
            limit.setInputType(InputType.TYPE_CLASS_NUMBER);
            Tr.raw(limit).setText(r.limit > 0 ? String.valueOf(r.limit) : "");
            limit.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int cc) {}
                public void onTextChanged(CharSequence s, int a, int b, int cc) {}
                public void afterTextChanged(android.text.Editable s) { r.limit = AlbumModel.num(s.toString()); }
            });
            box.addView(limit);
            if (Tr.on) Tr.tree(box);
        };
        render[0].run();
        ma.new SBuilder(ma).setTitle(oldName == null ? "New smart playlist" : "Edit smart playlist")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    r.name = name.getText().toString().trim();
                    String err = validate(r, SmartRules.all(ma), oldName);
                    if (err != null) { ma.toast(err); edit(r, oldName); return; }   // keep what was typed
                    List<SmartRules.Rule> all = SmartRules.all(ma);
                    if (oldName != null && !oldName.equals(r.name)) { SmartRules.Rule o = SmartRules.find(all, oldName); if (o != null) all.remove(o); }
                    SmartRules.upsert(all, r);
                    SmartRules.saveUser(ma, all);
                    open(r);
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Pure: why a rule can't be saved, or null. */
    static String validate(SmartRules.Rule r, List<SmartRules.Rule> all, String oldName) {
        if (r.name == null || r.name.trim().isEmpty()) return "Give it a name";
        SmartRules.Rule same = SmartRules.find(all, r.name.trim());
        if (same != null && same.builtin) return "That name is taken by a built-in list";
        if (same != null && !r.name.trim().equals(oldName)) return "A smart playlist with that name exists";
        if (r.conds.isEmpty()) return "Add at least one rule";
        for (SmartRules.Cond c : r.conds)
            if (SmartRules.numeric(c.field) && c.value.trim().isEmpty()) return "Fill in a number for every rule";
        return null;
    }
}
