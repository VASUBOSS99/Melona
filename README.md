# Melona

<img alt="Melona Logo" src="graphics/icon.webp" width="104" />

Melona is a redesigned Android music player built on top of the open-source Fossify Music Player. It pairs an optical Liquid Glass interface and viscous touch physics with synced lyrics, a rotary tone-disk equalizer, and offline recommendations.

## Download test build

1. Open the [Latest Test Build release](https://github.com/VASUBOSS99/Melona/releases/tag/test-build).
2. Download `musicplayer-19-foss-debug.apk` from **Assets**.
3. Open the APK on your Android phone to install it. The debug package ID ends in `.debug`, so it installs side by side with the original Fossify app.

## What's inside

- **Optical Liquid Glass theme**: Adaptive light and dark glass surfaces tinted from the current album cover, with Snell edge refraction, chromatic dispersion, Fresnel rim highlights, and touch ripples. Android 13+ runs a GPU AGSL shader; Android 8–12 use a smooth Canvas shader fallback.
- **Minimal floating dock**: A compact pill navigation bar lifted cleanly above the bottom edge with a sliding droplet lens, plus a quick Settings button at the end of the dock.
- **Harmonized home and recommendations**: Songs-first home screen with a calm, low-clutter track list and an offline "Recommended for you" carousel aligned to the floating dock. Toggle recommendations off anytime in Settings.
- **Synced `.lrc` lyrics**: Checks local `.lrc` files first, then optionally searches and downloads time-synced lyrics from [LRCLIB](https://lrclib.net/). Downloaded lyrics are cached locally for offline playback, and tapping any line jumps playback right there.
- **Upgraded Equalizer with Bass & Treble disks**: Tactile rotary glass dials for Bass Boost and Treble tilt alongside the multi-band equalizer, plus preset import (Melona JSON, AutoEQ `GraphicEQ` `.txt`, and CSV frequency curves), custom preset saving, and JSON export.
- **Redesigned Settings**: Organized Liquid Glass cards for audio, appearance, lyrics, and library controls.

## Credits & license

Melona is forked from [Fossify Music Player](https://github.com/FossifyOrg/Music-Player) and remains open-source under the GNU General Public License v3.0 (`LICENSE`).
