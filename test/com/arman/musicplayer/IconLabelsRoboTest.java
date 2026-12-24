package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * v18.3 accessibility: every clickable icon-only control (an ImageView, or a clickable box with no text inside)
 * has a spoken name for TalkBack, in English and in Persian. Walks every tab, Settings and the Now Playing views.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconLabelsRoboTest {
    ActivityController<MainActivity> ac;

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        Tr.on = false;
    }

    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    static boolean hasText(View v) {
        if (v instanceof TextView && !TextUtils.isEmpty(((TextView) v).getText())) return true;
        if (!TextUtils.isEmpty(v.getContentDescription())) return true;
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i))) return true; }
        return false;
    }

    static String name(View v) {
        String id = "";
        try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (Throwable ignored) { }
        View p = (View) (v.getParent() instanceof View ? v.getParent() : null);
        return v.getClass().getSimpleName() + id + " in " + (p == null ? "-" : p.getClass().getSimpleName() + (p.getParent() instanceof View ? "<" + ((View) p.getParent()).getClass().getSimpleName() : ""));
    }

    static void walk(View v, List<String> bad, boolean persian) {
        if (v.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) return;
        boolean clickable = (v.isClickable() || v.isLongClickable()) && !(v instanceof android.widget.AdapterView);   // lists: their rows carry text
        if (clickable && v.getImportantForAccessibility() != View.IMPORTANT_FOR_ACCESSIBILITY_NO && !hasText(v)
                && (v instanceof ImageView || v instanceof ViewGroup)) bad.add(name(v));
        CharSequence cd = v.getContentDescription();
        if (persian && clickable && v instanceof ImageView && cd != null && cd.length() > 0 && !AppRoboTest.hasPersian(cd)
                && Tr.fa().containsKey(cd.toString())) bad.add(name(v) + " untranslated: " + cd);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), bad, persian); }
    }

    List<String> scan(String lang) {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lang", lang).commit();
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        idle();
        MainActivity a = ac.get();
        List<String> bad = new ArrayList<>();
        View root = a.getWindow().getDecorView();
        for (int tab = 0; tab < 5; tab++) {
            try { a.showTab(tab); idle(); } catch (Throwable ignored) { break; }
            walk(root, bad, "fa".equals(lang));
        }
        try { a.settingsScreen.openSettings(); idle(); walk(root, bad, "fa".equals(lang)); } catch (Throwable ignored) { }
        List<String> uniq = new ArrayList<>();
        for (String b : bad) if (!uniq.contains(b)) uniq.add(b);
        return uniq;
    }

    @Test public void everyIconButtonHasALabelInEnglish() {
        List<String> bad = scan("en");
        assertTrue("icon-only controls without a label: " + bad, bad.isEmpty());
    }

    @Test public void everyIconButtonHasALabelInPersian() {
        List<String> bad = scan("fa");
        assertTrue("icon-only controls without a Persian label: " + bad, bad.isEmpty());
    }

    /** Every icon the app draws has a spoken name with a Persian translation (MoreUi.desc). */
    @Test public void everyIconDrawableHasATranslatedName() throws Exception {
        List<String> missing = new ArrayList<>();
        for (java.lang.reflect.Field f : R.drawable.class.getFields()) {
            String n = f.getName();
            if (!n.startsWith("ic_") || n.startsWith("ic_launcher") || n.equals("ic_note_dim")) continue;
            String d = MoreUi.desc(f.getInt(null));
            if (d == null) missing.add(n);
            else if (!Tr.fa().containsKey(d)) missing.add(n + " (\"" + d + "\" has no Persian)");
        }
        assertTrue("icons without a spoken name: " + missing, missing.isEmpty());
    }
}
