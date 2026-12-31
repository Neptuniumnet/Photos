# Photos

Photos is a free, open-source Android gallery by Neptunium, redesigned around the **Nothing OS / nothing.in** look:
AMOLED-black surfaces, frosted-glass cards, pill controls, dot-matrix NDot headings, and Nothing's **Ntype 82 Mono** /
**Ntype 82** / **NDot** fonts — keeping photos front and center with no "Google" Material look.

## Nothing design & fonts

Nothing's real font files are bundled from [xeji01/nothingfont](https://github.com/xeji01/nothingfont):

- `NType82Mono-Regular.otf` → `res/font/ntype82_mono.xml` (UI / body)
- `NType82-Regular.otf` → `res/font/ntype82.xml` (Ntype headlines)
- `Ndot55-Regular.otf` → `res/font/ndot.xml` (Ndot dot-matrix display)
- `LetteraMonoLL-Regular.otf` → `res/font/lettera_mono.xml` (secondary mono)

Inter (`Inter[opsz,wght].ttf` from Google Fonts) is bundled as `res/font/inter.ttf` for the optional Inter headline style. Headline font is selectable in Settings → Ntype / Ndot / Inter.

They load via `NothingFonts.kt` and `res/font/*.xml` — no extra steps needed.

App icon + outline logo are taken from `photos.png` / `photos logo.png` (mipmap + drawable).

## Features

- **Nothing-style blurred glass bottom pill** with Home, Albums and Favs
- **Home / Albums / Favs** navigation, plus **Stack** from the Home app bar and Settings
- Stack: Material You-style heap of recent photos — flick through, tap to open
- Custom albums (organization only, originals stay put) with **per-album customizable shapes**: Rounded, Pill, Square, Squircle — set a default in Settings and override any album from its ⋮ menu
- **Secret Photos** vault (Settings → Security → Secret photos), protected by fingerprint or phone passcode; hidden items stay out of Home, Albums, Favs, Stack and search, and can be moved in/out from multi-selection
- Favorites (including a dedicated Favs tab), screenshots, videos, recent, trash (Android media trash)
- Select all / deselect all in multi-selection
- Pinch-zoom viewer, swipe to next/prev, media details, share
- Settings: theme (AMOLED/light/dark/system), accent colour, grid columns, spacing, album shape, **headline font (Ntype / Ndot / Inter)**, Secret Photos, developer credit
- Local by design — no uploads, no analytics

## Bug fixes

- Media permission now requires both images + video (API 33+) before showing the full library
- Fixed picker contract type mismatch that crashed the photo picker
- Viewer video leak fixed (`VideoView` keys on URI, stops playback on disposal)
- Viewer crash guard when the viewed item leaves the list

## Build

- Android Studio with Android SDK 35
- JDK 17

Open this project in Android Studio and run the `app` configuration, or build it with the included Gradle wrapper:

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Photos reads local images and videos through Android's media permissions. Android 14 and later can grant selected-media access. Custom albums use the system document picker and store their organization locally. Photos are not uploaded. The Trash uses Android's media trash flow on Android 11 and later.

## Project

- Application ID: `com.neptunium.photos`
- Version: `1.0.0`
- Publisher: Neptunium
- Source: https://github.com/neptuniumnet/photos

## License

This project is licensed under the GNU GPLv3. See [LICENSE](LICENSE).
