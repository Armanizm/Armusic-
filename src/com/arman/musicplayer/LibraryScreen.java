package com.arman.musicplayer;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Library tab: songs/albums/artists/folders/playlists lists, album detail hero, filter and sort.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class LibraryScreen {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    LibraryScreen(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    static final String[] TAB_NAMES = {"Songs", "Favorites", "Playlists", "Albums", "Artists", "Folders"};
    HorizontalScrollView topHs;
    LinearLayout topRow;

    // ---------- library ----------
    View buildLibrary() {
        LinearLayout v = new LinearLayout(ma);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(kit.dp(16), 0, kit.dp(16), 0);

        LinearLayout searchRow = new LinearLayout(ma);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(kit.round(MainActivity.CARD, Ui.MEDIUM));
        searchRow.setPadding(kit.dp(14), 0, kit.dp(4), 0);
        searchRow.addView(kit.icon(R.drawable.ic_search, Ui.ICON_M, MainActivity.SUB));
        ma.librarySearch = kit.input("Search songs, albums, artists");
        ma.librarySearch.setBackground(null);
        ma.librarySearch.setPadding(kit.dp(10), kit.dp(12), kit.dp(10), kit.dp(12));
        searchRow.addView(ma.librarySearch, kit.lp(0, MainActivity.WC, 1));
        ImageView sortBtn = kit.icon(R.drawable.ic_sort, 40, MainActivity.TXT);
        sortBtn.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        sortBtn.setOnClickListener(ma.libraryScreen::showSortMenu);
        searchRow.addView(sortBtn);
        v.addView(searchRow);

        HorizontalScrollView hs = new HorizontalScrollView(ma);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(ma);
        tabs.setPadding(0, kit.dp(12), 0, kit.dp(8));
        String[] names = TAB_NAMES;
        for (int i = 0; i < names.length; i++) {
            ma.libTabs[i] = kit.pill(names[i], i == 0);
            LinearLayout.LayoutParams p = kit.lp(MainActivity.WC, MainActivity.WC, 0); p.setMarginEnd(kit.dp(8));
            tabs.addView(ma.libTabs[i], p);
            final int idx = i;
            ma.libTabs[i].setOnClickListener(x -> setLibTab(idx));
        }
        TextView shuffleAll = kit.pill("Shuffle all", false);
        shuffleAll.setTextColor(MainActivity.ACCENT);
        tabs.addView(shuffleAll);
        shuffleAll.setOnClickListener(x -> shuffleAll());
        hs.addView(tabs);
        v.addView(hs);

        topHs = new HorizontalScrollView(ma);   // v20.0: best album / artist / folder / playlist matches while searching
        topHs.setHorizontalScrollBarEnabled(false);
        topRow = new LinearLayout(ma);
        topRow.setPadding(0, 0, 0, kit.dp(8));
        topHs.addView(topRow);
        topHs.setVisibility(View.GONE);
        v.addView(topHs);
        LinearLayout.LayoutParams selLp = kit.lp(MainActivity.MP, MainActivity.WC, 0); selLp.bottomMargin = kit.dp(8);
        v.addView(ma.multiSelect.buildBar(), selLp);   // v20.1 select-mode actions

        ma.libraryEmpty = ma.pageKit.emptyState(R.drawable.ic_library, "", null, null);   // v17.1
        ma.libraryEmpty.setVisibility(View.GONE);
        v.addView(ma.libraryEmpty);

        FrameLayout frame = new FrameLayout(ma);
        v.addView(frame, kit.lp(MainActivity.MP, 0, 1));

        ma.songsList = list();
        ma.songsAdapter = new TrackAdapter(ma, ma.shownSongs, false);
        ma.songsList.setAdapter(ma.songsAdapter);
        ma.songsList.setOnItemClickListener((p, view, pos, id) -> { if (!ma.multiSelect.onClick(ma.shownSongs, ma.shownSongs.get(pos))) PlayerService.playQueue(ma, ma.shownSongs, pos); });
        frame.addView(ma.songsList);

        ma.favList = list();
        ma.favAdapter = new TrackAdapter(ma, ma.shownFavs, false);
        ma.favList.setAdapter(ma.favAdapter);
        ma.favList.setOnItemClickListener((p, view, pos, id) -> { if (!ma.multiSelect.onClick(ma.shownFavs, ma.shownFavs.get(pos))) PlayerService.playQueue(ma, ma.shownFavs, pos); });
        frame.addView(ma.favList);

        ma.albumsGrid = grid();
        ma.albumsAdapter = new AlbumGridAdapter(ma, ma.shownAlbums);
        ma.albumsGrid.setAdapter(ma.albumsAdapter);
        ma.albumsGrid.setOnItemClickListener((p, view, pos, id) -> openDetail(ma.shownAlbums.get(pos)));
        frame.addView(ma.albumsGrid);

        ma.playlistsPane = new LinearLayout(ma);
        ma.playlistsPane.setOrientation(LinearLayout.VERTICAL);
        TextView newPl = kit.pill("+  New playlist", false);
        newPl.setTextColor(MainActivity.ACCENT);
        LinearLayout.LayoutParams npl = kit.lp(MainActivity.WC, MainActivity.WC, 0); npl.setMargins(0, kit.dp(2), 0, kit.dp(8));
        HorizontalScrollView smartHs = new HorizontalScrollView(ma);
        smartHs.setHorizontalScrollBarEnabled(false);
        LinearLayout smart = new LinearLayout(ma);
        smart.setPadding(0, kit.dp(2), 0, kit.dp(10));
        smartHs.addView(smart);
        String[] sn = {"Your stats", "Most played", "Recently played", "Recently added", "Never played", "Duplicates", "Daily mix", "Forgotten favorites", "Genres", "Decades", "For you", "Focus sounds", "Release Radar", "Focus mix", "Sleep mix", "Meditate mix", "Psychedelic mix", "Space mix", "Breathe", "Focus timer", "Your taste", "Right now", "Playlist match", "Mood journey", "Your week", "Nightstand", "Phone check"};
        for (int i = 0; i < sn.length; i++) {
            if (i == 11 || i == 18 || i == 19) continue;   // Focus tools live in their own Focus section
            TextView c = kit.pill(sn[i], false);
            LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.setMarginEnd(kit.dp(8));
            final int k = i;
            c.setOnClickListener(x -> { if (k >= 23) ExtraFeatures.tile(ma, k - 23); else if (k == 11) { ma.focusScreen.goFocus(); ma.focusScreen.openGenerator(); } else if (k == 12) { ma.showTab(1); ma.onlineScreen.setOnlineMode(false); ma.discoverScreen.openReleaseRadar(); } else if (k == 18) { ma.focusScreen.goFocus(); ma.focusScreen.openBreathe(); } else if (k == 19) { ma.focusScreen.goFocus(); ma.focusScreen.openPomodoro(); } else if (k == 20) ma.tasteProfileScreen.openTasteProfile(); else if (k == 21) MoreUi.openRightNow(ma, false); else if (k == 22) ma.tasteProfileScreen.openPlaylistMatch(); else if (k >= 13) ma.discoverScreen.openMoodMix(k - 13); else ma.smartMixes.openSmart(k); });
            smart.addView(c, sl);
            Sections.tag(c, Sections.forSmartChip(k));   // v16.7
        }
        ma.playlistsPane.addView(smartHs);
        LinearLayout plRow = new LinearLayout(ma);
        plRow.addView(newPl, npl);
        TextView impPl = kit.pill("Import M3U", false);
        LinearLayout.LayoutParams ipl = kit.lp(MainActivity.WC, MainActivity.WC, 0); ipl.setMargins(kit.dp(8), kit.dp(2), 0, kit.dp(8));
        plRow.addView(impPl, ipl);
        impPl.setOnClickListener(x -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { ma.startActivityForResult(i, MainActivity.REQ_M3U_IN); } catch (Exception e) { ma.toast("No file picker available"); }
        });
        TextView smartPl = kit.pill("Smart playlists", false);   // v20.1 rule-based lists
        smartPl.setTextColor(MainActivity.ACCENT);
        LinearLayout.LayoutParams spl = kit.lp(MainActivity.WC, MainActivity.WC, 0); spl.setMargins(kit.dp(8), kit.dp(2), 0, kit.dp(8));
        plRow.addView(smartPl, spl);
        smartPl.setOnClickListener(x -> ma.smartLists.showList());
        HorizontalScrollView plHs = new HorizontalScrollView(ma);
        plHs.setHorizontalScrollBarEnabled(false);
        plHs.addView(plRow);
        ma.playlistsPane.addView(plHs);
        newPl.setOnClickListener(x -> ma.playlistOps.askPlaylistName("New playlist", "", name -> { ma.playlistOps.createPlaylist(name); filterLibrary(); }));
        ma.playlistsList = list();
        ma.playlistsAdapter = new ArtistAdapter(ma, ma.shownPlaylists);
        ma.playlistsList.setAdapter(ma.playlistsAdapter);
        ma.playlistsList.setOnItemClickListener((p, view, pos, id) -> openDetail(ma.shownPlaylists.get(pos)));
        ma.playlistsList.setOnItemLongClickListener((p, view, pos, id) -> { Depth.lift(view); ma.playlistOps.showPlaylistMenu(view, ma.shownPlaylists.get(pos)); return true; });
        ma.playlistsPane.addView(ma.playlistsList, kit.lp(MainActivity.MP, 0, 1));
        frame.addView(ma.playlistsPane);

        ma.foldersList = list();
        ma.foldersAdapter = new ArtistAdapter(ma, ma.shownFolders);
        ma.foldersList.setAdapter(ma.foldersAdapter);
        ma.foldersList.setOnItemClickListener((p, view, pos, id) -> openDetail(ma.shownFolders.get(pos)));
        ma.foldersList.setOnItemLongClickListener((p, view, pos, id) -> {
            MainActivity.Album d = ma.shownFolders.get(pos);
            ma.new SBuilder(ma).setTitle("Hide “" + d.name + "”?")
                    .setMessage("Its songs won't show in your library. Bring it back in Settings > Library > Hidden folders.\n\n" + d.artist)
                    .setPositiveButton("Hide", (dd, w) -> { ma.libraryLoader.setHiddenDir(d.artist, true); ma.libraryLoader.loadLocal(); ma.toast("Folder hidden"); })
                    .setNegativeButton("Cancel", null).show();
            return true;
        });
        frame.addView(ma.foldersList);

        ma.artistsList = list();
        ma.artistsAdapter = new ArtistAdapter(ma, ma.shownArtists);
        ma.artistsList.setAdapter(ma.artistsAdapter);
        ma.artistsList.setOnItemClickListener((p, view, pos, id) -> openDetail(ma.shownArtists.get(pos)));
        frame.addView(ma.artistsList);

        ma.detailBox = new LinearLayout(ma);
        ma.detailBox.setOrientation(LinearLayout.VERTICAL);
        ma.detailBox.setBackgroundColor(MainActivity.BG);
        LinearLayout dh = new LinearLayout(ma);
        dh.setGravity(Gravity.CENTER_VERTICAL);
        dh.setPadding(0, kit.dp(4), 0, kit.dp(8));
        ImageView back = kit.icon(R.drawable.ic_back, 36, MainActivity.TXT);
        back.setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6));
        back.setBackground(kit.round(MainActivity.CARD, Ui.circle(36)));
        back.setOnClickListener(x -> ma.libraryLoader.closeDetail());
        dh.addView(back);
        ma.detailTitle = kit.text("", Ui.TEXT_SUBTITLE, MainActivity.TXT, true);
        ma.detailTitle.setSingleLine(true); ma.detailTitle.setEllipsize(TextUtils.TruncateAt.END);
        ma.detailTitle.setPadding(kit.dp(12), 0, kit.dp(8), 0);
        dh.addView(ma.detailTitle, kit.lp(0, MainActivity.WC, 1));
        TextView playAll = kit.pill("Play", true);
        playAll.setOnClickListener(x -> { if (!ma.detailTracks.isEmpty()) { PlaybackState.get().setShuffle(false); PlayerService.playQueue(ma, ma.detailTracks, 0); } });
        dh.addView(playAll);
        ma.detailMore = kit.icon(R.drawable.ic_more, 38, MainActivity.TXT);
        ma.detailMore.setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8));
        ma.detailMore.setOnClickListener(x -> {
            if (ma.currentDetail == null) return;
            if (PlaylistOps.isPlaylist(ma.currentDetail)) { ma.playlistOps.showPlaylistMenu(x, ma.currentDetail); return; }
            final MainActivity.Album a = ma.currentDetail;
            final boolean isSmart = a.key != null && a.key.startsWith("smart:");
            boolean anyLocal = false; int dlable = 0;
            for (PlayerService.Track t : a.tracks) { if (!t.live && t.downloadUrl == null && !Taste.isOnline(t)) anyLocal = true; if (ma.trackMenu.canDownload(t)) dlable++; }
            final int dlCount = dlable;
            SheetMenu m = new SheetMenu(ma, x);
            m.title = a.name; m.headerArt = a.art;
            m.getMenu().add(0, 1, 1, "Play");
            m.getMenu().add(0, 2, 2, "Add to queue");
            m.getMenu().add(0, 5, 3, "Save as playlist");
            if (dlCount > 0) m.getMenu().add(0, 6, 4, "Download all (" + dlCount + ")");
            if (!isSmart && anyLocal) {
                m.getMenu().add(0, 3, 5, "Edit tags for all songs");
                m.getMenu().add(0, 4, 6, "Change cover for all songs");
            }
            final SmartRules.Rule rule = ma.smartLists.ruleOf(a);   // v20.1
            if (rule != null && !rule.builtin) {
                m.getMenu().add(0, 7, 7, "Edit rules");
                m.getMenu().add(0, 8, 8, "Delete smart playlist");
            }
            m.setOnMenuItemClickListener(it -> {
                switch (it.getItemId()) {
                    case 1: if (!a.tracks.isEmpty()) PlayerService.playQueue(ma, a.tracks, 0); break;
                    case 2: for (PlayerService.Track t : a.tracks) ma.playlistOps.addToQueueSilent(t); ma.toast("Added " + a.tracks.size() + " songs to queue"); break;
                    case 3: ma.tagEditor.batchTags(a.tracks); break;
                    case 4: ma.tagEditor.pickCover(a.tracks); break;
                    case 5: {
                        String start = a.name.replaceAll("\\s*•\\s*\\d+$", "") + " " + (Tr.on ? Jalali.dayMonth(System.currentTimeMillis()) : new java.text.SimpleDateFormat("d MMM", java.util.Locale.US).format(new java.util.Date()));   // v24.3
                        final List<PlayerService.Track> snap = new ArrayList<>(a.tracks);
                        ma.playlistOps.askPlaylistName("Save as playlist", start, n -> {
                            MainActivity.Album p = ma.playlistOps.createPlaylist(n);
                            int added = 0;
                            for (PlayerService.Track t : snap) {
                                boolean dup = false;
                                for (PlayerService.Track e : p.tracks) if (e.uri.equals(t.uri)) { dup = true; break; }
                                if (!dup) { p.tracks.add(t); added++; }
                            }
                            ma.playlistOps.savePlaylists(); filterLibrary();
                            ma.toast(added + " songs saved to “" + p.name + "”");
                        });
                        break;
                    }
                    case 7: ma.smartLists.edit(rule); break;
                    case 8: ma.smartLists.delete(rule); break;
                    case 6: {
                        int n = 0;
                        for (PlayerService.Track t : a.tracks) if (ma.trackMenu.canDownload(t)) { ma.trackMenu.download(t, false); n++; }
                        ma.toast("Downloading " + n + " songs");
                        break;
                    }
                }
                return true;
            });
            m.show();
        });
        dh.addView(ma.detailMore);
        ma.detailBox.addView(dh);
        ma.detailList = list();
        ma.detailAdapter = new TrackAdapter(ma, ma.detailTracks, false);
        ma.detailList.addHeaderView(buildDetailHero(), null, false);
        ma.detailList.setAdapter(ma.detailAdapter);
        ma.detailList.setOnItemClickListener((p, view, pos, id) -> {
            int i = pos - ma.detailList.getHeaderViewsCount();
            if (i >= 0 && i < ma.detailTracks.size() && !ma.multiSelect.onClick(ma.detailTracks, ma.detailTracks.get(i))) PlayerService.playQueue(ma, ma.detailTracks, i);
        });
        ma.detailList.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int st) { AuroraView.listMoving(st != SCROLL_STATE_IDLE); }
            public void onScroll(AbsListView v, int first, int vis, int total) { heroParallax(); }
        });
        ma.detailBox.addView(ma.detailList, kit.lp(MainActivity.MP, 0, 1));
        ma.detailBox.setVisibility(View.GONE);
        frame.addView(ma.detailBox);

        ma.librarySearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { onSearchTyped(); }   // v20.4: debounced on big libraries
        });
        setLibTab(0);
        return v;
    }

    View buildDetailHero() {
        ma.heroBox = new FrameLayout(ma);
        ma.heroBox.setLayoutParams(new AbsListView.LayoutParams(MainActivity.MP, MainActivity.WC));
        ma.heroBlur = new ImageView(ma);
        ma.heroBlur.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ma.heroBlur.setAlpha(0.55f);
        if (Build.VERSION.SDK_INT >= 31)
            ma.heroBlur.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(kit.dp(30), kit.dp(30), android.graphics.Shader.TileMode.CLAMP));
        ma.heroBox.addView(ma.heroBlur, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        View fade = new View(ma);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(MainActivity.BG & 0x00FFFFFF) | 0x33000000, (MainActivity.BG & 0x00FFFFFF) | 0x99000000, MainActivity.BG}));
        ma.heroBox.addView(fade, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.MP));
        ma.heroBox.setClipChildren(true);

        ma.heroInner = new LinearLayout(ma);
        ma.heroInner.setOrientation(LinearLayout.VERTICAL);
        ma.heroInner.setGravity(Gravity.CENTER_HORIZONTAL);
        ma.heroInner.setPadding(kit.dp(12), kit.dp(20), kit.dp(12), kit.dp(16));
        ma.heroCover = kit.art(Ui.LARGE);
        ma.heroCover.setElevation(kit.dp(14));
        LinearLayout.LayoutParams cl = kit.lp(kit.dp(190), kit.dp(190), 0); cl.bottomMargin = kit.dp(16);
        ma.heroInner.addView(ma.heroCover, cl);
        ma.heroTitle = kit.text("", Ui.TEXT_TITLE, MainActivity.TXT, true);
        ma.heroTitle.setGravity(Gravity.CENTER); ma.heroTitle.setMaxLines(2); ma.heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        ma.heroInner.addView(ma.heroTitle, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        ma.heroSub = kit.text("", Ui.TEXT_SMALL, MainActivity.SUB, false);
        ma.heroSub.setGravity(Gravity.CENTER); ma.heroSub.setPadding(0, kit.dp(4), 0, kit.dp(14));
        ma.heroInner.addView(ma.heroSub, kit.lp(MainActivity.MP, MainActivity.WC, 0));
        LinearLayout btns = new LinearLayout(ma);
        btns.setGravity(Gravity.CENTER);
        TextView play = kit.text("▶  Play", Ui.TEXT_LEAD, MainActivity.ON_ACC, true);
        play.setGravity(Gravity.CENTER); play.setPadding(kit.dp(26), kit.dp(12), kit.dp(26), kit.dp(12));
        play.setBackground(kit.gradient(Ui.PILL));
        play.setOnClickListener(x -> { if (!ma.detailTracks.isEmpty()) { PlaybackState.get().setShuffle(false); PlayerService.playQueue(ma, ma.detailTracks, 0); bounce(x); } });
        btns.addView(play);
        TextView shuf = kit.text("⤮  Shuffle", Ui.TEXT_LEAD, MainActivity.TXT, true);
        shuf.setGravity(Gravity.CENTER); shuf.setPadding(kit.dp(24), kit.dp(12), kit.dp(24), kit.dp(12));
        shuf.setBackground(kit.round(MainActivity.CARD2, Ui.PILL));
        LinearLayout.LayoutParams sl = kit.lp(MainActivity.WC, MainActivity.WC, 0); sl.setMarginStart(kit.dp(10));
        shuf.setOnClickListener(x -> {
            if (ma.detailTracks.isEmpty()) return;
            PlaybackState.get().setShuffle(true);
            PlayerService.playQueue(ma, ma.detailTracks, new java.util.Random().nextInt(ma.detailTracks.size()));
            bounce(x);
        });
        btns.addView(shuf, sl);
        ma.heroInner.addView(btns);
        ma.heroBox.addView(ma.heroInner, new FrameLayout.LayoutParams(MainActivity.MP, MainActivity.WC));
        return ma.heroBox;
    }

    void bounce(View v) {
        v.animate().cancel();
        v.setScaleX(0.88f); v.setScaleY(0.88f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
    }

    void fillHero(MainActivity.Album a) {
        if (ma.heroBox == null) return;
        String art = a.art;
        if (art == null) for (PlayerService.Track t : a.tracks) if (t.art != null) { art = t.art; break; }
        ImageLoader.load(ma, art, ma.heroCover, R.drawable.art_placeholder, 600);
        ma.heroBlur.setImageDrawable(null);
        if (art != null) ImageLoader.load(ma, art, ma.heroBlur, 0, 200);
        Tr.raw(ma.heroTitle).setText(a.name);
        long ms = 0;
        for (PlayerService.Track t : a.tracks) ms += t.duration;
        String sub = (a.artist != null && !a.artist.isEmpty() && !a.artist.equals(a.name) ? a.artist + " • " : "")
                + a.tracks.size() + (a.tracks.size() == 1 ? " song" : " songs")
                + (a.year > 0 ? " • " + (Tr.on ? Tr.faDigits(String.valueOf(a.year)) : String.valueOf(a.year)) : "") + (a.genre != null && !a.genre.isEmpty() ? " • " + a.genre : "");   // v20.0
        if (ms > 60000) {
            long min = ms / 60000;
            sub += " • " + (min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min");
        }
        ma.heroSub.setText(sub);
        ma.detailTitle.setAlpha(0f);
        ma.heroInner.setTranslationY(0); ma.heroInner.setAlpha(1f);
        ma.heroCover.setScaleX(0.7f); ma.heroCover.setScaleY(0.7f); ma.heroCover.setAlpha(0f);
        ma.heroCover.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(80).setDuration(420)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.3f)).start();
    }

    /** Hero scrolls slower than the list, fades out, and the small title in the top bar fades in. */
    void heroParallax() {
        if (ma.heroBox == null) return;
        int h = ma.heroBox.getHeight();
        if (h == 0) return;
        float scrolled;
        if (ma.detailList.getFirstVisiblePosition() > 0 || ma.heroBox.getParent() == null) scrolled = h;
        else scrolled = -ma.heroBox.getTop();
        float f = Math.max(0f, Math.min(1f, scrolled / (h * 0.7f)));
        ma.heroInner.setTranslationY(scrolled * 0.45f);
        ma.heroInner.setAlpha(1f - f);
        ma.heroBlur.setTranslationY(scrolled * 0.6f);
        float cs = 1f - 0.15f * f;
        ma.heroCover.setScaleX(cs); ma.heroCover.setScaleY(cs);
        ma.detailTitle.setAlpha(Math.max(0f, (f - 0.5f) * 2f));
    }

    /** v20.7: tells the background glow when a list starts and stops moving (see AuroraView.listMoving). */
    static final AbsListView.OnScrollListener AURORA_PAUSE = new AbsListView.OnScrollListener() {
        public void onScrollStateChanged(AbsListView v, int st) { AuroraView.listMoving(st != SCROLL_STATE_IDLE); }
        public void onScroll(AbsListView v, int first, int vis, int total) {}
    };

    ListView list() {
        ListView l = new ListView(ma);
        l.setDivider(null);
        l.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        l.setClipToPadding(false);
        l.setPadding(0, 0, 0, kit.dp(8));
        l.setVerticalScrollBarEnabled(false);
        l.setOnScrollListener(new Depth.Bend(AURORA_PAUSE));   // v20.7 glow rest; v24.9 scroll bend
        android.view.animation.AnimationSet rowIn = new android.view.animation.AnimationSet(true);
        rowIn.addAnimation(new android.view.animation.AlphaAnimation(0f, 1f));
        rowIn.addAnimation(new android.view.animation.TranslateAnimation(
                android.view.animation.Animation.RELATIVE_TO_SELF, 0, android.view.animation.Animation.RELATIVE_TO_SELF, 0,
                android.view.animation.Animation.ABSOLUTE, kit.dp(18), android.view.animation.Animation.ABSOLUTE, 0));
        rowIn.setDuration(240);
        rowIn.setInterpolator(new android.view.animation.DecelerateInterpolator());
        android.view.animation.LayoutAnimationController lac = new android.view.animation.LayoutAnimationController(rowIn, 0.06f);
        l.setLayoutAnimation(lac);
        Depth.listIntro(l);   // v24.6: rows fold in (v24.9: set after the plain slide, which used to replace it)
        l.setOnItemLongClickListener((p, v, pos, id) -> {
            Depth.lift(v);   // v24.9
            Object o = p.getItemAtPosition(pos);
            if (o instanceof PlayerService.Track) {
                List<PlayerService.Track> src = p == ma.songsList ? ma.shownSongs : p == ma.favList ? ma.shownFavs : p == ma.detailList ? ma.detailTracks : null;
                if (src != null) {   // v20.1: long-press starts select mode (⋮ still opens the song menu)
                    if (ma.multiSelect.isSource(src)) ma.multiSelect.toggle((PlayerService.Track) o);
                    else { ma.multiSelect.start(src, (PlayerService.Track) o); Touch.tick(v); }
                    return true;
                }
                ma.trackMenu.showTrackMenu(v, (PlayerService.Track) o); return true;
            }
            return false;
        });
        return l;
    }

    GridView grid() {
        GridView g = new GridView(ma);
        g.setOnScrollListener(new Depth.Bend(AURORA_PAUSE));   // v20.7; v24.9 scroll bend
        android.view.animation.AnimationSet tileIn = new android.view.animation.AnimationSet(true);
        tileIn.addAnimation(new android.view.animation.AlphaAnimation(0f, 1f));
        tileIn.addAnimation(new android.view.animation.ScaleAnimation(0.8f, 1f, 0.8f, 1f,
                android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f, android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f));
        tileIn.setDuration(320);
        tileIn.setInterpolator(new android.view.animation.OvershootInterpolator(1.2f));
        g.setLayoutAnimation(new android.view.animation.LayoutAnimationController(tileIn, 0.08f));
        Depth.gridIntro(g);   // v24.9: tiles spin in
        g.setNumColumns(2);
        g.setHorizontalSpacing(kit.dp(12));
        g.setVerticalSpacing(kit.dp(14));
        g.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        g.setClipToPadding(false);
        g.setPadding(0, kit.dp(4), 0, kit.dp(10));
        g.setVerticalScrollBarEnabled(false);
        return g;
    }

    void setLibTab(int i) {
        ma.libTab = i;
        ma.multiSelect.clear();
        for (int k = 0; k < ma.libTabs.length; k++) { TextView pk = ma.libTabs[k]; kit.setPill(pk, k == i); if (k == i) Depth.pop(pk); }
        Motion.hideNow(ma.detailBox);
        View sl = ma.songsList;
        sl.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        ma.favList.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        ma.playlistsPane.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        ma.albumsGrid.setVisibility(i == 3 ? View.VISIBLE : View.GONE);
        ma.artistsList.setVisibility(i == 4 ? View.VISIBLE : View.GONE);
        ma.foldersList.setVisibility(i == 5 ? View.VISIBLE : View.GONE);
        if (sl.getParent() instanceof android.view.ViewGroup) Depth.replay((android.view.ViewGroup) sl.getParent());   // v24.6
        updateEmpty();
    }

    void openDetail(MainActivity.Album a) {
        ma.navTok++;
        ma.multiSelect.clear();
        ma.currentDetail = a;
        ma.detailMore.setVisibility(View.VISIBLE);
        Tr.raw(ma.detailTitle).setText(a.name);
        ma.detailTracks.clear(); ma.detailTracks.addAll(a.tracks);
        ma.detailAdapter.notifyDataSetChanged();
        ma.detailList.setSelection(0);
        fillHero(a);
        Motion.enter(ma.detailBox, true, 1f, false);   // v17.0 shared transition
        ma.detailList.scheduleLayoutAnimation();
    }

    /** v20.4: above this many songs, typing waits a moment and the ranking runs on a background thread (M1). */
    static int ASYNC_FROM = 1500;
    static final long DEBOUNCE_MS = 120;
    private final Runnable debounced = this::filterLibrary;
    private final java.util.concurrent.atomic.AtomicInteger searchGen = new java.util.concurrent.atomic.AtomicInteger();
    private List<PlayerService.Track> sortedFor, sortedSongs;   // the user's sort, cached per library + sort mode
    private int sortedMode = -1; private boolean sortedRev;

    /** The search box changed: small libraries filter at once, big ones after a short pause. */
    void onSearchTyped() {
        if (lib.allLocal.size() < ASYNC_FROM) { filterLibrary(); return; }
        kit.ui.removeCallbacks(debounced);
        kit.ui.postDelayed(debounced, DEBOUNCE_MS);
    }

    /** One search pass, pure: the lists every tab shows plus the best-matches row. Safe on any thread (inputs are copies). */
    static final class Result {
        final List<PlayerService.Track> songs, favs;
        final List<MainActivity.Album> albums, artists, folders, playlists;
        final List<Object[]> top;
        Result(List<PlayerService.Track> sorted, List<PlayerService.Track> favs, List<MainActivity.Album> albums, List<MainActivity.Album> artists,
               List<MainActivity.Album> folders, List<MainActivity.Album> playlists, String q, boolean searching) {
            this.songs = SearchNorm.rankTracks(sorted, q);
            this.favs = SearchNorm.rankTracks(favs, q);
            this.albums = SearchNorm.rankGroups(albums, q, true);
            this.artists = SearchNorm.rankGroups(artists, q, false);
            this.folders = SearchNorm.rankGroups(folders, q, true);
            this.playlists = SearchNorm.rankGroups(playlists, q, false);
            this.top = searching ? topMatches(q, albums, artists, folders, playlists, 6) : new ArrayList<>();
        }
    }

    /** Main thread: the songs in the user's sort; sorted again only when the library or the sort changes. */
    List<PlayerService.Track> sortedSongs() {
        List<PlayerService.Track> snap = lib.snapshot();
        int mode = ma.sortMode; boolean rev = ma.sortReverse;
        if (sortedSongs == null || sortedFor != snap || sortedMode != mode || sortedRev != rev || snap.size() != lib.allLocal.size()) {
            List<PlayerService.Track> songs = new ArrayList<>(lib.allLocal);
            sortTracks(songs, mode, rev);
            sortedSongs = java.util.Collections.unmodifiableList(songs);
            sortedFor = snap; sortedMode = mode; sortedRev = rev;
        }
        return sortedSongs;
    }

    /** v20.0: Persian-aware search (SearchNorm): every word must match, best matches first in every tab. */
    void filterLibrary() {
        kit.ui.removeCallbacks(debounced);
        final String q = ma.librarySearch.getText().toString().trim();
        final boolean searching = SearchNorm.words(q).length > 0;
        final int gen = searchGen.incrementAndGet();
        final List<PlayerService.Track> sorted = sortedSongs();   // the user's sort also breaks ties between equal matches
        final List<PlayerService.Track> favs = new ArrayList<>(lib.favs);
        final List<MainActivity.Album> al = new ArrayList<>(lib.albums), ar = new ArrayList<>(lib.artists),
                fo = new ArrayList<>(lib.folders), pl = new ArrayList<>(lib.playlists);
        if (sorted.size() < ASYNC_FROM) { apply(new Result(sorted, favs, al, ar, fo, pl, q, searching), q, searching); return; }
        AppExecutors.bg().execute(() -> {   // v20.4 (M1): big library: rank off the main thread, keep only the newest answer
            final Result r;
            try { r = new Result(sorted, favs, al, ar, fo, pl, q, searching); }
            catch (Throwable t) { AppLog.w("LibraryScreen/search", t); return; }
            kit.ui.post(() -> { if (gen == searchGen.get()) apply(r, q, searching); });
        });
    }

    private void apply(Result r, String q, boolean searching) {
        ma.shownSongs.clear();
        ma.shownSongs.addAll(r.songs);
        ma.shownFavs.clear();
        ma.shownFavs.addAll(r.favs);
        ma.favAdapter.notifyDataSetChanged();
        ma.shownAlbums.clear();
        ma.shownAlbums.addAll(r.albums);
        ma.shownArtists.clear();
        ma.shownArtists.addAll(r.artists);
        ma.shownFolders.clear();
        ma.shownFolders.addAll(r.folders);
        ma.shownPlaylists.clear();
        ma.shownPlaylists.addAll(r.playlists);
        ma.foldersAdapter.notifyDataSetChanged();
        ma.playlistsAdapter.notifyDataSetChanged();
        ma.songsAdapter.notifyDataSetChanged();
        ma.albumsAdapter.notifyDataSetChanged();
        ma.artistsAdapter.notifyDataSetChanged();
        int[] counts = {ma.shownSongs.size(), ma.shownFavs.size(), ma.shownPlaylists.size(), ma.shownAlbums.size(), ma.shownArtists.size(), ma.shownFolders.size()};
        TextView[] tabs = ma.libTabs;
        for (int i = 0; i < tabs.length && i < TAB_NAMES.length; i++) {
            if (tabs[i] == null) continue;
            String name = Tr.on ? Tr.t(TAB_NAMES[i]) : TAB_NAMES[i];
            tabs[i].setText(searching ? name + " " + (Tr.on ? Tr.faDigits(String.valueOf(counts[i])) : String.valueOf(counts[i])) : name);
        }
        fillTopMatches(r.top);
        updateEmpty();
    }

    /** Kinds of group shown in the best-matches row. */
    static final String[] TOP_KINDS = {"Album", "Artist", "Folder", "Playlist"};

    /** Pure: the best groups across albums, artists, folders and playlists, at most [max], best first. */
    static List<Object[]> topMatches(String q, List<MainActivity.Album> albums, List<MainActivity.Album> artists,
                                     List<MainActivity.Album> folders, List<MainActivity.Album> playlists, int max) {
        String[] w = SearchNorm.words(q);
        List<Object[]> all = new ArrayList<>();   // {score, kind, album}
        if (w.length == 0) return all;
        List<List<MainActivity.Album>> src = java.util.Arrays.asList(albums, artists, folders, playlists);
        for (int k = 0; k < src.size(); k++) {
            List<Object[]> mine = new ArrayList<>();
            for (MainActivity.Album a : src.get(k)) {
                int s = SearchNorm.scoreGroup(w, a, k == 0 || k == 2);
                if (s > 0) mine.add(new Object[]{s, k, a});
            }
            java.util.Collections.sort(mine, (x, y) -> Integer.compare((Integer) y[0], (Integer) x[0]));
            for (int i = 0; i < mine.size() && i < 3; i++) all.add(mine.get(i));   // at most 3 of a kind
        }
        java.util.Collections.sort(all, (x, y) -> Integer.compare((Integer) y[0], (Integer) x[0]));
        return all.size() > max ? new ArrayList<>(all.subList(0, max)) : all;
    }

    private void fillTopMatches(List<Object[]> top) {
        if (topRow == null) return;
        topRow.removeAllViews();
        for (Object[] m : top) {
            final MainActivity.Album a = (MainActivity.Album) m[2];
            String kind = TOP_KINDS[(Integer) m[1]];
            TextView p = Tr.raw(kit.pill((Tr.on ? Tr.t(kind) : kind) + ": " + a.name, false));
            p.setSingleLine(true); p.setEllipsize(TextUtils.TruncateAt.END); p.setMaxWidth(kit.dp(240));
            LinearLayout.LayoutParams lp = kit.lp(MainActivity.WC, MainActivity.WC, 0); lp.setMarginEnd(kit.dp(8));
            p.setOnClickListener(x -> { ma.hideKeyboard(ma.librarySearch); openDetail(a); });
            topRow.addView(p, lp);
        }
        topHs.setVisibility(top.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Shuffle the whole library (the Shuffle all pill, and the empty queue's action). */
    void shuffleAll() {
        if (lib.allLocal.isEmpty()) { ma.toast("No songs found"); return; }
        PlaybackState.get().setShuffle(true);
        PlayerService.playQueue(ma, lib.allLocal, ma.rnd.nextInt(lib.allLocal.size()));
    }

    void updateEmpty() {
        if (ma.libraryEmpty == null) return;
        final String q = ma.librarySearch == null ? "" : ma.librarySearch.getText().toString().trim();
        int tab = ma.libTab;
        boolean shownEmpty = tab == 0 ? ma.shownSongs.isEmpty() : tab == 1 ? ma.shownFavs.isEmpty() : tab == 2 ? ma.shownPlaylists.isEmpty()
                : tab == 3 ? ma.shownAlbums.isEmpty() : tab == 4 ? ma.shownArtists.isEmpty() : ma.shownFolders.isEmpty();
        PageKit pk = ma.pageKit;
        switch (EmptyKit.libraryState(tab, lib.favs.isEmpty(), lib.playlists.isEmpty(), lib.allLocal.isEmpty(),
                ma.libraryLoader.has(ma.libraryLoader.audioPerm()), !q.isEmpty(), shownEmpty)) {
            case EmptyKit.LIB_NO_FAVS:
                pk.fillEmpty(ma.libraryEmpty, R.drawable.ic_heart_outline, "No favorites yet. Tap the heart on the player to add songs and stations", null, null);
                ma.libraryEmpty.setVisibility(View.VISIBLE); break;
            case EmptyKit.LIB_NO_PLAYLISTS:
                pk.fillEmpty(ma.libraryEmpty, R.drawable.ic_playlist_add, "No playlists yet. Use ⋮ → Add to playlist on any song", null, null);
                ma.libraryEmpty.setVisibility(View.VISIBLE); break;
            case EmptyKit.LIB_NO_MUSIC:   // same path as Settings › Rescan music
                pk.fillEmpty(ma.libraryEmpty, R.drawable.ic_library, "No music found on this phone yet", "Rescan music",
                        () -> { SongCache.forgetTags(ma); ma.libraryLoader.askPermissions(); ma.toast("Rescanning your music"); });
                ma.libraryEmpty.setVisibility(View.VISIBLE); break;
            case EmptyKit.LIB_NO_MATCH:   // same path as the Online search box
                pk.fillEmpty(ma.libraryEmpty, R.drawable.ic_search, "Nothing in your library matches that", "Search online",
                        () -> { ma.hideKeyboard(ma.librarySearch); ma.showTab(1); ma.onlineScreen.setOnlineMode(false); ma.searchScreen.openSearch(q); });
                ma.libraryEmpty.setVisibility(View.VISIBLE); break;
            case EmptyKit.LIB_KEEP: break;
            default: ma.libraryEmpty.setVisibility(View.GONE);
        }
    }

    void sortTracks(List<PlayerService.Track> l) { sortTracks(l, ma.sortMode, ma.sortReverse); }

    /** The user's song sort, pure: mode as in MainActivity.SORTS, optionally reversed. */
    static void sortTracks(List<PlayerService.Track> l, int mode, boolean reverse) {
        java.util.Comparator<PlayerService.Track> c;
        switch (mode) {
            case 1: c = SortKey.ARTIST_NAME_ORDER; break;   // v20.4 Persian alphabet (SortKey)
            case 2: c = SortKey.ALBUM_NAME_ORDER; break;
            case 3: c = (a, b) -> Long.compare(b.dateAdded, a.dateAdded); break;
            case 4: c = (a, b) -> Long.compare(b.duration, a.duration); break;
            case 5: c = (a, b) -> Integer.compare(a.year > 0 ? a.year : Integer.MAX_VALUE, b.year > 0 ? b.year : Integer.MAX_VALUE); break;   // v20.0
            default: c = SortKey.TITLE_ORDER;
        }
        if (mode != 0) { final java.util.Comparator<PlayerService.Track> base = c; c = (a, b) -> { int r = base.compare(a, b); return r != 0 ? r : SortKey.TITLE_ORDER.compare(a, b); }; }
        if (reverse) c = java.util.Collections.reverseOrder(c);
        java.util.Collections.sort(l, c);
    }

    void showSortMenu(View anchor) {
        SheetMenu m = new SheetMenu(ma, anchor);
        m.title = "Sort songs";
        for (int i = 0; i < MainActivity.SORTS.length; i++) m.getMenu().add(0, i, i, (i == ma.sortMode ? "✓  " : "     ") + "Sort by " + MainActivity.SORTS[i]);
        m.getMenu().add(0, 99, 99, (ma.sortReverse ? "✓  " : "     ") + "Reverse order");
        m.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 99) ma.sortReverse = !ma.sortReverse; else ma.sortMode = it.getItemId();
            ma.prefs.edit().putInt("sort", ma.sortMode).putBoolean("sortRev", ma.sortReverse).apply();
            filterLibrary();
            ma.toast("Sorted by " + MainActivity.SORTS[ma.sortMode].toLowerCase(java.util.Locale.ROOT) + (ma.sortReverse ? " (reversed)" : ""));
            return true;
        });
        m.show();
    }
}
