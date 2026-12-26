<div align="center">

# Armusic

**A fast, good-looking music player for Android, with legal online music, radio and podcasts, and first-class Persian support.**

![Version 2.8](https://img.shields.io/badge/version-2.8-7c3aed)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-7c3aed)
![Tests](https://img.shields.io/badge/unit%20test%20files-99-7c3aed)
![License Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-7c3aed)

<img src="docs/screenshots/library.jpg" alt="Library" width="230"/>
&nbsp;
<img src="docs/screenshots/nowplaying.jpg" alt="Now Playing with visualizer" width="230"/>
&nbsp;
<img src="docs/screenshots/online.jpg" alt="Online: podcasts and radio" width="230"/>

</div>

## Features

**Your library**
- Songs, favourites, playlists, albums, artists and folders, with fast search and smart sorting
- Correct Persian alphabetical order, Jalali dates and Vazirmatn font
- "Tidy song names": hides Telegram handles, links and `.mp3` from titles without touching your files
- Tag editor, M3U playlists, smart lists and mixes

**Playback**
- Media3 / ExoPlayer engine with gapless playback, crossfade and hi-res audio
- 10-band equalizer, ReplayGain volume levelling, speed control, A-B repeat, sleep timer
- Synced lyrics, waveform seek bar and a live audio visualizer
- Android Auto support and a Drive mode
- Resumes where you left off, even for long podcasts and audiobooks

**Online (all legal, free sources)**
- Music from Audius, Jamendo, Internet Archive, Openverse and ccMixter
- Thousands of radio stations via radio-browser, including Persian stations
- Podcasts and audiobooks by search or RSS link
- Song recognition (AudD) and "search this song on…" shortcuts

## Download

[**Armusic-2.9.apk**](apk/Armusic-2.9.apk) (Android 7.0 or newer, ~1.8 MB)

From 2.9 on, Armusic updates itself: Settings → About → **Check for updates** (it also checks once a day).

> **Coming from 2.8 or older:** 2.9 is signed with a new key, so Android needs one uninstall first.
> Make a backup in Armusic (Settings → Backup), uninstall, install 2.9, then restore the backup.
> Your music files are not touched. Every later update installs over 2.9 normally.

## Permissions, and why

| Permission | Used for |
|---|---|
| Music and audio | Reading your music library |
| Microphone | Live visualizer and song recognition only (optional; the app works without it) |
| Notifications, foreground service | Playback controls while the screen is off |
| Modify system settings | Setting a song as ringtone, only when you ask |
| Exact alarms | Radio alarm clock and sleep timer |
| Display over other apps | Floating mini player and quick song-recognition button (optional) |

Armusic has no ads, no analytics and no account.

## Build

```bash
./gradlew assembleRelease   # signed release APK
./gradlew test              # all unit tests
./build.sh check            # tests + lint gate
```

Single-module Gradle project (AGP 8.5, JDK 17): Java in `src/`, resources in `res/`, tests in `test/`.
Release signing reads `keystore.properties` and `keystore.jks`, which are not in this repository.
Detailed engineering notes per version: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Tech

Java · Android SDK (custom views, no Compose) · Media3 ExoPlayer and MediaSession · Robolectric and JUnit · Baseline Profiles

## About

Built with AI-assisted development (vibe coding): I designed the app, decided every feature and tested it on my
own phones; an AI assistant wrote most of the code.

Licensed under the [Apache License 2.0](LICENSE). Vazirmatn font under the SIL Open Font License.
