package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * v16.7: the song long-press menu shows a short main list and a "More…" item that opens everything else.
 * Pure logic so it can be unit tested: takes the item ids in the order the full menu has them today and
 * returns the main sheet ids (fixed order) and the More sheet ids (original order, untouched).
 */
final class MenuSplit {
    /** Play next, Add to queue, Add/Remove favorites, Add to playlist…, Lyrics, Share. */
    static final int[] MAIN = {1, 4, 2, 9, 5, 8};
    /** Context items that stay on the main sheet when they apply: Remove from this playlist, Mark as played/unplayed. */
    static final int[] CONTEXT = {10, 16};
    /** Id of the "More…" item; not used by any TrackMenu action. */
    static final int MORE_ID = 99;

    private MenuSplit() { }

    static boolean isMain(int id) { return contains(MAIN, id) || contains(CONTEXT, id); }

    /** result[0] = main ids (MAIN order, then CONTEXT order), result[1] = remaining ids in their original order. */
    static List<List<Integer>> split(List<Integer> fullOrder) {
        List<Integer> main = new ArrayList<>(), more = new ArrayList<>();
        for (int id : MAIN) if (fullOrder.contains(id)) main.add(id);
        for (int id : CONTEXT) if (fullOrder.contains(id)) main.add(id);
        for (Integer id : fullOrder) if (!isMain(id) && !more.contains(id)) more.add(id);
        List<List<Integer>> r = new ArrayList<>();
        r.add(main); r.add(more);
        return r;
    }

    private static boolean contains(int[] a, int v) { for (int x : a) if (x == v) return true; return false; }
}
