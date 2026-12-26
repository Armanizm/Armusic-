# Changelog

Versions before 2.8 were numbered 1.0 to 28.0 during development; 2.8 is the first public release.
Full engineering notes for every step are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## 2.9
- In-app updates from GitHub: Settings → About → Check for updates, plus a quiet daily check. Downloads are checked with SHA-256 and installed through Android's package installer.
- New signing key (the original was lost). One-time uninstall when coming from 2.8; back up first and restore after.
- GitHub Actions workflow builds the signed APK for every release tag.

## 2.8 (development 20.9 to 28.0)
- Smooth scrolling long titles on Now Playing
- Radio that keeps working when a radio-browser server is down
- Waveform seek bar with a clear playhead
- No black bars on Samsung and cut-out screens, tidy song names, Persian title alignment
- Persian alphabetical sorting everywhere, faster library
- Settings redesign, safe library, hi-res audio
- 10-band equalizer, Android Auto on Media3, ReplayGain, volume safety, report-a-problem
