package com.arman.musicplayer;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class TagFixPlanTest {

    private static JSONObject audd(String title, String artist, String album, String date, boolean apple) throws Exception {
        JSONObject r = new JSONObject().put("title", title).put("artist", artist).put("album", album).put("release_date", date);
        if (apple) r.put("apple_music", new JSONObject()
                .put("genreNames", new org.json.JSONArray().put("Pop").put("Music"))
                .put("artwork", new JSONObject().put("url", "https://x/{w}x{h}bb.jpg")));
        return r;
    }

    @Test public void confidentCatalogueMatchIsTickedByDefault() throws Exception {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "content://media/1", "Track 01", "<unknown>", "Unknown album",
                audd("Blinding Lights", "The Weeknd", "After Hours", "2020-03-20", true));
        assertTrue(p.score >= TagFixPlan.CONFIDENT);
        assertTrue(p.selected);
        assertEquals("2020", p.neu[3]);
        assertEquals("Pop", p.neu[4]);
        assertEquals("https://x/200x200bb.jpg", p.cover);
        assertEquals("", p.cur[1]);   // "<unknown>" counts as empty
    }

    @Test public void bareMatchWithoutAlbumOrCatalogueIsUnticked() throws Exception {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "u", "AUD-2021", "", "", audd("Song", "Someone", "", "", false));
        assertTrue(TagFixPlan.matched(p));
        assertTrue(p.score < TagFixPlan.CONFIDENT);
        assertFalse(p.selected);
    }

    @Test public void noResultIsNotMatchedAndScoresZero() {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "u", "Track 3", "", "", null);
        assertFalse(TagFixPlan.matched(p));
        assertEquals(0, p.score);
        assertFalse(p.selected);
        assertEquals(0, TagFixPlan.score("", "A", "B", "2000", true, "x"));
    }

    @Test public void oldTitleSharingAWordRaisesScore() {
        int base = TagFixPlan.score("Hello", "Adele", "", "", false, "track_07");
        int boost = TagFixPlan.score("Hello", "Adele", "", "", false, "07 - hello (live)");
        assertEquals(base + 10, boost);
        assertFalse(TagFixPlan.sharesWord("12 34", "12 34"));   // numbers only never count
    }

    @Test public void diffListsOnlyChangedNonEmptyFields() throws Exception {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "u", "Hello", "Adele", "Unknown album", audd("Hello", "Adele", "25", "", false));
        List<TagFixPlan.Change> d = TagFixPlan.diff(p);
        assertEquals(1, d.size());
        assertEquals(2, d.get(0).field);
        assertEquals("", d.get(0).from);
        assertEquals("25", d.get(0).to);
    }

    @Test public void sameTagsMeanNoChangeAndNotTicked() throws Exception {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "u", "Hello", "Adele", "25", audd("Hello", "Adele", "25", "", false));
        assertTrue(TagFixPlan.diff(p).isEmpty());
        assertFalse(p.selected);
    }

    @Test public void valuesKeepCurrentWhereNothingFound() throws Exception {
        TagFixPlan.Proposal p = TagFixPlan.fromAudd(null, "u", "rec_01", "Me", "Mine", audd("Real", "Band", "", "", false));
        assertArrayEquals(new String[]{"Real", "Band", "Mine", "", ""}, TagFixPlan.values(p));
    }

    @Test public void selectAllSkipsRowsWithoutChange() throws Exception {
        TagFixPlan.Proposal a = TagFixPlan.fromAudd(null, "a", "x1", "", "", audd("A", "B", "C", "", true));
        TagFixPlan.Proposal same = TagFixPlan.fromAudd(null, "b", "A", "B", "C", audd("A", "B", "C", "", false));
        TagFixPlan.Proposal low = TagFixPlan.fromAudd(null, "c", "x2", "", "", audd("D", "E", "", "", false));
        List<TagFixPlan.Proposal> l = Arrays.asList(a, same, low);
        assertEquals(1, TagFixPlan.countSelected(l));
        TagFixPlan.selectAll(l, true);
        assertEquals(2, TagFixPlan.countSelected(l));
        assertFalse(same.selected);
        TagFixPlan.selectAll(l, false);
        assertEquals(0, TagFixPlan.countSelected(l));
        assertTrue(TagFixPlan.selected(l).isEmpty());
    }

    @Test public void batchesOfFive() {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < 12; i++) l.add(i);
        List<List<Integer>> b = TagFixPlan.batches(l, 5);
        assertEquals(3, b.size());
        assertEquals(5, b.get(0).size());
        assertEquals(Arrays.asList(10, 11), b.get(2));
        assertTrue(TagFixPlan.batches(new ArrayList<Integer>(), 5).isEmpty());
        assertTrue(TagFixPlan.batches(l, 0).isEmpty());
    }

    @Test public void lookupLimitKeepsOldCaps() {
        assertEquals(5, TagFixPlan.lookupLimit(false, 48));
        assertEquals(40, TagFixPlan.lookupLimit(true, 48));
        assertEquals(3, TagFixPlan.lookupLimit(true, 3));
    }

    @Test public void persianLabels() {
        assertEquals("در حال بررسی ۱۲ از ۴۸…", TagFixPlan.progress(12, 48, true));
        assertEquals("Checking 12 of 48…", TagFixPlan.progress(12, 48, false));
        assertEquals("اعمال روی ۴۲ آهنگ", TagFixPlan.applyLabel(42, true));
        assertEquals("۴۲ آهنگ اصلاح شد، ۲ خطا", TagFixPlan.summary(42, 2, true));
        assertEquals("1 song fixed", TagFixPlan.summary(1, 0, false));
        assertEquals("3 songs fixed, 1 error", TagFixPlan.summary(3, 1, false));
    }
}
