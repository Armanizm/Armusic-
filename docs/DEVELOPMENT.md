# Armusic (com.arman.musicplayer)

## Build (v16.2 and later)
The project is a single-module **Gradle** Android project (AGP 8.5.2, Gradle 8.7 wrapper):

    ./gradlew assembleRelease        # -> build/outputs/apk/release/Armusic-release.apk (signed)
    ./build.sh                       # same, then copies it to ./Armusic.apk and prints the signer digest
    ./gradlew test                   # all JVM unit tests in test/ (debug + release variants)
    ./gradlew testReleaseUnitTest    # same tests, release variant only
    ./build.sh check                 # v18.3 gate: unit tests + lint; fails on any lint error or more warnings
                                     # than lint-baseline-count.txt (76). Lower the number when you fix warnings.

Layout is unchanged: Java in `src/`, resources in `res/`, `AndroidManifest.xml` at the root.
Package, versionCode/versionName and SDK levels are in `build.gradle` (no longer in the manifest).

Signing: `keystore.jks` + `keystore.properties` (storePassword, keyPassword, keyAlias; optional storeFile).
Always the same keystore (cert SHA-256 5A:87:30:21:…:D6:CE), otherwise updates won't install over the
existing app. Never print or commit the passwords.


## Now Playing title (v20.9)
- A long title scrolls with a soft fade on both edges (`setHorizontalFadingEdgeEnabled`, 18 dp) instead of a hard cut
  ("Safe I Am Here" showed as "Safe…" with half an S). Checked against a 20.8 screenshot on the Poco X6 Pro.

## Radio that doesn't go dark (v20.8)
- **radio-browser mirrors** (`Net.radioTries`): every radio-browser call (Persian / Iran rows, tag stations, station
  search, artist-page stations) tries the server that last worked, then de1, then de2 and fi1. All three HTTPS-only in
  `network_security_config.xml`. Before, de1 down meant every radio row empty.
- **Waveform playhead** (`WaveSeekBar`): a thin bar at the current position, unplayed bars a little brighter (0x40),
  so progress shows from the first second and on artwork whose colour is close to the accent.
- Tests: `V208Test` (3). Not device-tested.

