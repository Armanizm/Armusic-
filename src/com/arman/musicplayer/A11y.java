package com.arman.musicplayer;

import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * v19.0 Accessibility for views that work by swiping or dragging. TalkBack users can't swipe a view (their swipes
 * move the focus), so each such view also offers the same thing as a named action in TalkBack's actions menu.
 */
final class A11y {
    private A11y() {}

    static final int ACT_NEXT = 0x7f0a1001, ACT_PREV = 0x7f0a1002;   // app-private ids for the custom actions

    /** Adds "Next song" / "Previous song" actions to a view whose swipe skips songs. */
    static void songActions(View v, Runnable next, Runnable prev) {
        if (v == null) return;
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (PlayerService.current() == null) return;
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACT_NEXT, Tr.t("Next song")));
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACT_PREV, Tr.t("Previous song")));
            }
            @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                if (action == ACT_NEXT && next != null) { next.run(); return true; }
                if (action == ACT_PREV && prev != null) { prev.run(); return true; }
                return super.performAccessibilityAction(host, action, args);
            }
        });
    }

    /** Pure: the seek position after one accessibility "scroll" step (5% of the song), kept within 0..1. */
    static float step(float at, boolean forward) {
        float f = at + (forward ? 0.05f : -0.05f);
        return Math.max(0f, Math.min(1f, f));
    }
}
