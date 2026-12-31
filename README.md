# Photos

A local-first Android gallery designed around the **Nothing OS** look — AMOLED black, frosted glass, pill controls, and dot-matrix typography. Built with Jetpack Compose by [Neptunium](https://github.com/Neptuniumnet).

[![Latest release](https://img.shields.io/github/v/release/Neptuniumnet/Photos?display_name=tag&sort=semver)](https://github.com/Neptuniumnet/Photos/releases/latest)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Min Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-brightgreen.svg)](https://developer.android.com/about/versions/oreo)

[**Download the latest APK**](https://github.com/Neptuniumnet/Photos/releases/latest) · [Report an issue](https://github.com/Neptuniumnet/Photos/issues/new) · [Contributing](CONTRIBUTING.md)

---

## Highlights

- **Local by design** — reads photos and videos on your device only. No uploads, no accounts, no analytics.
- **Nothing-style interface** — AMOLED-black surfaces, frosted-glass cards, pill controls, and a custom built-in icon.
- **Blurred glass bottom pill** — navigate between **Home**, **Albums**, and **Favs** with a soft halo, glass border, and active-tab pill.
- **Secret Photos vault** — hide personal photos behind your fingerprint or phone passcode, right from Settings → Security.
- **Choose your headline font** — switch page titles between **Ntype**, **Ndot**, and **Inter**.
- **Per-album shapes** — Rounded, Pill, Square, or Squircle; set a default in Settings and override each album from its ⋮ menu.
- **Stack** — a Material You-style heap of recent photos you can flick through from the Home app bar.
- **Grid, viewer, and organization** — pinch zoom, swipe navigation, share, favorites, custom albums, screenshots, videos, recent, and Android media trash.

## Screenshots

> Coming soon. Contributions of clean screenshots are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

## Installation

1. Open the [latest release](https://github.com/Neptuniumnet/Photos/releases/latest).
2. Download the `.apk` file.
3. Allow installation from unknown sources if Android asks, then open the APK to install.

Requirements: **Android 8.0 (API 26) or newer**. The published APK is debug-signed and can be installed directly for testing. A release-signed build is not currently distributed.

## Features

### Gallery

- **Home** timeline with All, Photos, Videos, Favorites, Screenshots, Recent, and Trash filters
- **Favs** tab for quick access to favorites
- **Albums** tab with Device Library albums, device folders, and custom albums
- Grid column count (2–5), thumbnail spacing, rounded-corner toggle, and newest/oldest sorting
- Date headings, video durations, screenshot visibility, and optional video auto-play

### Secret Photos

- Located in **Settings → Security → Secret photos**
- Requires fingerprint or phone passcode via Android's `BiometricPrompt` on Android 10+, with a device-credential fallback on Android 8–9
- Hidden items are excluded from Home, Albums, Favs, Stack, search, and the viewer's normal paging
- Select items anywhere in the library and tap **Secret** to move them into the vault; unlock the vault to remove them again
- Secret state lives in app preferences on-device. This is an in-app access gate, not file encryption.

### Nothing design & fonts

Bundled fonts:

| Font | File | Used for |
| --- | --- | --- |
| Ntype 82 Mono | `app/src/main/res/font/ntype82_mono.otf` | UI and body text |
| Ntype 82 | `app/src/main/res/font/ntype82.otf` | Ntype headlines |
| NDot 55 | `app/src/main/res/font/ndot.otf` | Ndot dot-matrix headlines |
| NDot 57 | `app/src/main/res/font/ndot57.otf` | Alternate dot-matrix font |
| Lettera Mono LL | `app/src/main/res/font/lettera_mono.otf` | Secondary monospace |
| Inter | `app/src/main/res/font/inter.ttf` | Inter headlines (variable font) |

Nothing fonts are sourced from [xeji01/nothingfont](https://github.com/xeji01/nothingfont). Inter is from [Google Fonts](https://fonts.google.com/specimen/Inter). Fonts load through `NothingFonts.kt`.

### Settings

- Theme: System, Light, Dark, AMOLED
- Accent colours: White, Red, Periwinkle, Mint, Amber
- Grid columns and thumbnail spacing
- Default album shape and headline font
- Gallery preferences
- Security → Secret photos
- About, repository link, and issue tracker

## Project structure

For a detailed file-by-file guide and build notes, see [AGENTS.md](AGENTS.md).

```text
app/src/main/java/com/neptunium/photos/
├── MainActivity.kt     # Screens, navigation, viewer, authentication
├── DesignSystem.kt     # Colours, typography, glass components, album shapes
├── PhotoData.kt        # Models, settings, local storage, MediaStore queries
└── NothingFonts.kt     # Bundled font families
```

## Building from source

Full build instructions, prerequisites, and contribution guidelines are in [CONTRIBUTING.md](CONTRIBUTING.md).

Quick start with JDK 17 and Android SDK 35 installed:

```sh
git clone https://github.com/Neptuniumnet/Photos.git
cd Photos
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Privacy

Photos runs entirely on your device. It does not include network permissions, upload media, or collect analytics. Media is read through Android's `MediaStore` APIs according to the permissions you grant. Custom albums and settings are stored locally in `SharedPreferences`; device-originated album items use Android's document picker with persistable URI permissions.

## Releases & CI

Pushes to `main` build debug and unsigned release APKs and publish them to the rolling `latest` pre-release. Tags matching `v*` build and publish to the corresponding GitHub Release via [`.github/workflows/build.yml`](.github/workflows/build.yml).

## Community

- [Contributing guidelines](CONTRIBUTING.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [Changelog](CHANGELOG.md)
- [License](LICENSE) — GNU GPL v3.0

## Credits

Maintained and developed by **Neptunium**.

Nothing OS is a trademark of Nothing Technology Limited. This project is an independent community app and is not affiliated with or endorsed by Nothing.
