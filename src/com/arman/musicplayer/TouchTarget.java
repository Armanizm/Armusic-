package com.arman.musicplayer;

import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;

/**
 * v17.6: every tappable view gets at least a {@link Ui#TOUCH_MIN} dp touch area without changing how it looks.
 * Called from the {@link Touch} pass (after each layout) for small tappable views: an ancestor gets a touch delegate
 * that forwards taps in the grown rectangle to the small view. Taps on another tappable view still go to that view
 * (children get the touch first); where two grown areas overlap, the nearest view wins.
 */
final class TouchTarget {
    private TouchTarget() { }

    static void ensure(View v, float density) {
        int min = Math.round(Ui.TOUCH_MIN * density);
        int w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0 || (w >= min && h >= min)) return;
        View best = null; Rect bestR = null; int bestScore = -1;
        Object p = v.getParent();
        for (int depth = 0; p instanceof ViewGroup && depth < 4; depth++, p = ((View) p).getParent()) {
            ViewGroup g = (ViewGroup) p;
            // scroll containers and lists never consult a touch delegate: stop below them
            if (g instanceof ScrollView || g instanceof HorizontalScrollView || g instanceof AbsListView || g instanceof AdapterView) break;
            Rect r = new Rect(0, 0, w, h);
            try { g.offsetDescendantRectToMyCoords(v, r); } catch (Throwable t) { L.d("TouchTarget:off", t); break; }
            int[] e = Ui.touchRect(r.left, r.top, r.right, r.bottom, min, g.getWidth(), g.getHeight());
            Rect er = new Rect(e[0], e[1], e[2], e[3]);
            int score = Math.min(er.width(), min) + Math.min(er.height(), min);
            if (score > bestScore) { best = g; bestR = er; bestScore = score; }
            if (er.width() >= min && er.height() >= min) break;
        }
        if (best == null || bestR == null) return;
        TouchDelegate cur = best.getTouchDelegate();
        Hit hit;
        if (cur instanceof Hit) hit = (Hit) cur;
        else if (cur == null) { hit = new Hit(best); best.setTouchDelegate(hit); }
        else return;   // someone else's delegate: leave it alone
        hit.put(v, bestR);
    }

    /** One delegate per ancestor, holding any number of small targets. */
    static final class Hit extends TouchDelegate {
        static final class Entry {
            final WeakReference<View> view; final Rect rect; TouchDelegate td;
            Entry(View v, Rect r) { view = new WeakReference<>(v); rect = new Rect(r); td = new TouchDelegate(rect, v); }
        }
        final ArrayList<Entry> entries = new ArrayList<>();
        Entry active;

        Hit(View host) { super(new Rect(), host); }

        void put(View v, Rect r) {
            for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
                Entry e = it.next();
                View ev = e.view.get();
                if (ev == null) { it.remove(); continue; }
                if (ev == v) {
                    if (!e.rect.equals(r)) { e.rect.set(r); if (active != e) e.td = new TouchDelegate(e.rect, v); }
                    return;
                }
            }
            entries.add(new Entry(v, r));
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int x = (int) ev.getX(), y = (int) ev.getY();
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                active = null;
                long bestD = Long.MAX_VALUE;
                for (Entry e : entries) {
                    View v = e.view.get();
                    if (v == null || !v.isShown() || !v.isEnabled() || !e.rect.contains(x, y)) continue;
                    long cx = e.rect.centerX() - x, cy = e.rect.centerY() - y, d = cx * cx + cy * cy;
                    if (d < bestD) { bestD = d; active = e; }
                }
            }
            Entry a = active;
            if (a == null) return false;
            boolean r = a.td.onTouchEvent(ev);
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) active = null;
            return r;
        }
    }
}
