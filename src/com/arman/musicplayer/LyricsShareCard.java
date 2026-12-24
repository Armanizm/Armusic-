package com.arman.musicplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.arman.musicplayer.LookPrefs.MP;
import static com.arman.musicplayer.LookPrefs.WC;
import static com.arman.musicplayer.LookPrefs.calm;
import static com.arman.musicplayer.LookPrefs.pref;
import static com.arman.musicplayer.LookPrefs.clamp;

/** Lyrics share card image. (Moved from V15 in v17.9, code unchanged.) */
final class LyricsShareCard {
    private LyricsShareCard() {}

    // =====================================================================
    // 6. Lyrics share card
    // =====================================================================

    static void shareLyrics(final MainActivity a, final PlayerService.Track t, final List<String> lines, int preselect) {
        if (t == null || lines.isEmpty()) { a.toast("No lyrics to share yet"); return; }
        if (Build.VERSION.SDK_INT < 29) { a.toast("Sharing needs Android 10 or newer"); return; }
        final int max = Math.min(lines.size(), 300);
        final String[] items = new String[max];
        final boolean[] checked = new boolean[max];
        for (int i = 0; i < max; i++) items[i] = lines.get(i);
        if (preselect >= 0 && preselect < max) {
            checked[preselect] = true;
            if (preselect + 1 < max) checked[preselect + 1] = true;
        } else { checked[0] = true; }
        android.app.AlertDialog d = a.new SBuilder(a).setTitle(Tr.t("Pick up to 6 lines"))
                .setMultiChoiceItems(items, checked, (x, w, on) -> checked[w] = on)
                .setPositiveButton(Tr.t("Share card"), (x, w) -> {
                    List<String> pick = new ArrayList<>();
                    for (int i = 0; i < max; i++) if (checked[i]) pick.add(items[i]);
                    if (pick.isEmpty()) { a.toast("Pick at least one line"); return; }
                    if (pick.size() > 6) { a.toast("Only the first 6 lines fit on the card"); pick = new ArrayList<>(pick.subList(0, 6)); }
                    final List<String> fp = pick;
                    ImageLoader.get(a, t.art, 360, bmp -> renderAndShare(a, t, fp, bmp));
                })
                .setNegativeButton(Tr.t("Cancel"), null).create();
        d.show();
    }

    static void renderAndShare(MainActivity a, PlayerService.Track t, List<String> lines, Bitmap cover) {
        try {
            int base = cover != null ? MainActivity.dominantColor(cover) : MainActivity.ACCENT;
            int top = MainActivity.blend(base, 0xFF000000, 0.15f), bottom = MainActivity.blend(base, 0xFF000000, 0.78f);
            final int W = 1080, pad = 84;
            TextPaint lp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            lp.setColor(Color.WHITE);
            lp.setTextSize(62);
            lp.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            StaticLayout body = StaticLayout.Builder.obtain(TextUtils.join("\n", lines), 0, TextUtils.join("\n", lines).length(), lp, W - pad * 2)
                    .setLineSpacing(14f, 1f).build();
            int thumb = 168, headH = thumb + 70;
            int H = pad + headH + body.getHeight() + 70 + 60 + pad;
            H = Math.max(H, 1080);
            Bitmap bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setShader(new LinearGradient(0, 0, W * 0.3f, H, top, bottom, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, g);
            Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
            shine.setShader(new RadialGradient(W * 0.85f, H * 0.1f, W * 0.7f, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, shine);
            // glass panel behind the words
            Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
            panel.setColor(0x1FFFFFFF);
            RectF pr = new RectF(pad / 2f, pad / 2f, W - pad / 2f, H - pad / 2f);
            c.drawRoundRect(pr, 56, 56, panel);
            Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
            edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(3);
            edge.setShader(new LinearGradient(pr.left, pr.top, pr.right, pr.bottom, 0x88FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(pr, 56, 56, edge);
            float y = pad + 20;
            if (cover != null) {
                Bitmap sc = Bitmap.createScaledBitmap(cover, thumb, thumb, true);
                Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG);
                ip.setShader(new android.graphics.BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                c.save(); c.translate(pad, y);
                c.drawRoundRect(new RectF(0, 0, thumb, thumb), 28, 28, ip);
                c.restore();
            }
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE); tp.setTextSize(44);
            tp.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            float tx = pad + (cover != null ? thumb + 36 : 0);
            float avail = W - pad - tx;
            CharSequence title = TextUtils.ellipsize(t.title == null ? "" : t.title, tp, avail, TextUtils.TruncateAt.END);
            c.drawText(title, 0, title.length(), tx, y + 70, tp);
            TextPaint ap = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            ap.setColor(0xCCFFFFFF); ap.setTextSize(36);
            CharSequence artist = TextUtils.ellipsize(t.artist == null ? "" : t.artist, ap, avail, TextUtils.TruncateAt.END);
            c.drawText(artist, 0, artist.length(), tx, y + 124, ap);
            y += headH;
            c.save(); c.translate(pad, y);
            body.draw(c);
            c.restore();
            TextPaint fp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            fp.setColor(0x99FFFFFF); fp.setTextSize(30);
            fp.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            fp.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Armusic", W - pad, H - pad, fp);

            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "armusic-lyrics-" + System.currentTimeMillis() + ".png");
            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png");
            cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Armusic");
            android.net.Uri u = a.getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (u == null) { a.toast("Couldn't save the picture"); return; }
            try (java.io.OutputStream os = a.getContentResolver().openOutputStream(u)) { bm.compress(Bitmap.CompressFormat.PNG, 100, os); }
            bm.recycle();
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
            i.setType("image/png");
            i.putExtra(android.content.Intent.EXTRA_STREAM, u);
            i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(android.content.Intent.createChooser(i, Tr.t("Share lyrics")));
        } catch (Throwable e) { AppLog.w("lyrics card", e); a.toast("Couldn't share"); }
    }
}
