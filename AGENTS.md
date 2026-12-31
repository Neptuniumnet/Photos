# AGENTS.md

Instructions for AI coding agents and contributors working on **Photos**, a local-first Android gallery with a Nothing OS-inspired Jetpack Compose UI.

This file explains how to build the app, what each file is for, the app's architecture, and the rules to follow when changing it. For human contribution workflow, see [CONTRIBUTING.md](CONTRIBUTING.md). For build setup and community expectations, also check [README.md](README.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).

## TL;DR for agents

- **Stack:** Kotlin, Jetpack Compose, Material 3, Coil, minSdk 26, target/compileSdk 35, JDK 17.
- **Build:** `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
- **No Android SDK?** A full Gradle build will fail with `SDK location not found` until `ANDROID_HOME` or `local.properties` points to Android SDK 35. Do not claim the app compiled unless Gradle actually succeeded.
- **Keep it local-only:** no uploads, analytics, network permissions, or tracking.
- **UI language:** AMOLED/frosted glass surfaces, pill controls, monospace labels, restrained accents, Nothing-style typography.
- **Documentation:** update `CHANGELOG.md` (`## Unreleased`) for user-facing changes.
- **Never commit:** `local.properties`, build outputs, keystores, signing secrets, `.gradle/`, or personal media.

## Build and verification

### Prerequisites

- JDK 17 (`java -version`)
- Android SDK platform 35 and matching build tools
- A device/emulator on Android 8.0 (API 26)+ for smoke testing

### SDK setup

Either create `local.properties` in the repo root:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

or export `ANDROID_HOME=/absolute/path/to/Android/Sdk`.

### Commands

```sh
# Debug APK (debug-signed, installable)
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# Release APK (unsigned unless signing is configured)
./gradlew assembleRelease
# -> app/build/outputs/apk/release/app-release-unsigned.apk

# Clean build
./gradlew clean assembleDebug

# Install on connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat`.

### Verification without an Android SDK

If the environment lacks the Android SDK, Gradle cannot complete. A parser-only check can still catch syntax errors, but it produces many unresolved-reference errors for Android/Compose imports and is **not** a compile:

```sh
kotlinc app/src/main/java/com/neptunium/photos/*.kt -d /tmp/out.jar 2>&1 \
  | grep -iE "expecting|syntax|unexpected|missing|illegal"
```

Also run:

```sh
git diff --check
```

There is currently no automated test suite.

## Repository file guide

### Root files

| File | Purpose |
| --- | --- |
| `README.md` | Project overview, features, install/download links, screenshots placeholder, privacy summary, and links to deeper docs. |
| `CONTRIBUTING.md` | Prerequisites, SDK setup, build commands, coding guidelines, PR process, commit style, and release/CI rules. |
| `CODE_OF_CONDUCT.md` | Contributor Covenant 2.1 community standards and enforcement guidelines. |
| `AGENTS.md` | This document: agent instructions, build commands, file map, architecture, and invariants. |
| `CHANGELOG.md` | User-facing change history. Add new changes under `## Unreleased`; CI uses that section for release notes. |
| `LICENSE` | GNU General Public License v3.0. |
| `.gitignore` | Ignores Gradle/build output, `local.properties`, IDE files, and OS clutter. |
| `settings.gradle.kts` | Gradle project name (`Photos`), plugin/dependency repositories, and `:app` module include. |
| `build.gradle.kts` | Root plugin versions: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose compiler plugin. |
| `gradle.properties` | JVM args, AndroidX flag, Kotlin style, parallel builds. |
| `gradlew` / `gradlew.bat` | Gradle wrapper launch scripts. Prefer these over a system Gradle. |
| `gradle/wrapper/gradle-wrapper.properties` | Pins the Gradle distribution version used by the wrapper. |
| `gradle/wrapper/gradle-wrapper.jar` | Wrapper bootstrap JAR; do not edit. |
| `.github/workflows/build.yml` | CI: builds debug + unsigned release APKs, uploads workflow artifacts, updates the `latest` pre-release on `main`, and publishes stable releases for `v*` tags. |

### App module

| File | Purpose |
| --- | --- |
| `app/build.gradle.kts` | App config (`namespace`/`applicationId` `com.neptunium.photos`, compileSdk 35, minSdk 26, versionCode/versionName), Compose enabled, Java/Kotlin 17, dependencies (Compose BOM 2024.12.01, Activity Compose, Material 3, Material Icons Extended, Lifecycle, Coil). |
| `app/src/main/AndroidManifest.xml` | Media permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, legacy `READ_EXTERNAL_STORAGE` ≤32), biometric permissions (`USE_BIOMETRIC`, legacy `USE_FINGERPRINT` ≤27), app theme/icon, single exported `MainActivity` launcher. Backup is disabled. |

