# Contributing to Photos

Thanks for taking the time to improve Photos. This project is a local-first Android gallery with a Nothing-inspired Compose UI. Contributions of bug fixes, UI polish, documentation, and thoughtful features are welcome.

By participating, you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Ways to contribute

- Report bugs with clear steps to reproduce, device/Android version, and screenshots or screen recordings when possible.
- Suggest features that fit the app's local-first, privacy-focused direction.
- Improve code, accessibility, documentation, or translations.
- Test changes on a real device and report regressions.

Please check existing [issues](https://github.com/Neptuniumnet/Photos/issues) before opening a new one. For security-sensitive reports, avoid posting private media or personal information publicly.

## Development setup

### Requirements

- **JDK 17**
- **Android SDK 35** (platform 35 + matching build tools)
- Android Studio Ladybug or newer (recommended), or the included Gradle wrapper
- A device or emulator running Android 8.0 (API 26) or newer

### Configure the SDK

If Android Studio is installed, open the project once so it creates `local.properties`. Otherwise create `local.properties` in the repository root:

```properties
sdk.dir=/path/to/Android/Sdk
```

Alternatively set the `ANDROID_HOME` environment variable. `local.properties` is ignored by git and must not be committed.

### Build commands

Debug build (installable, debug-signed):

```sh
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

Release build (unsigned):

```sh
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

Install the debug build on a connected device:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat` instead of `./gradlew`.

### Checks

There is currently no automated test suite. Before opening a pull request:

1. Make sure `./gradlew assembleDebug` succeeds.
2. Smoke-test the affected flow on a device or emulator (Android 8–9 for legacy passcode fallback, Android 10+ for biometric prompts, Android 13+ for media permissions if relevant).
3. Run `git diff --check` to catch whitespace errors.

If the Android SDK is unavailable in your environment, a Kotlin syntax-only smoke check can help catch parser errors, but it does **not** replace a Gradle build:

```sh
kotlinc app/src/main/java/com/neptunium/photos/*.kt -d /tmp/out.jar 2>&1 \
  | grep -iE "expecting|syntax|unexpected|missing|illegal"
```

## Project guide

Read [AGENTS.md](AGENTS.md) for a file-by-file map of the repository and the app's architecture. Key points:

- `MainActivity.kt` owns screens, navigation, selection, the viewer, and Secret Photos authentication.
- `DesignSystem.kt` holds Nothing-style colours, typography, glass surfaces, pills, and album shapes.
- `PhotoData.kt` holds models, `PhotosStore` preferences, and MediaStore queries.
- `NothingFonts.kt` exposes bundled font families.
- UI text is currently written inline in Kotlin; keep wording concise and consistent with the existing monospace label style.

## Coding guidelines

- Write Kotlin in official style (`kotlin.code.style=official`) and follow existing Compose patterns.
- Keep the UI consistent with the Nothing aesthetic: AMOLED/glass surfaces, pill controls, monospace labels, and restrained accents.
- Maintain compatibility with `minSdk 26` and `compileSdk 35`, using the existing Compose BOM and dependency versions unless a change truly needs an update.
- Keep the app local-only. Do not add uploads, analytics, tracking, or unnecessary network permissions.
- Do not claim Secret Photos encrypts files; it is an in-app lock backed by system authentication.
- Reuse `PhotosStore` for persisted preferences instead of adding new storage mechanisms unless necessary.
- Prefer small, focused changes with clear commit messages.
- Update `CHANGELOG.md` under `## Unreleased` for user-facing changes.
- Update `README.md` and `AGENTS.md` when behavior, setup, or file responsibilities change.

## Pull requests

1. Fork the repository and create a branch from `main` (for example `fix/album-crash` or `feat/xyz`).
2. Make your changes and verify the debug build succeeds.
3. Include screenshots or a short screen recording for UI changes.
4. Describe what changed, why, and how you tested it.
5. Open the pull request against `main`.

Please keep pull requests focused. Large refactors or new dependencies should be discussed in an issue first.

## Commit messages

Use short imperative subjects, for example:

```text
Fix viewer crash when media is removed
Add headline font picker
Update Secret Photos docs
```

## Release and CI notes

- Pushing to `main` triggers `.github/workflows/build.yml`, which builds debug and release APKs and updates the rolling `latest` pre-release.
- Pushing a tag matching `v*` (for example `v1.1.0`) publishes a stable GitHub Release and uploads the APKs.
- Do not manually upload duplicate APK assets to a tag release after creating the tag, or the release will contain duplicates. Let the workflow handle asset uploads, then remove any accidental duplicates with `gh release delete-asset`.
- Never commit `local.properties`, keystores, signing passwords, build outputs, or personal media.

## Questions

Open a [GitHub issue](https://github.com/Neptuniumnet/Photos/issues) for questions about setup or implementation.
