package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;
import android.widget.ImageView;

/**
 * v22.3: cover art with a fixed size. Swapping the placeholder for the cover used to ask the whole list for a new
 * layout pass (the two pictures have different sizes), once per row while scrolling. With an exact width and height
 * nothing around it can move, so a picture change only redraws. Any other change (padding, size) still lays out.
 */
class ArtView extends ImageView {
    private boolean swapping;

    ArtView(Context c) { super(c); }

    private boolean fixedSize() {
        ViewGroup.LayoutParams p = getLayoutParams();
        return p != null && p.width > 0 && p.height > 0 && isLaidOut();
    }

    @Override public void requestLayout() {
        if (swapping && fixedSize()) { invalidate(); return; }
        super.requestLayout();
    }

    @Override public void setImageBitmap(Bitmap bm) { swapping = true; try { super.setImageBitmap(bm); } finally { swapping = false; } }
    @Override public void setImageDrawable(Drawable d) { swapping = true; try { super.setImageDrawable(d); } finally { swapping = false; } }
    @Override public void setImageResource(int id) { swapping = true; try { super.setImageResource(id); } finally { swapping = false; } }
}