### Kotlin sources (`app/src/main/java/com/neptunium/photos/`)

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | The whole Compose UI and app flow: `PhotosApp`, app bar, bottom navigation pill, Home/Albums/Favs/Stack/Settings screens, selection bar, media grid, album cards and shape menus, dialogs, viewer, biometric/passcode authentication for Secret Photos, and state wiring. |
| `DesignSystem.kt` | Nothing-style design system: `PhotosColors`/`colorsFor`, spacing tokens, `NothingTypography`, `NDotText`, `HeadlineTitle` (Ntype/Ndot/Inter), `GlassCard`, `GlassSurface`, `DotMatrixTitle`, `MonoText`, `NothingPill`, `NothingIconButton`, `SectionHeading`, and `AlbumShape` catalog/shape mapping. |
| `PhotoData.kt` | Data layer: `MediaItem`, `UserAlbum`, `AppTheme`, `HeadlineFont`, `AppSettings`, `PhotosStore` (SharedPreferences for settings, favorites, secret URIs, albums, album covers, per-album shapes, last album, picked URIs), permission helpers, and MediaStore queries including trashed items. |
| `NothingFonts.kt` | Maps bundled fonts in `res/font` to Compose `FontFamily` values: `Ntype82Mono`, `Ntype82`, `NDot`, `NDot57`, `LetteraMono`, and `Inter`. |

### Resources (`app/src/main/res/`)

| Path | Purpose |
| --- | --- |
| `font/ntype82_mono.otf` | Ntype 82 Mono — primary UI/body monospace. |
| `font/ntype82.otf` | Ntype 82 — display/headline option. |
| `font/ndot.otf`, `font/ndot57.otf` | NDot dot-matrix display fonts (headline option and related variant). |
| `font/lettera_mono.otf` | Lettera Mono LL secondary monospace. |
| `font/inter.ttf` | Inter variable font for the optional Inter headline setting. |
| `mipmap-*/ic_launcher.png`, `ic_launcher_round.png` | Android launcher icons at each density. |
| `drawable/photos_icon.png`, `photos_logo_outline.png` | App icon/logo artwork assets. |
| `values/themes.xml` | Base Android theme used by `MainActivity`. |

## Architecture overview

### App state and navigation

`MainActivity` hosts `PhotosApp`, a single Compose tree. `Destination` is a private enum: `PHOTOS` (Home), `ALBUMS`, `STACK`, `FAVS`, `SETTINGS`. The bottom navigation pill exposes Home, Albums, and Favs; Settings is opened from the app bar and Stack from Home's app bar (Layers icon). Album detail is represented by `albumTarget: AlbumTarget?`, and Secret Photos is a separate `secretOpen` state rendered ahead of destinations.

Key shared state in `PhotosApp`:

- `settings: AppSettings` via `PhotosStore`, updated through `updateSettings`.
- `items` (MediaStore query results) + `pickerItems` (picked/external media) → `allMedia`.
- `visibleMedia` = `allMedia` minus `secretUris`; `secretMedia` = items in `secretUris`.
- `currentItems` applies album/filter/search/sort rules. On `Destination.FAVS` with no album open, it forces `GalleryFilter.FAVORITES`.
- `selectedUris` drives multi-selection; `selectedItems`/`secretSelectedItems` map it to current visible pools.
- `viewer` shows `NothingViewer`; paging uses `secretSorted` when `secretOpen`, otherwise `visibleMedia`.
- `refreshToken` triggers media re-query and recomposition after mutations.

The main content uses `AnimatedContent` keyed on `Triple(destination, albumTarget != null, secretOpen)`.

### Media and persistence

- Media is queried from Android `MediaStore` with permissions appropriate for the API level (`readPermissions`, `hasMediaAccess`, `hasMediaStoreAccess`).
- Custom albums store URIs as JSON/string sets in `PhotosStore`; originals are never moved. Device picker URIs are persisted via `takePersistableUriPermission` and remembered in preferences.
- Favorites and Secret Photos are string sets of URIs in `SharedPreferences` (`photos_local`).
- Trash/restore/delete use `MediaStore.createTrashRequest` / `createDeleteRequest` on Android 11+ (API 30+).

### Secret Photos

- Entry point: Settings → Security → Secret photos → `openSecret()`.
- Android 10+ (API 29+): framework `android.hardware.biometrics.BiometricPrompt`; API 30+ allows `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`, API 29 uses `setDeviceCredentialAllowed(true)`.
- Android 8–9 (API 26–28): `KeyguardManager.createConfirmDeviceCredentialIntent` fallback.
- Success sets `secretUnlocked = true` and `secretOpen = true`; leaving the screen clears both.
- Moving items to secret: selection bar **Secret** calls `PhotosStore.addSecret`, then updates local `secretUris` state so `visibleMedia`/`secretMedia` recompute immediately.
- Removing items from secret: secret screen selection bar **Remove from secret** calls `PhotosStore.removeSecret` and refreshes `secretUris`.
- Secret Photos is an in-app access gate, not encryption.

