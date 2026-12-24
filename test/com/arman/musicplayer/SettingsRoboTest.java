package com.arman.musicplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** v20.3: the redesigned Settings on Robolectric: every item placed in order, EN | فا toggle, language search, merged colour switch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class SettingsRoboTest {
    ActivityController<MainActivity> ac;

    SharedPreferences ui() { return ApplicationProvider.getApplicationContext().getSharedPreferences("ui", Context.MODE_PRIVATE); }

    MainActivity start(String lang) {
        ui().edit().putString("lang", lang).putBoolean(FirstRun.DONE, true).commit();
        ac = Robolectric.buildActivity(MainActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        MainActivity a = ac.get();
        a.settingsScreen.openSettings();
        shadowOf(Looper.getMainLooper()).idle();
        return a;
    }

    @After public void tearDown() {
        try { if (ac != null) ac.pause().stop().destroy(); } catch (Throwable ignored) { }
        Tr.on = false;
    }

    static int indexIn(LinearLayout col, View v) {
        // position of v inside col as (card index * 1000 + index inside the card)
        View child = v;
        ViewGroup p = (ViewGroup) v.getParent();
        while (p != null && p != col) { child = p; p = (ViewGroup) p.getParent(); }
        if (p == null) return -1;
        int card = col.indexOfChild(child);
        return card * 1000 + ((ViewGroup) child).indexOfChild(v);
    }

    @Test public void everyItemSitsOnItsPageInOrder() {
        MainActivity a = start("en");
        SetUi S = a.setUi;
        assertEquals(7, S.pages.length);
        assertTrue("never built: " + S.missing, S.missing.isEmpty());
        assertTrue("not in the layout: " + S.unplaced, S.unplaced.isEmpty());
        for (int p = 0; p < SettingsLayout.SECTIONS.length; p++) {
            int last = -1;
            for (String[] sec : SettingsLayout.SECTIONS[p]) for (int i = 1; i < sec.length; i++) {
                int at = indexIn(S.cols[p], S.items.get(sec[i]));
                assertTrue(sec[i] + " is not on page " + SettingsLayout.PAGES[p], at >= 0);
                assertTrue(sec[i] + " is out of order", at > last);
                last = at;
            }
        }
        assertEquals(7, S.catList.getChildCount());
    }

    @Test public void persianBuildsToo() {
        MainActivity a = start("fa");
        assertTrue(a.setUi.missing.isEmpty());
        assertTrue(a.setUi.unplaced.isEmpty());
    }

    @Test public void languageToggleSavesAndRecreates() {
        MainActivity a = start("en");
        View fa = a.setUi.langToggle.findViewWithTag("lang:fa");
        assertNotNull(fa);
        assertEquals("EN", String.valueOf(((TextView) a.setUi.langToggle.findViewWithTag("lang:en")).getText()));
        int before = SetUi.langSwitches;
        a.setUi.langToggle.findViewWithTag("lang:en").performClick();   // current language: nothing happens
        assertEquals(before, SetUi.langSwitches);
        fa.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("fa", ui().getString("lang", "en"));
        assertEquals(before + 1, SetUi.langSwitches);
    }

    @Test public void searchFindsLanguage() {
        MainActivity a = start("fa");
        a.setUi.filter("زبان");
        assertTrue(firstResult(a).contains("EN | فا"));
        a.setUi.filter("");
        tearDown();
        MainActivity b = start("en");
        b.setUi.filter("language");
        assertTrue(firstResult(b).contains("EN | فا"));
    }

    static String firstResult(MainActivity a) {
        LinearLayout r = a.setUi.results;
        assertEquals(View.VISIBLE, r.getVisibility());
        assertTrue(r.getChildCount() > 0);
        StringBuilder sb = new StringBuilder();
        collect(r.getChildAt(0), sb);
        return sb.toString();
    }

    static void collect(View v, StringBuilder sb) {
        if (v instanceof TextView) sb.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), sb);
    }

    @Test public void mergedColourSwitchKeepsOldValues() {
        SharedPreferences p = ui();
        p.edit().clear().commit();
        assertTrue(SettingsLayout.coverColorsOn(p));                                  // fresh install: on
        p.edit().putBoolean("artColors", false).putBoolean("coverTint", true).commit();
        assertTrue(SettingsLayout.coverColorsOn(p));
        assertFalse("reading must not change saved values", p.getBoolean("artColors", true));
        p.edit().putBoolean("artColors", true).putBoolean("coverTint", false).commit();
        assertTrue(SettingsLayout.coverColorsOn(p));
        assertFalse(p.getBoolean("coverTint", true));
        p.edit().putBoolean("artColors", false).putBoolean("coverTint", false).commit();
        assertFalse(SettingsLayout.coverColorsOn(p));
        SettingsLayout.setCoverColors(p, true);
        assertTrue(p.getBoolean("artColors", false) && p.getBoolean("coverTint", false));
        SettingsLayout.setCoverColors(p, false);
        assertFalse(p.getBoolean("artColors", true) || p.getBoolean("coverTint", true));
    }
}
