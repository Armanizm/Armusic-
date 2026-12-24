package com.arman.musicplayer;

import android.Manifest;
import android.app.DownloadManager;
import android.content.Intent;
import android.os.Environment;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.View;

/**
 * Track long-press menu, song info, play next/queue/share, downloads.
 * v16.3 (phase 3): moved verbatim out of MainActivity. Shared state stays on the activity ({@code ma});
 * only references to it were qualified, no logic changed.
 */
final class TrackMenu {
    final MainActivity ma; final UiKit kit; final LibraryState lib;

    TrackMenu(MainActivity ma) { this.ma = ma; this.kit = ma == null ? null : ma.kit; this.lib = ma == null ? null : ma.lib; }

    void showTrackMenu(View anchor, PlayerService.Track t) {
        SheetMenu m = new SheetMenu(ma, anchor);
        m.header = t;
        boolean local = t.uri.startsWith("content://");
        m.getMenu().add(0, 1, 1, "Play next");
        m.getMenu().add(0, 4, 2, "Add to queue");
        m.getMenu().add(0, 2, 3, ma.playlistOps.isFav(t) ? "Remove from favorites" : "Add to favorites");
        if (!t.live) m.getMenu().add(0, 9, 3, "Add to playlist…");
        if ("Deezer".equals(t.source)) m.getMenu().add(0, 11, 0, "▶ Full song in…");
        else if (!t.live) m.getMenu().add(0, 11, 9, "Find on YouTube, SoundCloud…");
        final MainActivity.Album inPl = ma.currentTab == 0 && ma.detailBox.getVisibility() == View.VISIBLE && ma.currentDetail != null && PlaylistOps.isPlaylist(ma.currentDetail) ? ma.currentDetail : null;
        if (inPl != null) m.getMenu().add(0, 10, 3, "Remove from this playlist");
        if (!t.live) m.getMenu().add(0, 5, 4, "Lyrics");
        if (local) {
            m.getMenu().add(0, 13, 4, "Go to album");
            m.getMenu().add(0, 14, 4, "Go to artist");
        }
        if (!t.live && !TextUtils.isEmpty(t.artist)) m.getMenu().add(0, 25, 2, "Artist page");
        if (!t.live) m.getMenu().add(0, 20, 2, "Songs like this");
        if (!t.live) m.getMenu().add(0, 22, 2, "Start radio");
        if (!t.live) m.getMenu().add(0, 21, 8, "Not for me");
        if (!t.live && !Taste.junkArtist(t.artist)) m.getMenu().add(0, 23, 8, Taste.blockSet(ma, "blockA").contains(Taste.key(t.artist)) ? "Recommend this artist again" : "Never recommend this artist");
        if (!t.live) m.getMenu().add(0, 15, 8, "Song info");
        if (!t.live) m.getMenu().add(0, 18, 8, ma.nowPlayingUi.noteFor(t).isEmpty() ? "Add note" : "Edit note");
        if (t.uri != null && t.uri.startsWith("content://media")) m.getMenu().add(0, 19, 8, "Change cover");
        final boolean spokenT = "Podcast".equals(t.source) || "Audiobook".equals(t.source);
        final boolean playedT = spokenT && ma.getSharedPreferences("played", MainActivity.MODE_PRIVATE).getBoolean(t.uri, false);
        if (spokenT) m.getMenu().add(0, 16, 1, playedT ? "Mark as unplayed" : "Mark as played");
        if ("Podcast".equals(t.source) && t.desc != null) m.getMenu().add(0, 17, 1, "Episode notes");
        if (spokenT) m.getMenu().add(0, 40, 1, "Chapters");   // v24.2
        else if (Cue.has(t)) m.getMenu().add(0, 40, 1, "Tracks in this file");   // v25.7 CUE sheet
        if ("Podcast".equals(t.source)) m.getMenu().add(0, 41, 8, "Podcast settings");
        if (t.live) m.getMenu().add(0, 42, 2, RadioRecorder.recording(t) ? Tr.t("Stop recording") + " (" + RadioRecorder.elapsed() + ")" : "Record this station");
        if (!spokenT) m.getMenu().add(0, 43, 8, RadioAlarm.isSet(ma) ? Tr.t("Alarm") + " " + RadioAlarm.clock(RadioAlarm.hour(ma), RadioAlarm.minute(ma)) + " • " + Tr.t("turn off") : (t.live ? "Wake up to this station" : "Wake up to this song"));
        if (canDownload(t)) m.getMenu().add(0, 3, 5, "Download");
        if (local) {
            m.getMenu().add(0, 6, 6, "Edit tags");
            m.getMenu().add(0, 24, 6, "Identify this song");
            m.getMenu().add(0, 8, 7, "Share");
            m.getMenu().add(0, 12, 7, "Set as ringtone");
            m.getMenu().add(0, 7, 8, "Delete from phone");
        }
        // v16.7: items of hidden sections (Settings › Show / hide sections) are left out
        for (java.util.Iterator<SheetMenu.Item> iter = m.items.iterator(); iter.hasNext(); )
            if (!Sections.on(ma, Sections.forTrackItem(iter.next().id))) iter.remove();
        final MainActivity.SheetClick act = it -> {
            switch (it.getItemId()) {
                case 16:
                    if (playedT) ma.getSharedPreferences("played", MainActivity.MODE_PRIVATE).edit().remove(t.uri).apply();
                    else {
                        ma.getSharedPreferences("played", MainActivity.MODE_PRIVATE).edit().putBoolean(t.uri, true).apply();
                        ma.getSharedPreferences("podpos", MainActivity.MODE_PRIVATE).edit().remove(t.uri).apply();
                    }
                    ma.toast(playedT ? "Marked as unplayed" : "Marked as played");
                    if (ma.lastEpRender != null) ma.lastEpRender.run();
                    break;
                case 24: ma.identifyScreen.identifyLocal(t); break;
                case 1: playNext(t); break;
                case 4: addToQueue(t); break;
                case 2: ma.playlistOps.toggleFav(t); Touch.tick(ma.getWindow().getDecorView()); break;   // v16.9
                case 3: download(t, true); break;
                case 5: ma.lyricsScreen.openLyrics(t); break;
                case 6: ma.tagEditor.editTags(t); break;
                case 7: ma.tagEditor.confirmDelete(t); break;
                case 8: share(t); break;
                case 12: ma.tagEditor.setRingtone(t); break;
                case 11: openFullSong(t); break;
                case 9: ma.playlistOps.addToPlaylistDialog(t); break;
                case 10: ma.playlistOps.removeFromPlaylist(inPl, t); break;
                case 13: goTo(t, true); break;
                case 14: goTo(t, false); break;
                case 15: songInfo(t); break;
                case 17: ma.spokenScreen.episodeInfo(t); break;
                case 18: ma.nowPlayingUi.editNote(t); break;
                case 19: ma.tagEditor.pickCover(java.util.Collections.singletonList(t)); break;
                case 20: ma.discoverScreen.openSimilar(t); break;
                case 25: ma.artistPages.openArtistByName(t.artist, t.source); break;
                case 40: ma.podcastUi.chapters(t); break;
                case 41: ma.podcastUi.settings(t.album != null && !t.album.isEmpty() ? t.album : t.artist); break;
                case 42: ma.radioUi.record(t); break;
                case 43: ma.radioUi.alarm(t); break;
                case 22: ma.discoverScreen.startRadio(t); break;
                case 21: Taste.dislike(ma, t); ma.toast("Got it. Mixes will skip this one"); break;
                case 23: { boolean b = Taste.toggleBlock(ma, "blockA", Taste.key(t.artist)); ma.toast(b ? "Won't recommend " + t.artist + " again" : t.artist + " can be recommended again"); break; }
            }
            return true;
        };
        // v16.7: short main sheet (Play next, Add to queue, Favorites, Add to playlist…, Lyrics, Share, plus
        // Remove from this playlist / Mark as played when they apply) and "More…" with every other item as before.
        java.util.List<Integer> full = new java.util.ArrayList<>();
        java.util.Map<Integer, String> titles = new java.util.HashMap<>();
        for (SheetMenu.Item it : m.items) { full.add(it.id); titles.put(it.id, it.title); }
        java.util.List<java.util.List<Integer>> parts = MenuSplit.split(full);
        final SheetMenu more = new SheetMenu(ma, anchor);
        more.header = t;
        int ord = 0;
        for (int id : parts.get(1)) more.getMenu().add(0, id, ord++, titles.get(id));
        more.setOnMenuItemClickListener(act);
        SheetMenu main = new SheetMenu(ma, anchor);
        main.header = t;
        ord = 0;
        for (int id : parts.get(0)) main.getMenu().add(0, id, ord++, titles.get(id));
        if (!parts.get(1).isEmpty()) main.getMenu().add(0, MenuSplit.MORE_ID, ord, "More…");
        main.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == MenuSplit.MORE_ID) { more.show(); return true; }
            return act.onMenuItemClick(it);
        });
        main.show();
    }

    void goTo(PlayerService.Track t, boolean album) {
        MainActivity.Album hit = null;
        for (MainActivity.Album a : album ? lib.albums : lib.artists)
            if (album ? a.key.equals(LibraryLoader.albumKey(t)) : a.key.equals(AlbumModel.artistKey(t))) { hit = a; break; }
        if (hit == null) for (MainActivity.Album a : album ? lib.albums : lib.artists) {   // v20.0: a queue copy may lack the album artist
            for (PlayerService.Track x : a.tracks) if (x.uri != null && x.uri.equals(t.uri)) { hit = a; break; }
            if (hit != null) break;
            if (!album && a.key.equals(SearchNorm.norm(t.artist))) { hit = a; break; }
        }
        if (hit == null) { ma.toast("Not found in your library"); return; }
        if (ma.nowPlaying.getVisibility() == View.VISIBLE) ma.nowPlayingUi.closeNowPlaying();
        ma.showTab(0);
        ma.libraryScreen.openDetail(hit);
    }

    static String fmtSize(long b) {
        if (b <= 0) return "";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.0f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB", b / (1024.0 * 1024));
    }

    void songInfo(PlayerService.Track t) {
        AppExecutors.bg().execute(() -> {
            final StringBuilder sb = new StringBuilder();
            sb.append("Title: ").append(t.title).append("\n");
            if (!TextUtils.isEmpty(t.artist)) sb.append("Artist: ").append(t.artist).append("\n");
            if (!TextUtils.isEmpty(t.album)) sb.append("Album: ").append(t.album).append("\n");
            if (t.duration > 0) sb.append("Length: ").append(MainActivity.fmt((int) t.duration)).append("\n");
            if (t.uri.startsWith("content://")) {
                try (Cursor c = ma.getContentResolver().query(Uri.parse(t.uri), new String[]{MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATA,
                        MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.DATE_ADDED}, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        String sz = fmtSize(c.getLong(0));
                        if (!sz.isEmpty()) sb.append("Size: ").append(sz).append("\n");
                        int y = c.getInt(2);
                        if (y > 0) sb.append("Year: ").append(y).append("\n");
                        long da = c.getLong(3);
                        if (da > 0) sb.append("Added: ").append(Jalali.show(da * 1000)).append("\n");
                        if (c.getString(1) != null) sb.append("Path: ").append(c.getString(1)).append("\n");
                    }
                } catch (Exception ignored) { AppLog.w("TrackMenu/songInfo", ignored); }
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(ma, Uri.parse(t.uri));
                    String mime = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
                    String br = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE);
                    String sr = Build.VERSION.SDK_INT >= 31 ? r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE) : null;
                    String genre = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE);
                    if (mime != null) sb.append("Format: ").append(mime.replace("audio/", "").toUpperCase(java.util.Locale.ROOT)).append("\n");
                    if (br != null) sb.append("Bitrate: ").append(Integer.parseInt(br) / 1000).append(" kbps\n");
                    if (sr != null) sb.append("Sample rate: ").append(String.format(java.util.Locale.US, "%.1f kHz", Integer.parseInt(sr) / 1000.0)).append("\n");
                    if (genre != null && !genre.isEmpty()) sb.append("Genre: ").append(genre).append("\n");
                } catch (Exception ignored) { AppLog.w("TrackMenu/songInfo#2", ignored); }
                try { r.release(); } catch (Exception ignored) { AppLog.w("TrackMenu/songInfo#3", ignored); }
            } else if (t.source != null) sb.append("Source: ").append(t.source).append("\n");
            int plays = Stats.obj(ma, "counts").optInt(t.uri);
            sb.append("Plays: ").append(plays);
            long last = Stats.obj(ma, "last").optLong(t.uri);
            if (last > 0) sb.append("\nLast played: ").append(Tr.on ? Jalali.dateTime(last) : new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.US).format(new java.util.Date(last)));
            kit.ui.post(() -> ma.new SBuilder(ma).setTitle("Song info").setMessage(sb.toString())
                    .setPositiveButton("OK", null).show());
        });
    }

    void playNext(PlayerService.Track t) {
        if (PlayerService.current() == null) { PlayerService.playQueue(ma, java.util.Collections.singletonList(t), 0); return; }
        PlaybackState.get().queue().add(PlaybackState.get().index() + 1, t);
        ma.toast("“" + t.title + "” plays next");
        if (ma.currentTab == 2) ma.queueScreen.refreshQueue();
    }

    void addToQueue(PlayerService.Track t) {
        if (PlayerService.current() == null) { PlayerService.playQueue(ma, java.util.Collections.singletonList(t), 0); return; }
        PlaybackState.get().queue().add(t);
        ma.toast("Added to queue");
        if (ma.currentTab == 2) ma.queueScreen.refreshQueue();
    }

    void share(PlayerService.Track t) {
        if (t.uri.startsWith("deezer:") || t.uri.startsWith("http")) {
            String link = t.uri.startsWith("deezer:") ? "https://www.deezer.com/track/" + t.uri.substring(7) : t.uri;
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, t.title + (TextUtils.isEmpty(t.artist) ? "" : " - " + t.artist) + "\n" + link);
            ma.startActivity(Intent.createChooser(i, "Share song"));
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("audio/*");
        i.putExtra(Intent.EXTRA_STREAM, Uri.parse(t.uri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ma.startActivity(Intent.createChooser(i, "Share song"));
    }

    void openFullSong(PlayerService.Track t) {
        String q = MainActivity.enc(t.title + " " + (t.artist == null ? "" : t.artist));
        String[] names = {"YouTube Music", "YouTube", "SoundCloud", "Audiomack", "Deezer", "Spotify"};
        String[] urls = {"https://music.youtube.com/search?q=" + q, "https://www.youtube.com/results?search_query=" + q,
                "https://soundcloud.com/search?q=" + q, "https://audiomack.com/search?q=" + q,
                t.uri.startsWith("deezer:") ? "https://www.deezer.com/track/" + t.uri.substring(7) : "https://www.deezer.com/search/" + q,
                "https://open.spotify.com/search/" + q.replace("+", "%20")};
        ma.new SBuilder(ma).setTitle("Listen to the full song")
                .setItems(names, (d, w) -> {
                    try { ma.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(urls[w]))); }
                    catch (Exception e) { ma.toast("No app can open this link"); }
                }).show();
    }

    boolean canDownload(PlayerService.Track t) { return t.downloadUrl != null && !t.live; }

    void download(PlayerService.Track t, boolean announce) {
        if (!canDownload(t)) { ma.toast(t.live ? "Live radio can't be downloaded" : "The artist hasn't allowed downloads for this track"); return; }
        if (Build.VERSION.SDK_INT < 29 && !ma.libraryLoader.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            ma.pendingDownload = t;
            ma.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
            return;
        }
        try {
            String ext = t.downloadUrl.toLowerCase(java.util.Locale.ROOT).contains(".ogg") ? ".ogg" : ".mp3";
            String name = MainActivity.safeName((TextUtils.isEmpty(t.artist) ? "" : t.artist + " - ") + t.title) + ext;
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(t.downloadUrl));
            r.setTitle(t.title);
            r.setDescription("Armusic download");
            if (ma.prefs.getBoolean("dlWifi", false)) {   // v14: wait for Wi-Fi
                r.setAllowedOverMetered(false); r.setAllowedOverRoaming(false);
                if (announce && SoundRank.metered(ma)) { announce = false; ma.toast("“" + t.title + "” will download on Wi‑Fi"); }
            }
            r.addRequestHeader("User-Agent", "Armusic/3.7 (Android)");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (PlayerService.epFile(t) != null) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_PODCASTS, PlayerService.epRel(t));
            else r.setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "Armusic/" + name);
            r.allowScanningByMediaScanner();
            ((DownloadManager) ma.getSystemService(MainActivity.DOWNLOAD_SERVICE)).enqueue(r);
            if (announce) ma.toast("Downloading “" + t.title + "” to " + (PlayerService.epFile(t) != null ? "Podcasts/Armusic (plays offline in the app)" : "Music/Armusic"));
        } catch (Exception e) {
            ma.toast("Couldn't start the download");
        }
    }
}
