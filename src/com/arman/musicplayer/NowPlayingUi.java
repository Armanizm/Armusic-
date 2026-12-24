package com.arman.musicplayer;

import android.annotation.SuppressLint;
import android.Manifest;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Now-playing screen: artwork, backdrop, visualizer, sleep timer, bookmarks, open/close.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class NowPlayingUi {
    LiquidIsland liquid;   // v21.0 test
    final MainActivity ma; final UiKit kit;

    NowPlayingUi(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; }

    // v16.8 landscape: the cover moves into a left pane, title/seek/controls/actions stay in the scrolling column
    LinearLayout npCol;
    FrameLayout artPane;
    View npHint;
    LinearLayout.LayoutParams sqPortraitLp;
    int sqIndex = 1;
    boolean twoPane;

    /** Square cover pane, sized to the height it gets but never more than half the width. */
    static final class ArtPane extends FrameLayout {
        ArtPane(android.content.Context c) { super(c); }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            int W = View.MeasureSpec.getSize(wSpec), H = View.MeasureSpec.getSize(hSpec);
            int pl = getPaddingLeft(), pr = getPaddingRight(), pt = getPaddingTop(), pb = getPaddingBottom();
            int s = LandLayout.coverSide((int) (W * 0.5f) - pl - pr, H - pt - pb, 1f);
            int cs = View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() != View.GONE) ch.measure(cs, cs);
            }
            setMeasuredDimension(s + pl + pr, H);
        }
    }

    /** Switches Now Playing between the portrait column (as before) and the two-pane landscape layout. */
    void applyPanes(boolean two) {
        View sq = ma.npSquare;
        if (npCol == null || artPane == null || sq == null || two == twoPane) return;
        twoPane = two;
        if (sq.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) sq.getParent()).removeView(sq);
        if (two) {
            artPane.addView(sq, new FrameLayout.LayoutParams(MainActivity.WC, MainActivity.WC, Gravity.CENTER));
            artPane.setVisibility(View.VISIBLE);
            if (npHint != null) npHint.setVisibility(View.GONE);   // the swipe/tap hint needs room the short screen hasn't got
        } else {
            artPane.setVisibility(View.GONE);
            npCol.addView(sq, Math.min(sqIndex, npCol.getChildCount()), sqPortraitLp);
            if (npHint != null) npHint.setVisibility(hintWanted() ? View.VISIBLE : View.GONE);
        }
        sq.setTranslationX(0);
        if (ma.rootFrame != null) Edge.reapply(ma, ma.rootFrame);
    }

    String noteFor(PlayerService.Track t) {
        if (t == null || t.uri == null) return "";
        try { return new JSONObject(ma.prefs.getString("notes", "{}")).optString(t.uri, ""); } catch (Exception e) { return ""; }
    }

    void editNote(PlayerService.Track t) {
        EditText in = kit.input("Write a note… (a memory, chords, who sent it)");
        in.setSingleLine(false); in.setMinLines(3);
        in.setText(noteFor(t));
        FrameLayout wrap = new FrameLayout(ma);
        wrap.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        wrap.addView(in);
        ma.new SBuilder(ma).setTitle("Note • " + t.title).setView(wrap)
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        JSONObject o = new JSONObject(ma.prefs.getString("notes", "{}"));
                        String v = in.getText().toString().trim();
                        if (v.isEmpty()) o.remove(t.uri); else o.put(t.uri, v);
                        ma.prefs.edit().putString("notes", o.toString()).apply();
                        ma.toast(v.isEmpty() ? "Note removed" : "Note saved");
                        ma.onPlayerChanged();
                    } catch (Exception ignored) { AppLog.w("NowPlayingUi/editNote", ignored); }
                }).setNegativeButton("Cancel", null).show();
    }

    void setBackdrop(String art) {
        if (ma.npBackdrop == null) return;
        boolean on = ma.prefs.getBoolean("blurBg", true);
        if (!on || art == null || "null".equals(art)) {
            ma.npBackdrop.animate().alpha(0f).setDuration(300).start();
            ma.npScrim.setVisibility(View.GONE);
            stopDrift();
            return;
        }
        ImageLoader.get(ma, art, 300, bmp -> {
            if (!art.equals(ma.lastArt) || bmp == null) { if (bmp == null) { ma.npBackdrop.animate().alpha(0f).start(); ma.npScrim.setVisibility(View.GONE); } return; }
            android.graphics.Bitmap b = bmp;
            if (Build.VERSION.SDK_INT < 31) {
                // cheap blur: shrink hard, then let the view scale it back up smoothly
                android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(bmp, 16, 16, true);
                b = android.graphics.Bitmap.createScaledBitmap(small, 160, 160, true);
            }
            final android.graphics.Bitmap fb = b;
            ma.npScrim.setVisibility(View.VISIBLE);
            ma.npBackdrop.animate().cancel();
            ma.npBackdrop.animate().alpha(0f).setDuration(ma.npBackdrop.getAlpha() > 0 ? 220 : 0).withEndAction(() -> {
                ma.npBackdrop.setImageBitmap(fb);
                ma.npBackdrop.animate().alpha(1f).setDuration(600).start();
            }).start();
            if (ma.nowPlaying != null && ma.nowPlaying.getVisibility() == View.VISIBLE) startDrift();
        });
    }

    /** Slow "breathing" zoom and drift of the blurred cover behind Now Playing. */
    Depth.Float3D float3d;
    void startFloat() { if (float3d != null) float3d.start(); }
    void stopFloat() { if (float3d != null) float3d.stop(); }

    void startDrift() {
        if (ma.npBackdrop == null || ma.npScrim.getVisibility() != View.VISIBLE || (ma.npDrift != null && ma.npDrift.isRunning())) return;
        ma.npDrift = android.animation.ValueAnimator.ofFloat(0f, 1f);
        ma.npDrift.setDuration(16000);
        ma.npDrift.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        ma.npDrift.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        ma.npDrift.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        ma.npDrift.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            float sc = 1.25f + 0.2f * f;
            ma.npBackdrop.setScaleX(sc); ma.npBackdrop.setScaleY(sc);
            float ox = float3d != null ? float3d.px : 0f, oy = float3d != null ? float3d.py : 0f;   // v24.6 parallax
            ma.npBackdrop.setTranslationX(kit.dp(30) * (float) Math.sin(f * Math.PI * 2) + ox);
            ma.npBackdrop.setTranslationY(kit.dp(20) * (float) Math.cos(f * Math.PI) + oy);
            ma.npBackdrop.setRotation(6f * f - 3f);
        });
        ma.npDrift.start();
    }

    void stopDrift() { if (ma.npDrift != null) { ma.npDrift.cancel(); ma.npDrift = null; } }

    void tintNowPlaying(String art) {
        if (ma.npRoot == null) return;
        setBackdrop(art);
        if (!ma.prefs.getBoolean("artColors", true) || art == null || "null".equals(art)) { ma.npRoot.setBackgroundColor(MainActivity.BG); return; }
        ImageLoader.get(ma, art, 900, bmp -> {
            if (!art.equals(ma.lastArt)) return;
            if (bmp == null) { ma.npRoot.setBackgroundColor(MainActivity.BG); return; }
            int c = MainActivity.dominantColor(bmp);
            int top = MainActivity.blend(c, MainActivity.BG, 0.45f), mid = MainActivity.blend(c, MainActivity.BG, 0.78f);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, mid, MainActivity.BG});
            ma.npRoot.setBackground(g);
        });
    }

    // v19.0: the artwork's touch listener feeds a swipe detector (tap/swipe handled there); TalkBack gets
    // next/previous as actions on the artwork instead.
    @SuppressLint("ClickableViewAccessibility")
    View buildNowPlaying() {
        final int slop = android.view.ViewConfiguration.get(ma).getScaledTouchSlop() * 2;
        FrameLayout np = new FrameLayout(ma) {
            float sx, sy; boolean dragging; android.view.VelocityTracker vt;
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); dragging = false;
                        if (vt != null) vt.recycle();
                        vt = android.view.VelocityTracker.obtain(); vt.addMovement(e);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (vt != null) vt.addMovement(e);
                        float dy = e.getRawY() - sy, dx = Math.abs(e.getRawX() - sx);
                        boolean atTop = ma.npScroll == null || ma.npScroll.getScrollY() <= 0;
                        if (atTop && dy > slop && dy > dx * 1.6f && (ma.npSeek == null || !ma.npSeek.isDragging())) { dragging = true; return true; }
                        break;
                }
                return false;
            }
            // v21.3: the liquid string follows any downward pull at the top, whoever ends up handling the touch
            // (the ScrollView takes vertical drags when the page can scroll, so onTouchEvent alone missed it)
            float ly; boolean lTrack;
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (liquid != null) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            ly = e.getRawY(); lTrack = ma.npScroll == null || ma.npScroll.getScrollY() <= 0; break;
                        case MotionEvent.ACTION_MOVE:
                            if (lTrack && (ma.npSeek == null || !ma.npSeek.isDragging())) {
                                if (ma.npScroll != null && ma.npScroll.getScrollY() > 0) { lTrack = false; liquid.releasePull(); }
                                else liquid.setPullPx(Math.max(0f, e.getRawY() - ly));
                            }
                            break;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            if (lTrack) liquid.releasePull();
                            lTrack = false; break;
                    }
                }
                return super.dispatchTouchEvent(e);
            }
            @Override public boolean performClick() { return super.performClick(); }   // v19.0: a11y click path kept
            @Override public boolean onTouchEvent(MotionEvent e) {
                if (!dragging) return super.onTouchEvent(e);
                if (vt != null) vt.addMovement(e);
                float dy = Math.max(0, e.getRawY() - sy);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        setTranslationY(dy);
                        // v25.3: the page tips back in 3D and shrinks a little as you pull it down
                        int lvl = Depth.level(getContext());
                        if (lvl != Feel.OFF && getHeight() > 0) {
                            setCameraDistance(10000 * getResources().getDisplayMetrics().density);
                            setPivotX(getWidth() / 2f); setPivotY(getHeight());
                            setRotationX(Depth.pullTilt(dy, getHeight(), lvl));
                            float sc = Depth.pullScale(dy, getHeight(), lvl);
                            setScaleX(sc); setScaleY(sc);
                        }
                        if (ma.sheet != null) ma.sheet.morph();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float v = 0;
                        if (vt != null) { vt.computeCurrentVelocity(1000); v = vt.getYVelocity(); vt.recycle(); vt = null; }
                        dragging = false;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP && (dy > getHeight() * 0.22f || v > 1800)) {
                            animate().rotationX(0f).scaleX(1f).scaleY(1f).setDuration(220).start();
                            closeNowPlaying();
                        } else animate().translationY(0).rotationX(0f).scaleX(1f).scaleY(1f).setDuration(260)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
                        break;
                }
                return true;
            }
        };
        ma.npRoot = np;
        np.setBackgroundColor(MainActivity.BG);
        np.setClickable(true);

        ma.npBackdrop = new ImageView(ma);
        ma.npBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ma.npBackdrop.setAlpha(0f);
        if (Build.VERSION.SDK_INT >= 31)
            ma.npBackdrop.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(kit.dp(28), kit.dp(28), android.graphics.Shader.TileMode.CLAMP));
        np.addView(ma.npBackdrop, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        ma.npScrim = new View(ma);
        ma.npScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(MainActivity.BG & 0x00FFFFFF) | 0x73000000, (MainActivity.BG & 0x00FFFFFF) | 0xA6000000, (MainActivity.BG & 0x00FFFFFF) | 0xF2000000}));
        ma.npScrim.setVisibility(View.GONE);
        np.addView(ma.npScrim, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        if (ma.prefs.getBoolean("bursts", true)) {
            ma.npBurst = new BurstView(ma, MainActivity.ACCENT, MainActivity.ACCENT2);
            np.addView(ma.npBurst, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        }

        ScrollView sv = new ScrollView(ma);
        ma.npScroll = sv;
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(ma);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(kit.dp(24), kit.dp(14), kit.dp(24), kit.dp(24));
        sv.addView(col);
        // v16.8: a row holding [cover pane (landscape only), scrolling column]; in portrait the pane is gone
        LinearLayout body = new LinearLayout(ma);
        body.setOrientation(LinearLayout.HORIZONTAL);
        artPane = new ArtPane(ma);
        artPane.setClipChildren(false);
        artPane.setClipToPadding(false);
        artPane.setVisibility(View.GONE);
        body.addView(artPane, new LinearLayout.LayoutParams(MainActivity.WC, MainActivity.MP));
        body.addView(sv, new LinearLayout.LayoutParams(0, MainActivity.MP, 1));
        np.addView(body, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        npCol = col;
        twoPane = false;

        // top bar
        LinearLayout top = new LinearLayout(ma);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView down = kit.icon(R.drawable.ic_down, 40, MainActivity.TXT);
        down.setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6));
        down.setBackground(kit.round(MainActivity.CARD, Ui.circle(40)));
        down.setOnClickListener(v -> closeNowPlaying());
        top.addView(down);
        TextView label = kit.text("NOW PLAYING", Ui.TEXT_SMALL, MainActivity.SUB, true);
        label.setLetterSpacing(0.15f);
        label.setGravity(Gravity.CENTER);
        top.addView(label, kit.lp(0, MainActivity.WC, 1));
        View spacer = new View(ma);
        top.addView(spacer, kit.lp(kit.dp(40), kit.dp(40), 0));
        col.addView(top);

        // art + visualizer (square)
        FrameLayout square = new FrameLayout(ma) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }
        };
        square.setBackground(kit.round(MainActivity.CARD, Ui.LARGE));
        square.setClipToOutline(true);
        ma.npArt = kit.art(Ui.LARGE);
        square.addView(ma.npArt, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        ma.npVis = new VisualizerView(ma);
        ma.npVis.setColors(MainActivity.ACCENT, MainActivity.ACCENT2);
        square.addView(ma.npVis, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        ma.npVisName = kit.text("", Ui.TEXT_CAPTION, MainActivity.TXT, true);
        ma.npVisName.setPadding(kit.dp(10), kit.dp(4), kit.dp(10), kit.dp(4));
        ma.npVisName.setBackground(kit.round(0x66000000, Ui.SMALL));
        FrameLayout.LayoutParams vn = new FrameLayout.LayoutParams(MainActivity.WC, MainActivity.WC, Gravity.TOP | Gravity.END);
        vn.setMargins(0, kit.dp(12), kit.dp(12), 0);
        square.addView(ma.npVisName, vn);
        LinearLayout.LayoutParams sq = kit.lp(MainActivity.MP, MainActivity.WC, 0); sq.topMargin = kit.dp(18);
        col.addView(square, sq);
        ma.npSquare = square;
        float3d = new Depth.Float3D(square);   // v24.5: the cover floats with the phone's tilt
        sqPortraitLp = sq; sqIndex = col.indexOfChild(square);
        if (ma.prefs.getBoolean("vinyl", false)) {
            square.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
            });
            GradientDrawable disc = new GradientDrawable(); disc.setShape(GradientDrawable.OVAL); disc.setColor(0xFF111111);
            square.setBackground(disc);
            // grooves + label hole drawn over the spinning cover
            View grooves = new View(ma) {
                final android.graphics.Paint gp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                android.graphics.LinearGradient shine; // v18.0: built on size change, not every frame
                @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                    shine = new android.graphics.LinearGradient(0, 0, w, h, 0x33FFFFFF, 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP);
                }
                @Override protected void onDraw(android.graphics.Canvas c) {
                    float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
                    gp.setStyle(android.graphics.Paint.Style.STROKE);
                    gp.setStrokeWidth(1f);
                    for (float k = 0.42f; k < 0.98f; k += 0.035f) { gp.setColor(0x22000000); c.drawCircle(cx, cy, r * k, gp); }
                    gp.setStyle(android.graphics.Paint.Style.FILL);
                    gp.setColor(0x55000000); c.drawCircle(cx, cy, r * 0.17f, gp);
                    gp.setColor(MainActivity.BG); c.drawCircle(cx, cy, r * 0.05f, gp);
                    if (shine != null) { gp.setShader(shine); c.drawCircle(cx, cy, r, gp); gp.setShader(null); }
                }
            };
            square.addView(grooves, 1, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
            ma.npSpin = android.animation.ObjectAnimator.ofFloat(ma.npArt, View.ROTATION, 0f, 360f);
            ma.npSpin.setDuration(9000);
            ma.npSpin.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            ma.npSpin.setInterpolator(new android.view.animation.LinearInterpolator());
        }
        if (ma.npBurst != null) {
            ma.npBurst.anchor = square;
            ma.npBurst.vis = ma.npVis;
            ma.npBurst.beat = st -> {
                if (ma.npDeck != null) ma.npDeck.ringBeat(st);   // v15.4: the ring glows a little on the beat
                float k = 1f + 0.012f * Math.min(1.4f, st);
                // own animator for scale only, so it never interrupts the swipe slide of the cover
                if (ma.artPulse != null) ma.artPulse.cancel();
                final float from = square.getScaleX();
                ma.artPulse = android.animation.ValueAnimator.ofFloat(0f, 1f);
                ma.artPulse.setDuration(2100);
                ma.artPulse.addUpdateListener(an -> {
                    float f = (float) an.getAnimatedValue();
                    float v = f < 0.33f ? from + (k - from) * smooth(f / 0.33f) : k + (1f - k) * smooth((f - 0.33f) / 0.67f);
                    square.setScaleX(v * ma.npDragScale); square.setScaleY(v * ma.npDragScale);
                });
                ma.artPulse.start();
            };
        }
        // swipe left/right on the artwork to change song, tap to cycle visualizer
        final android.view.GestureDetector gd = new android.view.GestureDetector(ma, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(android.view.MotionEvent e) { setVis((ma.visMode + 1) % MainActivity.VIS.length); return true; }
            @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                if (a == null || b == null) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.abs(dx) < kit.dp(60) || Math.abs(dx) < Math.abs(dy) * 1.3f) return false;
                swipeSong(square, dx < 0);
                return true;
            }
        });
        A11y.songActions(square, () -> { if (PlayerService.current() != null) swipeSong(square, true); },
                () -> { if (PlayerService.current() != null) swipeSong(square, false); });
        final float[] drag = {0f, 0f, 0f};   // v25.2: down x, down y, following (1) or not
        square.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                v.getParent().requestDisallowInterceptTouchEvent(false);
                drag[0] = e.getRawX(); drag[1] = e.getRawY(); drag[2] = 0f;
            }
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && e.getHistorySize() > 0) {
                float hx = Math.abs(e.getX() - e.getHistoricalX(0)), hy = Math.abs(e.getY() - e.getHistoricalY(0));
                if (hx > hy) v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            // v25.2: the cover leans and slides with the finger before the flip
            int lvl = Depth.level(v.getContext());
            if (lvl != Feel.OFF && !Depth.FLIPPING.containsKey(v)) {
                float dx = e.getRawX() - drag[0], dy = e.getRawY() - drag[1];
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE
                        && (drag[2] == 1f || OnlineSwipe.isSwipe(dx, dy, kit.dp(6)))) {
                    drag[2] = 1f;
                    v.setCameraDistance(9000 * v.getResources().getDisplayMetrics().density);
                    v.setTranslationX(dx * 0.25f);
                    v.setRotationY(OnlineSwipe.followAngle(dx, v.getWidth(), lvl));
                }
            }
            boolean r = gd.onTouchEvent(e);
            int act = e.getActionMasked();
            if ((act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) && drag[2] == 1f) {
                drag[2] = 0f;
                if (!Depth.FLIPPING.containsKey(v)) v.animate().translationX(0f).rotationY(0f).setDuration(320)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
            }
            return r;
        });
        TextView hint = kit.text("Swipe the artwork to skip  •  tap to change the visualizer", Ui.TEXT_CAPTION, MainActivity.SUB, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, kit.dp(10), 0, 0);
        col.addView(hint);
        npHint = hint;

        ma.npTitle = kit.text("", Ui.TEXT_TITLE, MainActivity.TXT, true);
        ma.npTitle.setSingleLine(true); ma.npTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        ma.npTitle.setMarqueeRepeatLimit(-1); ma.npTitle.setSelected(true);
        // v20.9: a long title scrolls out under a soft fade on both edges instead of being cut off mid-letter
        // v21.4: the built-in TextView fade was not drawn on some phones (HyperOS), so letters were cut hard.
        // The title now sits in FadeEdges, which masks both sides itself whenever the title is wider than the row.
        ma.npTitle.setHorizontalFadingEdgeEnabled(false);
        LinearLayout titleRow = new LinearLayout(ma);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, kit.dp(20), 0, 0);
        LinearLayout titleCol = new LinearLayout(ma);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        FadeEdges titleFade = new FadeEdges(ma, ma.npTitle, kit.dp(22));
        titleFade.addView(ma.npTitle, new android.widget.FrameLayout.LayoutParams(-1, -2));
        titleCol.addView(titleFade, new LinearLayout.LayoutParams(-1, -2));
        ma.npSub = kit.text("", Ui.TEXT_BODY, MainActivity.SUB, false);
        ma.npSub.setSingleLine(true); ma.npSub.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(ma.npSub);
        ma.npSub.setOnClickListener(x -> {   // v14.4: tap the artist under the title to open their page
            try {
                PlayerService.Track c = PlayerService.current();
                if (c == null || c.live || TextUtils.isEmpty(c.artist)) return;
                closeNowPlaying();
                ma.artistPages.openArtistByName(c.artist, c.source);
            } catch (Throwable t) { AppLog.w("npSub artist", t); }
        });
        ma.npIcy = MoreUi.icyHeart(ma);   // v11.0: ♥ the song playing on the radio
        LinearLayout.LayoutParams nil = kit.lp(MainActivity.WC, MainActivity.WC, 0); nil.topMargin = kit.dp(6);
        titleCol.addView(ma.npIcy, nil);
        ma.npNote = kit.text("", Ui.TEXT_SMALL, MainActivity.ACCENT, false);
        ma.npNote.setTypeface(ma.npNote.getTypeface(), android.graphics.Typeface.ITALIC);
        ma.npNote.setPadding(0, kit.dp(4), 0, 0);
        ma.npNote.setMaxLines(3);
        ma.npNote.setEllipsize(TextUtils.TruncateAt.END);
        ma.npNote.setVisibility(View.GONE);
        titleCol.addView(ma.npNote);
        titleRow.addView(titleCol, kit.lp(0, MainActivity.WC, 1));
        ma.npDl = kit.icon(R.drawable.ic_download, 44, MainActivity.TXT);
        ma.npDl.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.npDl.setOnClickListener(v -> { PlayerService.Track t = PlayerService.current(); if (t != null) ma.trackMenu.download(t, true); });
        titleRow.addView(ma.npDl);
        ma.npFav = kit.icon(R.drawable.ic_heart_outline, 44, MainActivity.TXT);
        ma.npFav.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.npFav.setOnClickListener(v -> {
            PlayerService.Track t = PlayerService.current();
            if (t == null) return;
            ma.playlistOps.toggleFav(t);
            Touch.tick(v);   // v16.9: light tick and a pop when liked (Settings › Animations)
            boolean liked = ma.playlistOps.isFav(t);
            Touch.likePop(v, liked);
            if (liked) Depth.burst(v);   // v24.6
        });
        titleRow.addView(ma.npFav);
        col.addView(titleRow);

        ma.npSeek = new WaveSeekBar(ma);
        ma.npSeek.setColor(MainActivity.ACCENT);
        ma.npSeek.off.setColor((MainActivity.TXT & 0x00FFFFFF) | 0x33000000);
        ma.npSeek.mark.setColor(MainActivity.ACCENT2);
        LinearLayout.LayoutParams wl = kit.lp(MainActivity.MP, kit.dp(56), 0); wl.topMargin = kit.dp(16);
        col.addView(ma.npSeek, wl);
        ma.npSeek.setOnSeek(f -> {
            PlayerService s = PlayerService.inst;
            if (s != null) s.seekTo((int) (f * s.duration()));
        });
        LinearLayout times = new LinearLayout(ma);
        ma.npCur = kit.text("0:00", Ui.TEXT_SMALL, MainActivity.SUB, false);
        ma.npTot = kit.text("0:00", Ui.TEXT_SMALL, MainActivity.SUB, false);
        ma.npTot.setGravity(Gravity.END);
        times.addView(ma.npCur, kit.lp(0, MainActivity.WC, 1));
        times.addView(ma.npTot, kit.lp(0, MainActivity.WC, 1));
        times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);   // v21.9: elapsed on the left, like the wave, in Persian too
        col.addView(times);

        final GlassDeck ctr = new GlassDeck(ma);   // v15.2: the control row can sit on a 3D glass panel
        ctr.setGravity(Gravity.CENTER);
        ctr.setPadding(0, kit.dp(14), 0, 0);
        ma.npDeck = ctr;
        ma.npShuffle = kit.icon(R.drawable.ic_shuffle, 44, MainActivity.SUB);
        ImageView prev = kit.icon(R.drawable.ic_prev, 52, MainActivity.TXT);
        ma.npPlay = kit.icon(R.drawable.ic_play, 76, MainActivity.ON_ACC);
        ImageView next = kit.icon(R.drawable.ic_next, 52, MainActivity.TXT);
        ma.npRepeat = kit.icon(R.drawable.ic_repeat, 44, MainActivity.SUB);
        ma.npShuffle.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.npRepeat.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        prev.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        next.setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10));
        ma.npPlay.setPadding(kit.dp(20), kit.dp(20), kit.dp(20), kit.dp(20));
        ma.npPlay.setBackground(kit.gradient(38));
        ma.npPlay.setElevation(kit.dp(8));
        View[] all = {ma.npShuffle, prev, ma.npPlay, next, ma.npRepeat};
        for (View b : all) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) b.getLayoutParams();
            p.setMargins(kit.dp(8), 0, kit.dp(8), 0);
            ctr.addView(b, p);
        }
        LinearLayout.LayoutParams dl = kit.lp(MainActivity.MP, MainActivity.WC, 0);
        ctr.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);   // v21.9: previous / next keep their places in Persian
        col.addView(ctr, dl);
        try { ctr.setRingOn(PlayRing.enabled(ma)); } catch (Throwable t) { AppLog.w("play ring", t); }   // v15.4, before setOn so the padding is right
        try { ctr.setOn(GlassDeck.enabled(ma)); ctr.setColors(ma.liveA, ma.liveB); }
        catch (Throwable t) { AppLog.w("glass deck", t); }

        HorizontalScrollView exs = new HorizontalScrollView(ma);
        exs.setHorizontalScrollBarEnabled(false);
        exs.setFillViewport(true);
        // v15.3: the pill row can wrap inside a slim glass panel (ChipRow); off, it is the old scrolling row
        ChipRow extra = new ChipRow(ma, kit.dp(6), kit.dp(6), kit.dp(3));
        extra.setPadding(0, kit.dp(20), 0, 0);
        exs.addView(extra, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.WC));
        final GlassDeck pills = new GlassDeck(ma, true);
        ma.npPillDeck = pills;
        ma.npBack = kit.pill("⟲ 15s", false);
        ma.npBack.setTextSize(Ui.TEXT_SMALL);
        ma.npFwd = kit.pill("30s ⟳", false);
        ma.npFwd.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams eb = kit.lp(MainActivity.WC, MainActivity.WC, 0); eb.setMarginEnd(kit.dp(10));
        extra.addView(ma.npBack, eb);
        LinearLayout.LayoutParams ef = kit.lp(MainActivity.WC, MainActivity.WC, 0); ef.setMarginEnd(kit.dp(10));
        extra.addView(ma.npFwd, ef);
        ma.npBack.setOnClickListener(v -> skipBy(-15000));
        ma.npFwd.setOnClickListener(v -> skipBy(30000));
        ma.npFwd.setOnLongClickListener(v -> ma.podcastUi.step(1));   // v24.2: hold = next / previous chapter
        ma.npBack.setOnLongClickListener(v -> ma.podcastUi.step(-1));
        ma.npMark = kit.pill("Bookmark", false);
        ma.npMark.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams em = kit.lp(MainActivity.WC, MainActivity.WC, 0); em.setMarginEnd(kit.dp(10));
        extra.addView(ma.npMark, em);
        ma.npMark.setOnClickListener(v -> addBookmark());
        ma.npMark.setOnLongClickListener(v -> { showBookmarks(); return true; });
        TextView drive = kit.pill("Drive", false);
        drive.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams ed = kit.lp(MainActivity.WC, MainActivity.WC, 0); ed.setMarginEnd(kit.dp(10));
        extra.addView(drive, ed);
        drive.setOnClickListener(v -> ma.driveMode.openDriveMode());
        Sections.tag(drive, Sections.DRIVE);   // v16.7
        ma.npAB = kit.pill("A-B", false);
        ma.npAB.setTextSize(Ui.TEXT_SMALL);
        ma.npSleep = kit.pill("Sleep timer", false);
        ma.npSleep.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams e1 = kit.lp(MainActivity.WC, MainActivity.WC, 0); e1.setMarginEnd(kit.dp(10));
        extra.addView(ma.npAB, e1);
        LinearLayout.LayoutParams e2 = kit.lp(MainActivity.WC, MainActivity.WC, 0); e2.setMarginEnd(kit.dp(10));
        extra.addView(ma.npSleep, e2);
        ma.npLyrics = kit.pill("Lyrics", false);
        ma.npLyrics.setTextSize(Ui.TEXT_SMALL);
        LinearLayout.LayoutParams e3 = kit.lp(MainActivity.WC, MainActivity.WC, 0); e3.setMarginEnd(kit.dp(10));
        extra.addView(ma.npLyrics, e3);
        TextView npEq = kit.pill("EQ", false);   // v18.6: the app's 10-band equalizer
        npEq.setTextSize(Ui.TEXT_SMALL);
        npEq.setContentDescription(Tr.t("10-band equalizer"));
        npEq.setOnClickListener(v -> Eq10Screen.open(ma));
        LinearLayout.LayoutParams e4 = kit.lp(MainActivity.WC, MainActivity.WC, 0); e4.setMarginEnd(kit.dp(10));
        extra.addView(npEq, e4);
        ma.npSpeed = kit.pill("1.0x", false);
        ma.npSpeed.setTextSize(Ui.TEXT_SMALL);
        extra.addView(ma.npSpeed, kit.lp(MainActivity.WC, MainActivity.WC, 0));
        for (int i = 0; i < extra.getChildCount(); i++)   // v20.7: the chip row keeps its size on large system fonts
            if (extra.getChildAt(i) instanceof TextView) {
                TextView c = (TextView) extra.getChildAt(i);
                c.setSingleLine(true);   // Samsung's larger font sizes broke "Sleep timer" into two lines
                kit.capFontScale(c, 1.15f);
            }
        pills.attachChips(exs, extra);
        col.addView(pills, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        ctr.partner = pills; pills.partner = ctr;
        try { pills.setOn(GlassDeck.enabled(ma)); pills.setColors(ma.liveA, ma.liveB); }
        catch (Throwable t) { AppLog.w("glass pills", t); }
        ma.npLyrics.setOnClickListener(v -> ma.lyricsScreen.openLyrics(PlayerService.current()));
        ma.npSpeed.setOnLongClickListener(v -> { ma.pickerDialogs.speedPitchDialog(); return true; });
        ma.npSpeed.setOnClickListener(v -> {
            float[] sp = {0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f};
            int k = 1;
            for (int i = 0; i < sp.length; i++) if (Math.abs(sp[i] - PlayerSettings.speed) < 0.01f) k = i;
            PlayerSettings.speed = sp[(k + 1) % sp.length];
            PlayerService.Track ct = PlayerService.current();
            if (ct != null) ma.prefs.edit().putFloat("Podcast".equals(ct.source) || "Audiobook".equals(ct.source) ? "spSpeed" : "muSpeed", PlayerSettings.speed).apply();
            if (PlayerService.inst != null) PlayerService.inst.applySpeed();
            ma.onPlayerChanged();
        });

        ma.npPlay.setOnClickListener(v -> { Touch.tick(v); ma.miniPlayer.togglePlay(); });
        prev.setOnClickListener(v -> { if (PlayerService.current() != null) { Touch.tick(v); if (ma.npSquare != null) swipeSong(ma.npSquare, false); else PlayerService.send(ma, PlayerService.A_PREV); } });
        next.setOnClickListener(v -> { if (PlayerService.current() != null) { Touch.tick(v); if (ma.npSquare != null) swipeSong(ma.npSquare, true); else PlayerService.send(ma, PlayerService.A_NEXT); } });
        ma.npShuffle.setOnClickListener(v -> {
            PlaybackState.get().setShuffle(!PlaybackState.get().shuffle());
            ma.toast(PlaybackState.get().shuffle() ? "Shuffle on" : "Shuffle off");
            ma.onPlayerChanged();
        });
        ma.npRepeat.setOnClickListener(v -> {
            PlaybackState.get().setRepeatMode(1 - PlaybackState.get().repeatMode());
            ma.toast(PlaybackState.get().repeatMode() == 1 ? "Repeat one" : "Repeat all");
            ma.onPlayerChanged();
        });
        ma.npAB.setOnClickListener(v -> {
            PlayerService s = PlayerService.inst;
            if (s == null) return;
            int st = s.cycleAB();
            ma.toast(st == 1 ? "Point A set — tap again at point B" : st == 2 ? "Looping A-B" : "A-B loop off");
            ma.onPlayerChanged();
        });
        ma.npSleep.setOnClickListener(v -> cycleSleep());
        ma.npSleep.setOnLongClickListener(v -> { MoreUi.sleepOptions(ma); return true; });   // v11.0
        // v21.0 test: liquid drop from the camera hole onto the cover
        if (LiquidIsland.supported() && ma.prefs.getBoolean("liquidIsland", true)) {
            liquid = new LiquidIsland(ma);
            liquid.setCover(square, ma.prefs.getBoolean("vinyl", false), kit.dp(Ui.LARGE));
            liquid.setAccent(MainActivity.ACCENT);
            liquid.onLand = () -> square.animate().translationY(kit.dp(4)).setDuration(90)
                    .withEndAction(() -> square.animate().translationY(0).setDuration(380)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start()).start();
            np.addView(liquid, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        } else liquid = null;
        return np;
    }

    /** v16.6 (same logic, static for tests): the Sleep button's next step, from the time left (0 = timer off):
     *  off -> 15 -> 30 -> 60 min -> -1 ("stop after this song"). A step is skipped when it would not add over a minute. */
    static long nextSleepMinutes(long leftMs) {
        int[] steps = {15, 30, 60};
        long next = -1;
        if (leftMs == 0) next = steps[0];
        else for (int s : steps) if (s * 60000L > leftMs + 60000) { next = s; break; }
        return next;
    }

    void cycleSleep() {
        long now = System.currentTimeMillis();
        long left = PlayerSettings.sleepAt > now ? PlayerSettings.sleepAt - now : 0;
        if (PlayerSettings.sleepEndOfSong) {
            PlayerSettings.sleepEndOfSong = false;
            ma.toast("Sleep timer off");
        } else {
            long next = nextSleepMinutes(left);
            if (next > 0) {
                PlayerSettings.sleepAt = now + next * 60000L;
                ma.toast("Music fades out in " + next + " min");
                if (!ma.prefs.getBoolean("sleepHint", false)) { ma.prefs.edit().putBoolean("sleepHint", true).apply(); kit.ui.postDelayed(() -> ma.toast("Hold Sleep timer for more options"), 2600); }
            } else {
                PlayerSettings.sleepAt = 0;
                PlayerSettings.sleepEndOfSong = true;
                ma.toast("Music stops after this song");
            }
        }
        updateSleepLabel();
    }

    void updateSleepLabel() {
        long left = PlayerSettings.sleepAt - System.currentTimeMillis();
        boolean on = PlayerSettings.sleepAt > 0 && left > 0;
        String lbl;
        if (PlayerSettings.sleepEndOfSong) { lbl = "Stops after this song"; on = true; }
        else lbl = on ? "Sleep in " + (left / 60000 + 1) + " min" : "Sleep timer";
        lbl = Tr.t(lbl);   // translate here so the ticking label never flips between languages
        if (!lbl.contentEquals(ma.npSleep.getText())) ma.npSleep.setText(lbl);
        kit.setPill(ma.npSleep, on);
    }
    static float smooth(float x) { x = Math.max(0f, Math.min(1f, x)); return x * x * (3 - 2 * x); }

    void swipeSong(View art, boolean next) {
        if (PlayerService.current() == null) return;
        // v24.5: flip like a card in 3D (falls back to the flat slide when animations are off)
        final String act = next ? PlayerService.A_NEXT : PlayerService.A_PREV;
        final Runnable change = () -> PlayerService.send(ma, act);
        if (!Depth.flip(art, next, change)) {
            float w = art.getWidth();
            art.animate().cancel();
            art.animate().translationX(next ? -w : w).alpha(0f).setDuration(160).withEndAction(() -> {
                change.run();
                art.setTranslationX(next ? w : -w);
                art.animate().translationX(0).alpha(1f).setDuration(200).start();
            }).start();
        }
        // safety net: whatever interrupts the slide, the cover always comes back to its place
        art.removeCallbacks(ma.artReset);
        ma.artResetView = art;
        art.postDelayed(ma.artReset, 900);
    }

    void setVis(int m) {
        ma.visMode = m;
        ma.prefs.edit().putInt("vis", m).apply();
        for (int i = 0; i < ma.visPills.size(); i++) kit.setPill(ma.visPills.get(i), i == m);
        applyVis();
        if (m != 0 && !ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO) && !ma.prefs.getBoolean("askedMic", false)) {
            ma.prefs.edit().putBoolean("askedMic", true).apply();
            ma.toast("Visualizer reacts to the music using Android's audio permission. Nothing is recorded.");
            ma.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
        }
    }

    void applyVis() {
        if (ma.visMode == 0) {
            ma.npVis.mode = -1;
            ma.npVis.setVisibility(View.GONE);
            ma.npArt.setAlpha(1f);
            ma.npVisName.setVisibility(View.GONE);
            ma.npVis.release();
        } else {
            ma.npVis.mode = ma.visMode - 1;
            ma.npVis.setVisibility(View.VISIBLE);
            ma.npArt.setAlpha(0.22f);
            ma.npVisName.setText(MainActivity.VIS[ma.visMode]);
            ma.npVisName.setVisibility(View.VISIBLE);
            attachVisualizer();
            ma.npVis.invalidate();
        }
    }

    void attachVisualizer() {
        if (ma.nowPlaying.getVisibility() != View.VISIBLE || ma.visMode == 0) return;
        ma.npVis.attach(PlayerService.sessionId, ma.libraryLoader.has(Manifest.permission.RECORD_AUDIO) && PlayerService.inst != null);
    }

    void openNowPlaying() { openNowPlaying(false, 0f); }

    // v20.7: the swipe / tap hint is a lesson, not a label: it shows on the first HINT_SHOWS openings, then goes.
    static final int HINT_SHOWS = 3;

    static boolean hintWanted(int seen, boolean twoPane) { return !twoPane && seen < HINT_SHOWS; }

    boolean hintWanted() { return hintWanted(ma.prefs.getInt("npHintSeen", 0), twoPane); }

    void countHint() {
        try {
            int seen = ma.prefs.getInt("npHintSeen", 0);
            if (seen < HINT_SHOWS) ma.prefs.edit().putInt("npHintSeen", seen + 1).apply();
            if (npHint != null) npHint.setVisibility(hintWanted(seen, twoPane) ? View.VISIBLE : View.GONE);
        } catch (Throwable t) { AppLog.w("np hint", t); }
    }

    /** fromDrag: the finger already brought it part way up (v15.0), so it settles from there at the finger's speed. */
    void openNowPlaying(boolean fromDrag, float vy) {
        ma.navTok++;
        countHint();
        Depth.showUpright(ma.nowPlaying);   // v25.4: visible, never left tipped from a pull
        if (!fromDrag) ma.nowPlaying.setTranslationY(ma.rootFrame.getHeight());
        long dur = fromDrag ? PlayerSheet.Sheet.settleMs(ma.nowPlaying.getTranslationY(), vy, ma.getResources().getDisplayMetrics().density) : 260;
        ma.nowPlaying.animate().translationY(0).setDuration(dur)
                .setInterpolator(fromDrag ? new android.view.animation.DecelerateInterpolator(1.6f) : new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> { if (ma.sheet != null) ma.sheet.morph(); }).start();
        applyVis();
        ma.onPlayerChanged();
        ma.nowPlaying.post(ma.settingsScreen::applyKeepOn);
        startDrift();
        startFloat();
        if (float3d != null) Depth.zoomIn(float3d.target);   // v24.7
        if (ma.npBurst != null) ma.npBurst.start();
        if (liquid != null) ma.nowPlaying.postDelayed(liquid::drip, dur + 40);
        if (ma.aurora != null) ma.nowPlaying.postDelayed(() -> { if (ma.nowPlaying.getVisibility() == View.VISIBLE) ma.aurora.setRunning(false); }, 300);
    }

    void closeNowPlaying() {
        ma.navTok++;
        ma.npVis.release();
        stopDrift();
        stopFloat();
        if (ma.npBurst != null) ma.npBurst.stop();
        if (ma.aurora != null) ma.aurora.setRunning(true);
        if (ma.npSpin != null && ma.npSpin.isRunning()) ma.npSpin.pause();
        ma.nowPlaying.animate().translationY(ma.rootFrame.getHeight()).setDuration(220)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> { ma.nowPlaying.setVisibility(View.GONE); ma.settingsScreen.applyKeepOn(); if (ma.sheet != null) ma.sheet.morph(); }).start();
    }

    void addBookmark() {
        PlayerService s = PlayerService.inst;
        PlayerService.Track t = PlayerService.current();
        if (s == null || t == null) return;
        try {
            JSONArray a = new JSONArray(ma.prefs.getString("bookmarks", "[]"));
            List<PlayerService.Track> one = new ArrayList<>(); one.add(t);
            JSONObject o = PlayerService.tracksToJson(one).getJSONObject(0);
            o.put("pos", s.position()); o.put("at", System.currentTimeMillis());
            JSONArray b = new JSONArray(); b.put(o);
            for (int i = 0; i < a.length() && b.length() < 100; i++) b.put(a.get(i));
            ma.prefs.edit().putString("bookmarks", b.toString()).apply();
            ma.toast("Bookmarked at " + MainActivity.mmss(s.position()) + ". Long-press Bookmark to see all.");
        } catch (Exception ignored) { AppLog.w("NowPlayingUi/addBookmark", ignored); }
    }

    void showBookmarks() {
        try {
            final JSONArray a = new JSONArray(ma.prefs.getString("bookmarks", "[]"));
            if (a.length() == 0) { ma.toast("No bookmarks yet"); return; }
            String[] items = new String[a.length()];
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                items[i] = MainActivity.mmss(o.optInt("pos")) + "  •  " + o.optString("title") + (o.optString("album").isEmpty() ? "" : "\n" + o.optString("album"));
            }
            ma.new SBuilder(ma).setTitle("Bookmarks")
                    .setItems(items, (d, w) -> {
                        try {
                            JSONObject o = a.getJSONObject(w);
                            JSONArray one = new JSONArray(); one.put(o);
                            List<PlayerService.Track> q = PlayerService.tracksFromJson(one.toString());
                            PlayerService.playQueue(ma, q, 0);
                            PlaybackState.get().setResumePos(o.optInt("pos"));
                        } catch (Exception ignored) { AppLog.w("NowPlayingUi/showBookmarks", ignored); }
                    })
                    .setNeutralButton("Clear all", (d, w) -> ma.prefs.edit().remove("bookmarks").apply())
                    .setNegativeButton("Close", null).show();
        } catch (Exception ignored) { AppLog.w("NowPlayingUi/showBookmarks#2", ignored); }
    }

    void skipBy(int ms) {
        PlayerService s = PlayerService.inst;
        if (s == null || !s.isPrepared()) return;
        int to = Math.max(0, Math.min(s.duration() - 1000, s.position() + ms));
        s.seekTo(to);
        ma.onPlayerChanged();
    }
}
