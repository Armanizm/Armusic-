package com.arman.musicplayer;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Environment;
import android.widget.PopupMenu;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.arman.musicplayer.MainActivity.*;

import static com.arman.musicplayer.MainActivity.*;

/** In-app toast (snack) and the shared dialog styling. Moved out of MainActivity in v17.9 (code unchanged; MainActivity keeps thin delegates). */
final class DialogStyle {
    final MainActivity ma; final UiKit kit;

    DialogStyle(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    /** In-app snackbar pill in the app's colors; falls back to a system toast when a dialog has focus. */
    void toast(String s) {
        s = Tr.t(s);
        if (ma.rootFrame == null || !ma.hasWindowFocus() || ma.isFinishing()) { Toast.makeText(ma, s, Toast.LENGTH_SHORT).show(); return; }
        kit.ui.removeCallbacks(ma.snackHide);
        if (ma.snack != null && ma.snack.getParent() != null) ((ViewGroup) ma.snack.getParent()).removeView(ma.snack);
        TextView t = kit.text(s, Ui.TEXT_BODY, TXT, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMaxLines(3);
        t.setPadding(kit.dp(20), kit.dp(12), kit.dp(20), kit.dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD2); g.setCornerRadius(kit.dp(Ui.LARGE));
        g.setStroke(kit.dp(1), (ACCENT & 0x00FFFFFF) | 0x55000000);
        t.setBackground(g);
        t.setElevation(kit.dp(8));
        android.graphics.drawable.Drawable dot = kit.round(ACCENT, Ui.circle(10));
        dot.setBounds(0, 0, kit.dp(10), kit.dp(10));
        t.setCompoundDrawables(dot, null, null, null);
        t.setCompoundDrawablePadding(kit.dp(12));
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        l.setMargins(kit.dp(24), 0, kit.dp(24), kit.dp(ma.nowPlaying != null && ma.nowPlaying.getVisibility() == View.VISIBLE ? 40 : 160) + Edge.bottom);
        ma.rootFrame.addView(t, l);
        t.setAlpha(0f); t.setTranslationY(kit.dp(24)); t.setScaleX(0.92f); t.setScaleY(0.92f);
        t.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.3f)).start();
        t.setOnClickListener(v -> { kit.ui.removeCallbacks(ma.snackHide); ma.snackHide.run(); });
        ma.snack = t;
        kit.ui.postDelayed(ma.snackHide, Math.max(2200, Math.min(4500, s.length() * 60)));
    }
    void styleDialog(android.app.AlertDialog d) {
        android.view.Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(GlassStyle.glassOn(ma) ? GlassStyle.glass(ma, CARD, Ui.LARGE) :
                kit.round(CARD, Ui.LARGE), kit.dp(18), kit.dp(12), kit.dp(18), kit.dp(12)));
        w.setDimAmount(0.6f);
        GlassStyle.blurBehind(ma, w);
        int sw = Rotation.sheetWidthPx(ma);   // v16.8: at most ~560 dp wide in landscape / on tablets
        if (sw > 0) w.setLayout(sw, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        int tid = ma.getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = tid != 0 ? w.findViewById(tid) : null;
        if (title != null) { title.setTextColor(TXT); Fonts.weight(title, Ui.W_BOLD); }
        TextView msg = w.findViewById(android.R.id.message);
        if (msg != null) { msg.setTextColor(SUB); msg.setLineSpacing(kit.dp(2), 1f); }
        final android.app.AlertDialog dd = d;
        kit.ui.post(() -> { if (dd.getWindow() != null) Tr.tree(dd.getWindow().getDecorView()); });
        int[] which = {android.app.AlertDialog.BUTTON_POSITIVE, android.app.AlertDialog.BUTTON_NEGATIVE, android.app.AlertDialog.BUTTON_NEUTRAL};
        for (int k : which) {
            android.widget.Button b = d.getButton(k);
            if (b == null) continue;
            String l = String.valueOf(b.getText()).toLowerCase(java.util.Locale.ROOT);
            boolean danger = l.startsWith("delete") || l.startsWith("remove") || l.startsWith("reset") || l.startsWith("clear");
            b.setAllCaps(false);
            b.setTextSize(Ui.TEXT_LEAD);
            Fonts.weight(b, Ui.W_BOLD);
            if (k == android.app.AlertDialog.BUTTON_POSITIVE) {
                b.setTextColor(ON_ACC);
                if (danger) b.setBackground(kit.round(DANGER, Ui.PILL)); else b.setBackground(kit.gradient(Ui.PILL));
                b.setPadding(kit.dp(20), 0, kit.dp(20), 0);
                ViewGroup.LayoutParams blp = b.getLayoutParams();
                if (blp instanceof ViewGroup.MarginLayoutParams) { ((ViewGroup.MarginLayoutParams) blp).setMarginStart(kit.dp(8)); b.setLayoutParams(blp); }
            } else b.setTextColor(k == android.app.AlertDialog.BUTTON_NEGATIVE ? SUB : ACCENT);
        }
        View dv = w.getDecorView();
        Touch.watch(dv);   // v16.9: dialog buttons and rows ripple too
        dv.setAlpha(0f); dv.setScaleX(0.9f); dv.setScaleY(0.9f);
        dv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
    }
}