### Album shapes

- `AlbumShape.all` in `DesignSystem.kt` lists `(key, label)` pairs: Rounded, Pill, Square, Squircle.
- `AlbumShape.shapeFor(key)` maps a key to a Compose shape.
- `PhotosStore.albumShapes()` stores per-album overrides in `album_shapes`; `setAlbumShape(key, shape)` sets or clears an override.
- `settings.albumShape` is the global default. Built-in keys: `all`, `favorites`, `videos`, `screenshots`, `folder:<name>`; custom albums use their album id.
- Each `NothingAlbumCard` has a ⋮ menu for shape override/reset, plus Rename/Delete for custom albums.

### Fonts and typography

- `HeadlineFont` enum (`NTYPE`, `NDOT`, `INTER`) is persisted as `headline_font`; legacy `dot_display` is migrated in `PhotosStore.settings()`.
- `HeadlineTitle(...)` renders NDot via `DotMatrixTitle`, Ntype via `NothingTypography.Ntype82`, and Inter via `NothingFonts.Inter`.
- App bar and subpage headers use `HeadlineTitle`; most other text uses `MonoText` / Ntype 82 Mono.

## Invariants and conventions

- **SDK levels:** keep `minSdk 26`, `compileSdk`/`targetSdk 35`. Guard newer APIs with `Build.VERSION.SDK_INT`. Do not add dependencies that raise minSdk without discussion.
- **Compose:** stick to the existing BOM/dependencies unless necessary. There is no true backdrop blur in this Compose setup; the bottom pill layers translucent gradients, border, shadow, and a clipped `Modifier.blur` decorative halo to simulate Nothing glass.
- **Icons:** `material-icons-extended` is available; imported via `androidx.compose.material.icons.outlined.*`.
- **Privacy:** no network/analytics/upload code. Keep all media and settings local.
- **Settings:** add new preferences to `AppSettings` in `PhotoData.kt` with defaults, read/write in `PhotosStore`, migrate old keys if replacing one, and expose controls in `NothingSettingsContent`.
- **State updates:** after mutating `PhotosStore` data that feeds derived Compose state (`secretUris`, `albumShapes`, favorites via `refreshToken`), update the corresponding state so UI recomputes. For secret moves, always set `secretUris = store.secretUris()` alongside `refreshToken++`.
- **Dialogs/snackbars:** use existing helpers (`NameAlbumDialog`, `ConfirmDialog`, `toast`/`snackbarHost`).
- **Back handling:** keep `BackHandler` order in sync (viewer → secret → album → search → selection → Home).
- **Docs:** update `CHANGELOG.md` under `## Unreleased`; update this file and/or `README.md` if file responsibilities or features change.
- **Versioning:** `versionCode`/`versionName` live in `app/build.gradle.kts`.

## Release workflow notes

- `.github/workflows/build.yml` runs on pushes to `main`, `v*` tags, PRs, and manual dispatch.
- On `main` pushes it updates the rolling `latest` pre-release (`app-debug.apk`, `app-release-unsigned.apk`).
- On `v*` tag pushes it publishes a stable release for that tag and uploads the APKs automatically.
- When creating a stable release manually, prefer creating/pushing the tag and letting CI upload assets. If APKs are uploaded manually as well, CI's tag run will add duplicates; remove extras with `gh release delete-asset <tag> <asset> -y`. Also avoid uploading the unsigned release APK unless specifically needed.

## Known limitations

- No unit/instrumented tests exist yet.
- Full Gradle builds require an installed Android SDK; environments without one cannot verify compilation.
- Secret Photos relies on Android authentication and URI filtering in app preferences; it does not encrypt media files.
- The viewer/editor does not edit images or videos.
- Screenshots are not yet included in the README.

## Definition of done

- [ ] Change is focused and matches the existing Nothing design/architecture.
- [ ] `./gradlew assembleDebug` succeeds (if SDK available); otherwise state clearly that only syntax checks were run.
- [ ] Relevant flows smoke-tested on device/emulator if possible, especially media permissions, biometric/passcode auth, and selection actions.
- [ ] `git diff --check` is clean.
- [ ] `CHANGELOG.md` updated for user-facing changes.
- [ ] Docs updated if setup, files, or behavior changed.
- [ ] No secrets, build artifacts, or unrelated files committed.