## Looks right on every phone (v20.7)
- **No black bars** (`Edge.window`): the window background is the theme colour (Theme.Material's is black), so a phone
  that keeps a bar outside the app (Samsung 3-button navigation on the S21 Ultra; the A15's letterboxed/cutout window)
  shows the app's colour there. Cutout mode is ALWAYS on Android 11+ (`Edge.cutoutMode`), SHORT_EDGES on 9–10.
  If an A-series Samsung still shows bands: Settings › Display › Camera cutout / Full screen apps › Armusic › Full screen.
- **Now Playing chip row** (Drive, A-B, Sleep timer, Lyrics, EQ, speed): single line, and their text follows the system
  font size only up to 1.15× (`UiKit.capFontScale`). Samsung's larger font steps wrapped "Sleep timer" into two lines.
- **Smooth Library scroll** (`AuroraView`, `VisualizerView.background`): the background glow and the blurred background
  visualizer run at ~30 fps (`FRAME_MS` 33) and stop while any list or grid is dragged or flung
  (`LibraryScreen.AURORA_PAUSE` → `AuroraView.listMoving`), resuming when it rests. Three near-screen-size gradients
  plus a 60 dp blur on every 120 Hz QHD frame were what stuttered on the S21 Ultra.
- **Tidy song names** (`CleanTags`, Settings › Library › Tidy song names, pref `cleanTags`, on): the scan (and the
  Android Auto scan) hides "Telegram: @x", "(@handle)", "[t.me/…]", links and ".mp3" in titles, artists and albums.
  An artist that is only a channel counts as unknown; with no artist, "Artist - Title" is split. Display only: files and
  tags are untouched, play counts are keyed by uri so nothing is lost; never leaves a name empty.
- **Persian titles line up** in song rows and the mini player (`TEXT_ALIGNMENT_VIEW_START`) instead of jumping right.
- **Loading rows visible**: skeleton bars 0x2E on dark themes (was 0x1F, invisible on Purple Haze behind the glow), so
  "Your sound" no longer looks like an empty section while it loads.
- **Now Playing hint** ("Swipe the artwork to skip • tap to change the visualizer") shows on the first 3 openings only
  (pref `npHintSeen`).
- Tests: `CleanTagsTest` (5), `V207SmoothTest` (3). Not device-tested.

## Fast & Persian-correct (v20.4)
- **Persian alphabetical order** (`SortKey`): every name sort (Songs by title/artist/album, Albums, Artists, Folders,
  album/artist/folder song order ties, smart-list title/album sorts, Android Auto smart lists) uses a key built from
  `SearchNorm.norm` plus the Persian letter rank ء ا ب پ ت ث ج چ ح خ د ذ ر ز ژ س ش ص ض ط ظ ع غ ف ق ک گ ل م ن و ه ی.
  Script order: digits, Persian, Latin, others. Arabic ي/ك sort with ی/ک. Keys are cached on Track (`sk`) / Album (`sk`).
- **Search speed (M1):** normalized song fields are split once (`Track.nf`), group names/sub-lines are cached
  (`SearchNorm.groupName/groupSub`), the sorted song list is cached per library snapshot + sort mode. From
  `LibraryScreen.ASYNC_FROM` (1500) songs, typing is debounced 120 ms and ranking runs on `AppExecutors.bg()`; a
  generation counter keeps only the newest answer. Smaller libraries filter at once on the main thread (as before).
- **Scan order (M4):** `LibraryLoader.scanGen`: a scan that finishes after a newer one started is dropped, and only the
  newest scan queues the delayed Sound/cover pass. The scan thread also builds sort/search keys.
- **Android Auto smart lists (M2):** `AutoCatalog.smartCached` reuses the evaluated lists while songs, favourites, play
  stats, rules and the hour are unchanged; `SmartRules.Cond` normalizes its value once; text rules use cached fields.
- **One artist per spelling (L4):** artists are grouped by `AlbumModel.artistKey` (normalized); the list shows the most
  common spelling. `TrackMenu.goTo` uses the same key.
- Tests: `V204SortSpeedTest` (Persian order, Arabic spellings, scripts, smart sort, artist spellings, scan generations,
  smart cache key, rule value cache, 10k synthetic library timing).

## Settings redesign (v20.3)
Settings now has seven pages, in this order: **Playback, Sound, Appearance, Library, Online, Backup & help, Advanced**.
Where every item sits is one table, `SettingsLayout.SECTIONS` (page → card title → item ids). Rows are still built in
`SettingsScreen` / `MoreUi` / `ExtraFeatures`, but each is registered with `SetUi.put(id, view)` or `SetUi.group(id)`,
and `SetUi.arrange()` places them in that order. `SetUi.missing` / `SetUi.unplaced` must stay empty (tested).
- Language is no longer a card: the **EN | فا** toggle sits in the Settings header, on the side opposite the back
  button (right in English, left in Persian). Switching saves `lang` and recreates the activity; Settings reopens.
  The Settings search still finds it ("language", "زبان", …).
- «Colors from album art» (`artColors`) and «Colours follow the cover» (`coverTint`) are one switch. Both keys are
  still what the app reads; the switch shows on when either was on and sets both. Nothing is rewritten on upgrade.
- Moved: 10-band EQ → Sound; Setup guide and Report a problem → Backup & help; pre-amp, resume long tracks, glass
  transparency, soft-focus lyrics, visualizer per song, visualizer background, nav reset, launch animation, live
  wallpaper, clear favorites, AudD token, floating mic, API keys in backup, error report, phone check/test → Advanced.
- Tests: SettingsLayoutTest (5), SettingsRoboTest (5); AppRoboTest opens all seven pages.

## Structure (v20.2, coupling step 4)
- **`UiKit`** (field `kit`): the view kit (`dp`, `lp`, `text`, `pill`, `setPill`, `round`, `gradient`, `icon`, `art`, `input`) and the screen's main-thread Handler moved out of MainActivity. MainActivity keeps one-line delegates; `ma.ui` and `kit.ui` are the same Handler object. Every screen helper with a `ma` field now also holds `kit` (and `lib` where it uses the library) and calls them directly.
- **`LibraryState`** (field `lib`): `allLocal`, `localSnap`, `albums`, `artists`, `folders`, `playlists`, `favs` (same list objects, same main-thread rule). `setScan(list, groups)` replaces the songs, publishes the background copy and the album/artist/folder groups in one call (LibraryLoader used to do the five steps by hand).
- **Executors**: `MainActivity.bgPool` → `AppExecutors.bg()`, `MainActivity.newNet()` → `AppExecutors.newScreenPool()`. Sizes, priorities, thread names and the drop-after-shutdown rule are unchanged.
- **Coupling gate**: `./build.sh check` fails when `ma.` references in `src/` rise above `ma-count-baseline.txt` (2,901). Before this release: 4,877. MainActivity 1,007 → 926 lines.
- **Review remainders**: report scrub (N7) also hides 2–3 letter Persian names, capitalised 3-letter Latin names that are not code words (`scrubbable`), half-space (ZWNJ) variants and lower-case phrases; on the main thread `Rg.gainFor` asks only the memory cache (`SongCache.inMem`), a miss goes the existing background-read + 300 ms ramp path, and `SongCache.warm` fills memory with the newest 600 rows when the service starts; `PlayerWidget` refreshes its buttons on `MY_PACKAGE_REPLACED` (widgets placed before 19.0 get token buttons without waiting for a song). Shuffle read-ahead was already complete in 19.4 (`plannedShuffle`); nothing added.
- Tests: `V202StructureTest` (7). Not device-tested.

## Power listener (v20.1)
- **Multi-select** (`MultiSelect`): long-press a song in Songs, Favorites or an open album / artist / folder / playlist / smart list to start; taps then tick songs (in that list only). Bar: ✕, count, Select all (twice = none), then Play, Play next, Add to queue, Add to playlist (new or existing, no duplicates), Edit tags (the existing batch editor, phone files only), Share (ACTION_SEND_MULTIPLE, phone files only), Delete (own confirmation; one system request on Android 11+ via `createDeleteRequest`, request code 12; one by one below; songs leave the queue, favourites and playlists), Remove from playlist (in a playlist). Back, ✕, changing tab, opening or closing a list end it. The ⋮ button still opens the song menu; long-press no longer does in these three lists.
- **Named queues** (`SavedQueues`, Store `ui/namedQueues`): Queue › Save › "Save as a named queue" (default name «صف ۱» / Queue 1); Queue › Queues lists them (switch / delete) plus "Earlier queues…" (the automatic history from before). Up to 10, the oldest goes first; the same name replaces. Included in backups (Store).
- **Smart playlists** (`SmartRules`, `SmartLists`, Store `ui/smartLists`): built-in Most played, Recently added (30 days), Not played lately (played, but not in 30 days), Never played, This year's music; your own lists with up to 4 rules (times played, last played / added days ago, year, genre, folder, artist, album, favourite, length) joined by ALL or ANY, an order and a limit. Text rules use the Persian-aware matching. Library › Playlists › Smart playlists; ⋮ on your own list: Edit rules / Delete. Android Auto shows them under "Smart playlists" (shuffled lists keep one order per day so the car's ids stay valid).
- **Android Auto** albums now play disc → track and artists year → album → track (the car reads the same extra columns); car search is Persian-aware.
- Tests: `SmartRulesTest` (7: built-ins, every rule type, ALL/ANY, sort, limit, storage, validation, saved queues, the multi-select model, the Auto smart node), `LibraryScreensRoboTest` (5, real activity with a fake 50-song library: album order, Persian search, multi-select → playlist, back/tab end select mode, named queue round trip, a smart playlist opened as a list). `AutoBrowseTest` root now has 7 nodes. Not device-tested.

## Library done right (v20.0)
- **Album data** (`AlbumModel`, `LibraryLoader.loadLocal`): the scan reads MediaStore TRACK (disc × 1000 + track), YEAR and `album_artist`, plus `disc_number` / `genre` on Android 11+ (the genre tables below 11). A provider that rejects an extra column falls back to the old column set. Songs without a track tag take the number from the file name ("03 - Song.mp3", "1-04 Song.flac"). New `Track` fields `disc`, `track`, `year`, `albumArtist`, `genre` (optional JSON keys `tn`, `yr`, `aa`, `gn`; older data loads with zeros).
- **Order**: album = disc → track (unnumbered last) → title; artist page = year → album → track; a one-album folder plays in album order, a mixed folder stays A→Z. Album gain (ReplayGain album mode) now really gets albums in order.
- **Album artist / compilations**: a tagged album artist wins; "Various Artists"/"VA" tags and albums where no artist has more than half the songs show «هنرمندان مختلف» / Various Artists. The Artists list groups by album artist when tagged (so "X feat. Y" stays under X), never under "Various". A tagged album artist also keeps an album together when it is named like its folder. Year and genre show on album tiles and the album header; Sort by Year; the Decades and Genres pickers use the scan data.
- **Auto-rescan** (`LibraryWatch`): a MediaStore ContentObserver, debounced (2.5 s quiet, 12 s between scans), checks a cheap (_ID, DATE_MODIFIED) signature on a background thread and rescans only when it changed. In the background it only marks the change and rescans on return.
- **Persian-aware search** (`SearchNorm`): ي/ى/ئ→ی, ك→ک, ة→ه, ۀ→ه‌ی, أ/إ/آ→ا, diacritics and tatweel removed, ZWNJ/punctuation = space, a word typed without its ZWNJ still matches, Persian/Arabic/Latin digits equal, case-folded. Every query word must match (any field, any order). Ranked: exact > field start > word start > inside; title > artist > album. Every Library tab is ranked, tab pills show counts while searching, and a "best matches" row offers the top albums, artists, folders and playlists.
- **First-run guide** (`FirstRun`): language, which folders count as music (voice-note / recording folders start unticked), Simple (core + Radio) or Full sections. Once on a fresh install (an update marks it done), skippable, Back goes a step back; Settings › Show / hide sections › Setup guide opens it again.
- Tests: `AlbumModelTest` (15), `SearchNormTest` (10), `FirstRunTest` (7), `FirstRunRoboTest` (2). Not device-tested.

## Review fixes (v19.4)
- **Background readers** (N1): SmartMixes (`tasteLib`, `tasteArtists`) and Release Radar read `localSnap` and a favourites copy taken before the job starts, never live `allLocal`/`favs`.
- **Shuffle tag pre-read** (N2): the next shuffle song is picked ahead (`plannedShuffle`, kept until used or until the current song/queue changes), so `prefetchNextTags` and gapless read the song that really plays next. A gain change from a late tag read glides over 300 ms (`rampGain`, volume and LoudnessEnhancer) instead of stepping.
- **Service start gate** (N4): `onStartCommand` ignores everything except media-button intents and intents carrying the install token (`acceptStart`); the internal no-action start in `onUpdateNotification` now carries the token.
- **Database** (N5): `Store` uses write-ahead logging; the one-time SongCache migration writes in transactions of 200 rows (`migrateInto` + `Sink`). "Rescan music" forgets cached ReplayGain tags (`SongCache.forgetTags`), keeping measured loudness.
- **In-process controls** (N6): the Media3 session (Bluetooth, Auto, lock screen) calls the running service directly (`PlayerService.direct`); only when it is not running does it send the usual intent.
- Tests: `V194FixesTest` (8). Not device-tested.

## TextKit (v19.3, coupling step 3)
- The pure text helpers in MainActivity (`mmss`, `fmt`, `normTitle`, `cleanTitle`, `safeName`, `enc`) moved to `TextKit` (no Android state, any thread). MainActivity keeps one-line static delegates, so every caller is unchanged. MainActivity 1,021 → 996 lines.
- Tests: `TextKitTest` (3, incl. delegate equivalence). 289 tests. Not device-tested.

## Player settings holder (v19.2, coupling step 2)
- The mutable shared player settings that were `public static` on PlayerService (crossfade, A-B points, sleep timer time / end-of-song / last extension, speed, pitch, balance) now live in `PlayerSettings` as `static volatile` fields. Screens use `PlayerSettings.x`; PlayerService reads them through `import static PlayerSettings.*`, so its logic is untouched. Still on PlayerService (not settings): `inst`, `listener`, `status`, `sessionId`, `autoFeed` (UI hooks / live state).
- Tests: `PlayerSettingsTest` (2: defaults, every field static+volatile and gone from PlayerService). 286 tests. Not device-tested.

## Library snapshot (v19.1, coupling step 1)
- `MainActivity.allLocal` is a plain list the main thread clears and refills on each rescan; three background jobs iterated it (Decades and Genres pickers, M3U import), which could see a half-filled list or throw ConcurrentModificationException. New `LibrarySnapshot` (`ma.localSnap`): the main thread publishes an unmodifiable copy right after refilling `allLocal`; background code reads `ma.localSnap.get()` instead. The problem report uses it too. No behaviour change otherwise.
- Tests: `LibrarySnapshotTest` (3, incl. a concurrent replace/read check). 284 tests. Not device-tested.

## Hardening (v19.0)
- Report a problem: «دیدن گزارش» first builds the report in the background and shows the **whole text** that will be shared (for a long report: the caption and the attached file's text); only then does the button become «فرستادن گزارش», and it shares exactly that text. Editing the description resets the preview.
- Scrubbing (`ProblemReport.scrub`): in crash traces and the log, `content://`, `file://` and web links, phone paths (`/storage/…`, `/sdcard/…`, … incl. names with spaces/brackets) and whole-word library names (song titles, artists, albums, folder names, ≥4 characters, common words skipped) become `<content-uri>`, `<file-uri>`, `<url>`, `<path>`, `<song>`, `<artist>`, `<album>`, `<folder>`. The user's own description is kept as written.
- `ThreadGuard`: a background-thread crash is still logged (app keeps running) and now also leaves a `bg` pending marker (`CrashStore.markBackground`, never replaces a closing crash's marker); next launch asks «Armusic به خطا خورد».
- PlayerService control token: play/toggle/next/prev/stop intents are honoured only with the per-install random token (`EXTRA_TOKEN`, 128-bit, prefs "keys", excluded from backup) that the app's own intents, notification buttons and widget carry (`PlayerService.control`). Others are ignored (the service still calls startForeground once if Android requires it, then returns to its normal state). Media buttons, the Media3 session and the Android Auto allow-list are unchanged; the service stays exported.
- EQ: when a song's PCM is 24/32-bit integer the 10-band EQ passes it through; the EQ screen now says so (`EqProcessor.bypassedEncoding`).
- Accessibility: floating player/Identify bubbles click through `performClick`; WaveSeekBar overrides `performClick`, reports itself as a seek bar and supports TalkBack scroll actions (±5 %); mini player and Now Playing artwork offer «آهنگ بعدی»/«آهنگ قبلی» as TalkBack actions. Lint ClickableViewAccessibility 12 → 2 (the two bubbles are plain ImageViews; lint still asks for a subclass). Baseline 86 → 76.
- Tests: `HardeningTest` (8) + 3 token tests in `PlayerServiceRoboTest`. 281 tests. Not device-tested.

## Volume safety (v18.9)
- Untagged songs (gain only estimated from the first 15 s): turned down freely (up to -6 dB) but up by at most **+2 dB** (`Rg.UNTAGGED_MAX_DB`, `AudioFx.MAX_UP_DB`); was up to +6 dB.
- One ceiling for LoudnessEnhancer: Volume boost + automatic boost ≤ 10 dB (`Rg.totalBoostMb`, `MAX_TOTAL_MB` 1000 mB). The user's own boost is always honoured; the automatic part only fills what is left, and when the song's tags give a peak, only up to that peak's headroom.
- Tag reading never runs on the main thread: `Rg.gainFor` reads only the cache; on a miss the song starts with a cut-only gain, `Rg.prefetch` reads the tags on `AppExecutors.io()` and `applyGain` runs again when they arrive (same song still playing). The next song in the queue (and the gapless-queued one) is pre-read.
- Per-song caches moved out of the ever-growing prefs "rg" and "fx2" into `SongCache`: table `songfx` in the existing armusic.db (Store DB version 2), max 4000 rows (oldest written pruned), plus an in-memory LRU of 600. One-time background migration of the old prefs, which are then emptied. Works memory-only when the DB can't open.
- Tests: `VolumeSafetyTest` (9). 270 tests. Not device-tested.

## Report a problem (v18.8)
- `CrashStore`: the background-thread guard (`ThreadGuard`) now also saves each crash's full stack trace + time + thread to app-private `files/crashes/` (newest 3 kept, written synchronously). A main-thread crash still goes on to Android's previous handler (the app closes as before) and leaves a `pending` marker. Excluded from backup/device transfer. No network.
- Settings › Diagnostics › «گزارش مشکل» (`ProblemReport.open`): the user writes a few words; the report is plain text (app version, phone model, Android version + API, app language, saved crashes, the newest ≤200 lines of the AppLog) and goes to the Android share sheet (ACTION_SEND text/plain), e.g. to Arman in Telegram. Reports over 3500 characters go as an attached `armusic-report.txt` (served by `ReportProvider`, not exported, per-share read grant) with a short caption.
- Next launch after a crash that closed the app: a one-time prompt offers the report (`ProblemReport.launchCheck`).
- TalkBack labels on the description box and buttons. Tests: `ProblemReportTest` (8: rotation, same-ms files, pending marker, trace cap, report contents, empty parts, 200-line log cap, file vs inline). 261 tests.
- Not device-tested.

## Persian polish (v18.7)
- 295 Persian strings in `Tr.java` reworded: standard written Persian in the friendly «تو» voice, one term each (هنرمند, موسیقی, سبک, تگ, پشتیبان, برنامه), app name "Armusic" everywhere. Full old → new list: work file `armusic-v18.7-persian-changes.md`.
- The phone's own equalizer screen is now «اکولایزر گوشی» (and «اکولایزر گوشی و افکت‌ها» in Settings); the app EQ overlay uses the key "10-band equalizer" («اکولایزر ۱۰ باند»), so the two never share a title.
- `Tr.count()` and numbers inside translated templates show Persian digits when Persian is on (`Tr.faDigits`).
- No layout or feature changes. Not device-tested: check that longer Persian labels still fit buttons.

## Playback engine
v16.2 replaced android.media.MediaPlayer with AndroidX Media3 ExoPlayer 1.4.1 (+ HLS for .m3u8 radio).
All player access goes through `Xp.java` (main-thread only, any-thread safe wrapper); `PlayerService.java`
keeps its old structure (one player per song, a second during crossfade, gapless = next song queued in the
same player, one fixed audio session id for EQ/bass/virtualizer/loudness/visualizer).

## App 10-band equalizer (v18.6)
Armusic's own graphic EQ, independent of the phone's system EQ: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz,
±12 dB, plus pre-amp. Open it from Settings › Playback («اکولایزر ۱۰ باند») or the **EQ** pill on Now Playing.
- `EqProcessor` (Media3 `BaseAudioProcessor`, first in `DefaultAudioSink.setAudioProcessors`, before `BalanceProcessor`):
  10 RBJ-cookbook peaking biquads per channel (Q = √2, ~1 octave), TDF-II in double, 16-bit and float PCM,
  coefficients rebuilt on every configure (sample-rate change), bands ≥ 0.45·fs left flat, gains ramp 0.5 dB per
  64 frames (no clicks), automatic headroom = −(largest positive band gain), flat/off = bit-exact pass-through.
- `Eq10`: state (read live by the processor), presets (Flat, Bass boost, Treble boost, Vocal, Rock, Pop, Classical,
  Persian traditional), serialization (`pre;g0,…,g9`), custom presets, prefs file `eq10`.
- While it is on, the phone `Equalizer` (Equalizer & effects) is disabled in the ExoPlayer path (no double EQ). On the
  MediaPlayer fallback the bands are mapped to the nearest device bands of that `Equalizer` (best effort; restored after).
- ReplayGain / LoudnessEnhancer path unchanged (session effect after the sink). Tests: `Eq10Test` (11).

## Android Auto on Media3 (v18.5)
- `PlayerService` is now a Media3 **MediaLibraryService**; the one `SessionHolder` session is a `MediaLibrarySession`
  (notification, lock screen, headset buttons, resumption unchanged). The old platform `AutoService` is removed.
- Manifest: PlayerService is exported with actions `androidx.media3.session.MediaLibraryService`,
  `androidx.media3.session.MediaSessionService` and `android.media.browse.MediaBrowserService`;
  `automotive_app_desc` meta-data kept. New non-exported `ArtProvider` (`${applicationId}.autoart`).
- Browse (`SessionHolder.Callback` -> `AutoCatalog`): same tree as before (Shuffle all, Favorites, Playlists, Albums,
  Artists, Songs; Persian/English via `Tr`). Nodes over 100 items are split into "1–100", "101–200"... folders
  (`<parent>#p:<n>`), then Media3 page/pageSize applies. `onGetItem`, `onSearch`/`onGetSearchResult` (ids `srch:i:query`).
- Callers: `AutoCallers.trusted()` (Auto, Automotive, Assistant/GSA, SystemUI, system apps, own package). Others get an
  empty root, empty children, and errors for item/search.
- `onAddMediaItems` (and Media3's default `onSetMediaItems`) gives browsed ids their real track URI + metadata; the
  media id is kept so `SessionPlayer` still plays the whole list. Resumption/search items pass through.
- Artwork: http art as before; local songs get `content://<app>.autoart/<audio id>` (embedded picture or system
  thumbnail, 320 px JPEG cache), read access granted to the browsing package.
- Test in a car or with the Desktop Head Unit (DHU): Android Auto developer settings -> Start head unit server, then
  `adb forward tcp:5277 tcp:5277` and run `desktop-head-unit`.

## Volume levelling / ReplayGain (v18.4)
- `Rg.java`: header-only tag reader for REPLAYGAIN_TRACK/ALBUM_GAIN/PEAK in ID3v2.2-2.4 TXXX, Vorbis comments
  (FLAC, Ogg Vorbis, Opus incl. R128_TRACK/ALBUM_GAIN = Q7.8 vs -23 LUFS, +5 dB to ReplayGain), and MP4
  `----:com.apple.iTunes` freeform atoms. Cached per song uri in prefs "rg".
- Settings > Playback: «هم‌سطح‌سازی صدا» / Volume levelling: Off / Track (default) / Album (album gain only when
  an album plays in order with shuffle off, else track gain) + pre-amp -6..+6 dB (prefs "ui": rgMode, rgPre).
- No tag: falls back to the loudness AudioFx already measured ("Even out volume", now for untagged songs); else 0 dB.
- Gain: peak-limited (never pushes the peak above full scale), capped at +6 dB / -24 dB; a tag with no peak gets no
  boost. The cut goes through player volume (<= 1.0), the boost through the existing LoudnessEnhancer.
- `PlayerService.setVol`: volume = fade/crossfade ramp x song gain x duck (0.3) x sleep fade, clamped to 1.0.
- Tests: `ReplayGainTest` (12).

## Code layout (v16.3)
`MainActivity.java` (~100 KB) keeps the shared state (all fields), lifecycle/overrides, intent handling, navigation,
the small UI kit (dp/text/pill/icon/toast/dialog styling) and the nested adapters/menus. Feature code lives in
same-package helper classes, each holding `final MainActivity ma` (the name `a` is used as a local all over the
code, so the field is `ma`). Methods were moved verbatim; only references to the activity were qualified
(`ma.x`, `MainActivity.CONST`, `ma.new Adapter(..)`). A few thin delegates stay on MainActivity because
MoreUi/SetUi/ExtraFeatures/LyrSearch/Identify and the v17.9 split classes call them by their old names.

| Class | Area |
|---|---|
| LibraryScreen / LibraryLoader | library tab UI / permissions, MediaStore scan, covers, favourites file |
| ArtTint | live colours from cover art |
| OnlineScreen / PageKit / BrowseFeed | online tab shell / shared page builders / home feed & genres |
| SearchScreen / ArtistPages / OnlineSources | search / artist & album pages / Deezer, Audius, Jamendo, archive.org, radio-browser fetchers |
| SpokenScreen | podcasts & audiobooks |
| NowPlayingUi / MiniPlayer / DriveMode / EqScreen | now playing / mini bar / drive mode / equalizer |
| QueueScreen / LyricsScreen / TrackMenu / PlaylistOps / TagEditor | queue / lyrics / track menu & downloads / playlists & favourites / tags, covers, delete, ringtone |
| SmartMixes / TasteProfileScreen / DiscoverScreen / StatsScreen | smart mixes & taste model / taste profile / discover, Soma, radar, mood / stats |
| IdentifyScreen / FocusScreen / PickerDialogs / SettingsScreen / BackupIo | identify / focus hub / decade-genre-speed dialogs / settings / M3U & backup |

## Permissions (v16.4)
Startup asks only for the audio-read permission (READ_MEDIA_AUDIO on 13+, READ_EXTERNAL_STORAGE ≤ 12) to show the library.
POST_NOTIFICATIONS (13+) is asked once, the first time music starts playing while the app is on screen (`MainActivity.maybeAskNotifications`).
RECORD_AUDIO is asked from Identify / floating mic (`MainActivity.askMic`, with a one-line reason) or when a visualizer style is picked
(once); without it the visualizer never opens the Visualizer API. Overlay and WRITE_SETTINGS go to their system screens only from the
floating player / floating mic / Set as ringtone actions, with a message if the user comes back without granting.
WRITE_EXTERNAL_STORAGE (≤ 28) is asked only when saving, editing tags or deleting. ACCESS_WIFI_STATE was removed (unused).

## Playback engines (v16.5)
ExoPlayer (Media3) plays everything it can; `Xp` falls back to android.media.MediaPlayer inside the same wrapper
(`PlayFormats` decides, unit-tested in `PlayFormatsTest`):
- local MIDI-family / ringtone files (.mid .midi .kar .rmi .smf .xmf .mxmf .rtttl .rtx .ota .imy, by uri or by the
  track's file path for content:// uris) go to MediaPlayer up front;
- any other local file (content:, file:, path) that ExoPlayer fails to read/decode (parsing, decoder, unspecified I/O
  errors) is retried once with MediaPlayer; a mid-song failure resumes at the same position;
- network streams never fall back (only the HLS retry applies). Missing files / no permission are not retried.
The MediaPlayer path uses the same fixed audio session id (EQ, bass, virtualizer, LoudnessEnhancer, visualizer),
partial wake lock, volume and crossfade volume, balance as left/right volume, speed/pitch via PlaybackParams (applied
only while playing; MIDI may ignore it), seek, aux reverb, completion and error callbacks.
Gapless: a MediaPlayer song is never queued and nothing is queued behind it, so moving into or out of it is an ordinary
track change (a short gap, no gapless join). If the queued gapless song fails, `PlayerService.onNextFailed` moves to it
with a normal player (so the fallback can still rescue it); if it still fails it is skipped silently once to the song
after it. A run of broken songs stops with "Playback failed" as before.

## Tests (v16.6)
`./gradlew test` runs plain JVM tests (JUnit 4, no device, no Robolectric). Reports: `build/reports/tests/`.
android.jar stubs return default values in tests (`testOptions.unitTests.returnDefaultValues`), and real
`org.json` + `kxml2` are on the test classpath only, so pure logic in app classes can be called directly.
Only logic is covered (no UI, no MediaStore/Room/SQLite, no ExoPlayer playback):

| Test class | Covers |
|---|---|
| TimeAndSizeFormatTest | fmt/mmss, podcast & archive durations, listen time, file sizes, safeName, enc, ID3 size fields |
| TitleMatchingTest | cleanTitle, normTitle, looseKey/lyrKey, Taste.songId/firstArtist/close, Identify.same, Icy.split |
| LyricsParseTest | LRC parsing (`LyricsScreen.parseLrc`), karaoke word tags |
| IcyMetadataTest | radio "now playing" ICY metadata |
| M3uPlaylistTest | `.m3u` export/import (`BackupIo.m3uText` / `parseM3u`) |
| QueueAndTimerLogicTest | smart shuffle, A-B repeat, crossfade timing & smart fade length, sleep button steps, queue save/restore |
| PodcastRssTest | RSS feed -> episodes (`MainActivity.parseEpisodes`) |
| OnlineSourcesJsonTest | Audius, Jamendo, Deezer, radio-browser, archive.org JSON with small fixtures |
| SettingsBackupTest | settings backup round trip (`BackupIo.prefsJson` / `restorePrefs`) |
| BalanceProcessorTest, PlayFormatsTest | balance audio processor, ExoPlayer/MediaPlayer choice |
| LandLayoutTest (v16.8) | grid columns, sheet width, compact/two-pane rules, cover size, rotation setting & backup |

## Simpler menus & Show / hide sections (v16.7)
- Song long-press menu (`TrackMenu`): the full item list is built exactly as before, then `MenuSplit` (pure, unit-tested)
  splits it. Main sheet: Play next, Add to queue, Add/Remove favorites, Add to playlist…, Lyrics, Share (each only when it
  applied before, e.g. Share is local-only), then Remove from this playlist (inside a playlist) and Mark as played/unplayed
  (podcast/audiobook), then **More…** (id 99), which opens a second sheet with all other items in their old order and the same
  actions. Album (≤6), playlist (6), queue (4) and sort (6) menus were short enough and are unchanged.
- Settings › Interface › **Show / hide sections** (`Sections`): booleans `sec_<key>` in the "ui" prefs (so the settings backup
  carries them), all default ON. Keys: focus, drive, stats, taste, identify, spoken, discover, radio, online.
  Entry points register with `Sections.tag(view, key)`; `Sections.apply(ma)` re-applies after a switch and once at start
  (also segment chips / Online tab via `OnlineScreen.applySections`, and the floating mic via `IdFloatService.sync`).
  Library, Now Playing, Queue, Settings and Lyrics are never optional. Hidden section + launcher shortcut / notification
  (online, podcasts, focus, stats) -> Library tab and a toast. Quick tiles (Identify, Focus sounds) keep working.
- Tests: `MenuSplitTest`, `SectionsTest`.

## Landscape & large screens (v16.8)
- The manifest no longer fixes portrait. **Settings › Interface › Screen › Screen rotation**: *Auto* (default; follows the
  phone's auto-rotate, `SCREEN_ORIENTATION_UNSPECIFIED`) or *Portrait only* (the old behaviour). Pref `rotation` (int, 0/1)
  in the "ui" prefs, so the settings backup carries it. Drive mode always follows the phone (it may go sideways in a car
  holder even with Portrait only) and puts the setting back when it closes.
- `MainActivity` declares `configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden"`. A rotation
  (or a split-screen / foldable resize) does **not** recreate the activity: playback, the open tab, list scroll positions,
  open pages and overlays (Now Playing, lyrics, settings, EQ, dialogs) stay. `onConfigurationChanged` -> `Rotation.relayout`
  re-sizes what was sized at build time. Chosen over recreation because the UI state lives in activity fields that
  were never saved (only "settings open" was), so recreation would have lost the tab, overlays and scroll positions.
- `LandLayout` (pure, unit-tested in `LandLayoutTest`) holds the rules; `Rotation` applies them:
  - short landscape (`screenHeightDp < 500`): compact header (22sp title), mini player (40 dp art), nav icons without
    labels; with the floating island the mini player and the island share one row (`NavIsland.Dock.setSide`), only the island
    auto-hides; the classic bar stays two rows (compact).
  - Now Playing two panes when landscape and >= 480 dp wide: cover pane on the left (`NowPlayingUi.ArtPane`, square,
    as tall as the screen allows, at most half the width), the old scrolling column on the right; the swipe hint is hidden.
  - album grid columns from width: cells >= 150 dp, 12 dp gaps, 2..6 columns (2 on every phone in portrait).
  - dialogs (`styleDialog`) and the bottom-sheet menu: max 560 dp wide, centred, when the screen is >= 600 dp wide;
    on a short landscape screen a dialog's custom view is wrapped in a ScrollView (unless it already scrolls).
  - Drive mode content scrolls and uses smaller buttons/gaps when short; lyric line side padding follows the new width;
    Breathe circle shrinks to fit; the lyrics-search results list takes only the room the dialog has.
  - Edge insets: in two-pane Now Playing the cover pane takes the left inset (cutout / 3-button bar), the column the right.

## Touch feel (v16.9)
`Feel.java` (pure numbers, tested in `FeelTest`) and `Touch.java` (Android side):
- **Ripples**: `Touch.watch(decorView)` runs a light pass after layout (at most every 120 ms) on the activity, every styled
  dialog, the song menu sheet and Drive mode. Each tappable view (click / long-click listener, or a row of a list with an
  item listener) gets a theme-coloured `Touch.Fx` ripple: bounded and shaped like the view's background for rows, cards
  and chips; borderless for small round icon buttons (round but bounded when it would sit under a custom-drawn panel such
  as the glass deck). Skipped: views that already have a foreground or their own ripple, text fields, switches, seek bars,
  the app's own drawn views, and full-screen tap-to-close layers. Colour: `Feel.rippleColor` (accent, or text colour when
  the accent doesn't stand out; alpha raised until visible; on-accent colour on accent-filled buttons).
- **Press-in**: `Touch.press(view, scale)` (old `pressAnim` call sites, cards >= 96x72 dp with a background, artwork tiles,
  the play button without glass, Drive mode play). Rebuilt for the new level by `Touch.relevel` when the setting changes.
- **Play/pause**: `Touch.setPlayIcon` cross-fades and turns between the icons (Now Playing, mini player, Drive mode).
- **Heart**: `Touch.likePop`. **Haptics**: `Touch.tick` (KEYBOARD_TAP; Android skips it when touch vibration is off).
- Settings › Interface: *Haptic feedback* ("ui" `haptics`, default on) and *Animations* ("ui" `animLevel`: 0 Off,
  1 Subtle default, 2 Lively). The phone's "Remove animations" always means Off. Both are in the backup ("ui" prefs).

## Code structure (v17.9, no visible or behaviour change)
- Version-named files split by job: V12 -> SafeMode, PhoneCheck, MoodJourney, WeekRecap, Nightstand, VisCycle,
  EqPerOutput, LongResume, ExtraFeatures (settings rows + Library tiles); V14 -> OfflineSongs, SourcesInfo, YourSound,
  TestChecklist, SleepNudge, AmbientPresets, ExtraFeatures; V15 -> LookPrefs, GlassStyle (Glass), NavIsland (Dock),
  PlayerSheet (Sheet), LaunchSplash (Splash), KaraokeLyrics (KLine), LyricsShareCard. None was in the manifest.
- MainActivity (coordinator, keeps all fields) delegates to Navigation (tabs, nav bar, handleBack order), ThemeController
  (theme table, applyTheme, wallpaper check), PlayerUiSync (onPlayerChanged), Permissions, ActivityResults, IntentRouter,
  OfflineSync (offline sync/download, Autoplay feed), DialogStyle (toast, dialog styling), PodcastFeed, ColorUtil,
  ThreadGuard. Former inner classes SheetMenu, TrackAdapter, QueueAdapter, AlbumGridAdapter, ArtistAdapter, EqBars are
  top-level and take `MainActivity ma` as their first constructor argument.

## Clean-up (v18.0)
- The signing key (`keystore.jks`, `keystore.properties`) is no longer tracked by git (both in `.gitignore`); the files stay on disk and in the source zip. Keep a private backup of both: without them updates won't install over the existing app.
- Android Auto browse: `AutoService.onGetRoot` gives the library only to callers `AutoCallers.trusted(...)` accepts (Android Auto / Automotive, system UI, Bluetooth, Assistant / Search, our own uid, or any system app). Other apps get an empty root. Tested by `AutoCallersTest`.
- No allocations in `onDraw` for AuroraView, BurstView, the vinyl grooves and the launch splash: gradients are built once at unit radius and placed with a reused matrix, with the per-frame alpha on the paint.
- Log tags are `Class/method` (with `#2`, `#3` for repeats in one method) instead of old line numbers.
- Machine strings use `Locale.ROOT` for lower/upper case; SharedPreferences use `apply()` except the safe-mode boot flag, which must reach disk before a possible crash.

## Playback core (v18.1)
- **Bluetooth / car "play" after the app was killed** restarts the last song at the saved position. PlayerService is
  now a Media3 `MediaSessionService` (not exported; found by Media3's `MediaButtonReceiver`, which is new in the
  manifest). With nothing loaded the session shows an empty playlist, so Media3 calls
  `SessionHolder.Callback.onPlaybackResumption`, which answers from the saved `resQueue`/`resIndex`/`resPos`
  (`Resumption`). The notification is still app-built (`onUpdateNotification` is overridden and only honours
  Media3's "go foreground now"); swiping the app away still keeps it playing (`onTaskRemoved`).
- **Pause leaves the foreground.** On pause the service calls `stopForeground(STOP_FOREGROUND_DETACH)`; the
  notification stays (now dismissable). It stays in the foreground while playing, loading, fading, paused by a call
  (resumes by itself) or paused by a Focus (Pomodoro) break. After 10 paused minutes, with no sleep timer and no
  Focus run, it saves queue/song/position, frees the player and stops (`idleStopDue`, `stopIdle`); the notification,
  lock screen and Bluetooth start it again at the saved spot.
- Android Auto browsing is still the platform `AutoService` (Package B item 7 not done).
- Tests: `ResumptionRoboTest` (4), `PauseTimeoutTest` (3). Not tested on a device.

## State and threads (v18.2, vc141)
No visible or behaviour change; internal structure only.
- `PlaybackState.java` is the single owner of the play queue, current index, resume position, shuffle and repeat
  (was `public static` fields on PlayerService). Use `PlaybackState.get()`; inside PlayerService it is `PS`.
  The queue is a synchronized list; edit it on the main thread, and read it from a background thread only
  through `snapshot()` (OfflineSync does). Resume prefs (`resQueue`/`resIndex`/`resPos`) are unchanged, so an
  18.1 saved session resumes in 18.2.
- `AppExecutors.java`: `io()` is a bounded pool (4 named normal-priority threads) for short one-shot jobs
  (Auto catalogue page, art decode, download, voice search, song recognition, podcast check); `newThread(r, name)`
  makes the dedicated threads for long loops / joined work (generator, Icy titles, sound scan, measure, chime,
  sound rank, taste) with the old priority/daemon rules; `main()` is the main-thread handler. The v11.0
  `MainActivity.bgPool` (6 threads) and the OnlineCache/Store executors are unchanged. Write no new raw `new Thread`.
- Tests: PlaybackStateTest (7), AppExecutorsTest (2).
- Not done yet (Package C item 10): moving MainActivity fields into per-feature holders.

## Tests and polish (v18.3, vc142)
No visual change.
- `PlayerServiceRoboTest` (15): PlayerService run on Robolectric with a fake player (`FakeXp`). Covers the
  play/toggle/next/prev/close actions (also while the service was dead, with and without a saved song), the
  Bluetooth/car media button resume, audio focus (call pauses and resumes, duck, permanent loss, a user pause
  during a call is kept), crossfade start, gapless next-failed fallback (and skip when it fails again), sleep timer
  duck/stop, podcast resume and save. Test seams only: `Xp` is no longer `final` and has a player-less test
  constructor; `PlayerService.newPlayer()` is the one place a player is made. App behaviour is unchanged.
- TalkBack: every icon in the app now has a spoken name (`MoreUi.desc`, translated through `Tr`): album, artist,
  library, online, lyrics, artwork, podcasts and ringtone were missing. Icons that sit beside their own text label
  (sheet menu rows, bottom nav, settings categories) are hidden from TalkBack so they are not read twice.
  `IconLabelsRoboTest` (3) walks every tab and Settings in English and Persian and fails on a clickable icon with no
  label (or an untranslated one in Persian), and on any `ic_*` drawable without a translated name. List rows are
  not covered (the test library is empty). Custom touch views still lack `performClick` (review item 12, not done).
- Plurals: `Tr.count(n, "song", "songs")` gives "1 song" / "5 songs" (Persian: "5 آهنگ"); used for song counts in
  the album grid, queue header, Android Auto catalogue and online playlists. `PluralTest` (2).
- Not done: Android Auto browse migration (Package B item 7), native-speaker review of Persian.

## Safe library (v20.5, vc159) «کتابخانه‌ی امن»
- **Relink (H2):** stored songs (favourites, playlists, saved named queues, resume queue) now carry `path` in
  `tracksToJson`. Stats keep a uri → "path|duration" index (`stats/uriPaths`, played + favourite songs only, max 6000),
  which goes into backups with the other stats blobs. After every library scan `Relink.run` (background) moves entries
  whose uri is gone to the song now on the phone: full path → path below the storage root → file name with the same
  length (±2 s). Stats keys (counts, last, hours, skips, pairs incl. nested, dlog s/n) are renamed; two old ids on one
  song add their plays. A restore sets `relinkPending`; the first scan after the update back-fills paths once
  (`relinkV205`). Favourites/playlists are reloaded on the UI thread after a pass that changed them.
- **Hidden folders (M3):** hiding a folder hides its subfolders (`LibraryLoader.isHidden`). New folders that look like
  voice notes / call recordings (`FirstRun.suggestHidden`) are hidden on arrival unless the user un-hid them
  (`knownDirs`, `unhidDirs`; nothing on the very first scan). "/call" only matches a whole folder name (not /Callisto).
- **Sound scan (M5):** results written in batches of 20; a new pass starts at most every 15 minutes.
- **Delete (L5):** the multi-delete list survives activity recreation (`TagEditor.saveState/restoreState`).
- **Cover colours (L1):** `artColors`/`coverTint` made equal once on upgrade (`SettingsLayout.unifyCoverColors`).
- **This year's music (L2):** matches the Gregorian or the Solar Hijri year (`SmartRules.solarYear`, Nowruz = 21 March).
- Tests: `V205SafeLibraryTest`.

## Hi-res audio (v20.6, vc160) «صدای Hi-res»
- Finding: with ExoPlayer 1.4.1's DefaultAudioSink, 24/32-bit PCM was cut to 16-bit (ToInt16PcmAudioProcessor runs
  before the app's processors), and with float output on, the app's processors are skipped entirely.
- New: Settings › Advanced › Sound «Hi-res audio through the EQ» (`Eq10.hiRes`, prefs eq10/hiRes, default on).
  On: `setEnableFloatOutput(true)` and the sink is wrapped in `HiResSink` (ForwardingAudioSink) which runs the same
  `EqProcessor` and left/right balance on each decoder buffer (copy, since decoder buffers are read-only; the original
  is advanced by what the sink consumed). The decoder then hands every song over as float, so all songs take this path.
  Off: the old 16-bit path with Xp's processors, unchanged. Read when a song's player is built (applies next song).
- `EqProcessor` now also reads/writes 24-bit packed and 32-bit integer PCM (when hiRes on).
- Not handled on the hi-res path: mono → stereo spread for balance (mono songs keep balance centred).
- Tests: `V206HiResTest`. Needs a phone test with a 24-bit FLAC and the EQ on.
