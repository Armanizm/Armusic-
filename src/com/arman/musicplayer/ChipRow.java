package com.arman.musicplayer;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * v15.3: the row of small Now Playing pills (15s, Bookmark, Drive, A-B, Sleep timer, Lyrics, speed).
 * Off (wrap == false) it behaves like the old single horizontal row inside its scroller: children keep
 * their own margins and the content is centred when it is narrower than the viewport.
 * On (wrap == true, used inside the slim glass panel) it never gets wider than the space it is given:
 * gaps shrink first, and if the pills still don't fit they flow onto a second (third...) centred line,
 * balanced so the lines have similar widths. Nothing is ever clipped. RTL is mirrored.
 */
final class ChipRow extends ViewGroup {
    boolean wrap;
    int gapH, gapV, minGap;
    // laid-out line starts (child indices) and per-line widths/heights, rebuilt on every measure
    int[] lineStart = new int[0], lineW = new int[0], lineH = new int[0];
    int lines;
    int contentW;

    ChipRow(Context c, int gapH, int gapV, int minGap) {
        super(c);
        this.gapH = gapH; this.gapV = gapV; this.minGap = minGap;
    }

    void setWrap(boolean w) {
        if (wrap == w) return;
        wrap = w;
        requestLayout();
    }

    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof MarginLayoutParams; }
    @Override protected ViewGroup.LayoutParams generateDefaultLayoutParams() { return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT); }
    @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p);
    }
    @Override public ViewGroup.LayoutParams generateLayoutParams(android.util.AttributeSet attrs) { return new MarginLayoutParams(getContext(), attrs); }

    int mStart(View c) { ViewGroup.LayoutParams p = c.getLayoutParams(); return p instanceof MarginLayoutParams ? Math.max(0, ((MarginLayoutParams) p).getMarginStart()) : 0; }
    int mEnd(View c) { ViewGroup.LayoutParams p = c.getLayoutParams(); return p instanceof MarginLayoutParams ? Math.max(0, ((MarginLayoutParams) p).getMarginEnd()) : 0; }

    /** Splits visible children into lines no wider than limit (with the given gap); returns the line count. */
    int split(int limit, int gap, boolean store) {
        int n = getChildCount();
        int cnt = 0, cur = 0, curH = 0, first = -1;
        if (store && lineStart.length < n + 1) { lineStart = new int[n + 1]; lineW = new int[n + 1]; lineH = new int[n + 1]; }
        for (int i = 0; i < n; i++) {
            View c = getChildAt(i);
            if (c == null || c.getVisibility() == GONE) continue;
            int w = c.getMeasuredWidth(), h = c.getMeasuredHeight();
            if (first < 0) {   // first child of a line
                first = i; cur = w; curH = h;
                if (store) lineStart[cnt] = i;
            } else if (cur + gap + w <= limit) {
                cur += gap + w; curH = Math.max(curH, h);
            } else {
                if (store) { lineW[cnt] = cur; lineH[cnt] = curH; }
                cnt++;
                first = i; cur = w; curH = h;
                if (store) lineStart[cnt] = i;
            }
        }
        if (first >= 0) {
            if (store) { lineW[cnt] = cur; lineH[cnt] = curH; }
            cnt++;
        }
        if (store) { lines = cnt; lineStart[cnt] = n; }
        return cnt;
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int n = getChildCount();
        int padH = getPaddingLeft() + getPaddingRight(), padV = getPaddingTop() + getPaddingBottom();
        int childSpecW = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int vis = 0, sum = 0, sumM = 0, maxW = 0, maxH = 0;
        for (int i = 0; i < n; i++) {
            View c = getChildAt(i);
            if (c == null || c.getVisibility() == GONE) continue;
            c.measure(childSpecW, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            vis++;
            sum += c.getMeasuredWidth();
            sumM += mStart(c) + mEnd(c);
            maxW = Math.max(maxW, c.getMeasuredWidth());
            maxH = Math.max(maxH, c.getMeasuredHeight());
        }
        int mode = MeasureSpec.getMode(wSpec), size = MeasureSpec.getSize(wSpec);
        if (!wrap || mode == MeasureSpec.UNSPECIFIED) {
            // old behaviour: one line, children's own margins
            contentW = sum + sumM;
            lines = vis > 0 ? 1 : 0;
            int w = contentW + padH;
            if (mode == MeasureSpec.EXACTLY) w = size;
            else if (mode == MeasureSpec.AT_MOST && !wrap) w = Math.max(w, 0);
            setMeasuredDimension(resolveSize(w, wSpec), resolveSize(maxH + padV, hSpec));
            return;
        }
        int avail = Math.max(0, size - padH);
        int gap = gapH;
        // 1. try one line, shrinking the gap down to minGap before wrapping
        if (vis > 1 && sum + gap * (vis - 1) > avail) {
            int g = (avail - sum) / (vis - 1);
            if (g >= minGap) gap = g; else gap = gapH;
        }
        if (vis > 1 && gap != gapH && sum + gap * (vis - 1) <= avail) {
            gapUsed = gap;
            split(Integer.MAX_VALUE, gap, true);
        } else {
            gapUsed = gapH;
            int limit = Math.max(avail, maxW);   // a single pill wider than the panel still gets its own line
            int k = split(limit, gapH, false);
            // 2. balance: the narrowest limit that keeps the same number of lines
            int lo = maxW, hi = limit;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (split(mid, gapH, false) <= k) hi = mid; else lo = mid + 1;
            }
            split(lo, gapH, true);
        }
        int h = 0, w = 0;
        for (int l = 0; l < lines; l++) { h += lineH[l]; w = Math.max(w, lineW[l]); }
        if (lines > 1) h += gapV * (lines - 1);
        contentW = w;
        int mw = mode == MeasureSpec.EXACTLY ? size : Math.min(size, w + padH);
        setMeasuredDimension(mw, resolveSize(h + padV, hSpec));
    }
    int gapUsed;

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int padL = getPaddingLeft(), padR = getPaddingRight();
        int inner = width - padL - padR;
        int n = getChildCount();
        if (!wrap || lines == 0 || lineStart.length < lines + 1) {
            int lineHt = b - t - getPaddingTop() - getPaddingBottom();
            int x = Math.max(0, (inner - contentW) / 2);   // centred when narrower than the scroller
            for (int i = 0; i < n; i++) {
                View c = getChildAt(i);
                if (c == null || c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                x += mStart(c);
                int left = rtl ? padL + inner - x - cw : padL + x;
                int top = getPaddingTop() + Math.max(0, (lineHt - ch) / 2);
                c.layout(left, top, left + cw, top + ch);
                x += cw + mEnd(c);
            }
            return;
        }
        int y = getPaddingTop();
        for (int ln = 0; ln < lines; ln++) {
            int x = Math.max(0, (inner - lineW[ln]) / 2);
            int end = lineStart[ln + 1];
            for (int i = lineStart[ln]; i < end && i < n; i++) {
                View c = getChildAt(i);
                if (c == null || c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                int left = rtl ? padL + inner - x - cw : padL + x;
                int top = y + (lineH[ln] - ch) / 2;
                c.layout(left, top, left + cw, top + ch);
                x += cw + gapUsed;
            }
            y += lineH[ln] + gapV;
        }
    }
}
