package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** v16.7: song long-press menu = short main sheet + "More…" with everything else in today's order. */
public class MenuSplitTest {
    // TrackMenu ids: 1 Play next, 4 Add to queue, 2 Favorites, 9 Add to playlist…, 5 Lyrics, 8 Share,
    // 10 Remove from this playlist, 16 Mark as played/unplayed, the rest go to More.

    /** Full order of a local song inside a playlist, as the v16.6 sheet sorted it. */
    static final List<Integer> LOCAL_IN_PLAYLIST = Arrays.asList(
            1, 4, 25, 20, 22, 2, 9, 10, 5, 13, 14, 6, 24, 8, 12, 21, 23, 15, 18, 19, 7, 11);

    @Test public void localSongMainAndMore() {
        List<List<Integer>> p = MenuSplit.split(LOCAL_IN_PLAYLIST);
        assertEquals(Arrays.asList(1, 4, 2, 9, 5, 8, 10), p.get(0));
        assertEquals(Arrays.asList(25, 20, 22, 13, 14, 6, 24, 12, 21, 23, 15, 18, 19, 7, 11), p.get(1));
    }

    @Test public void nothingLostNothingDoubled() {
        List<List<Integer>> p = MenuSplit.split(LOCAL_IN_PLAYLIST);
        assertEquals(LOCAL_IN_PLAYLIST.size(), p.get(0).size() + p.get(1).size());
        for (int id : LOCAL_IN_PLAYLIST) assertTrue(p.get(0).contains(id) ^ p.get(1).contains(id));
    }

    @Test public void onlineSongHasNoShareSoMainIsShorter() {
        // Deezer preview: Full song in… (11) first, no local-only items
        List<Integer> deezer = Arrays.asList(11, 1, 4, 25, 20, 22, 2, 9, 5, 21, 23, 15, 18, 3);
        List<List<Integer>> p = MenuSplit.split(deezer);
        assertEquals(Arrays.asList(1, 4, 2, 9, 5), p.get(0));
        assertEquals(Arrays.asList(11, 25, 20, 22, 21, 23, 15, 18, 3), p.get(1));
    }

    @Test public void podcastKeepsMarkPlayedOnMain() {
        List<Integer> ep = Arrays.asList(1, 16, 17, 4, 25, 20, 22, 2, 9, 5, 21, 15, 18, 3, 11);
        List<List<Integer>> p = MenuSplit.split(ep);
        assertEquals(Arrays.asList(1, 4, 2, 9, 5, 16), p.get(0));
        assertEquals(Arrays.asList(17, 25, 20, 22, 21, 15, 18, 3, 11), p.get(1));
    }

    @Test public void liveRadioHasNothingForMore() {
        List<List<Integer>> p = MenuSplit.split(Arrays.asList(1, 4, 2));
        assertEquals(Arrays.asList(1, 4, 2), p.get(0));
        assertTrue(p.get(1).isEmpty());
    }

    @Test public void moreIdIsFree() {
        assertFalse(MenuSplit.isMain(MenuSplit.MORE_ID));
        for (int id = 1; id <= 25; id++) assertTrue(id != MenuSplit.MORE_ID);
        assertTrue(MenuSplit.isMain(10));
        assertTrue(MenuSplit.isMain(16));
        assertFalse(MenuSplit.isMain(7));   // Delete from phone stays in More
    }
}
