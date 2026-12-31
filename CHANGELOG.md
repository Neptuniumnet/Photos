# Changelog

## Unreleased

### Design (Nothing OS / nothing.in)
- Reworked UI to match Nothing: AMOLED-black background, frosted-glass cards, pill controls and dot-matrix headings
- Real Nothing fonts from [xeji01/nothingfont](https://github.com/xeji01/nothingfont): **Ntype 82 Mono** (UI/body), **Ntype 82** (headlines), **NDot 55** (dot-matrix display)
- New app icon + outline logo (`photos.png` / `photos logo.png`)
- No more "Google" Material look — Nothing glass surfaces, tinted accents, monospace labels

### Features
- **Nothing-style blurred glass bottom pill** with Home, Albums and Favs (soft accent halo, translucent gradient, glass border, active-tab pill)
- **Favs** destination and filter; Stack remains reachable from the Home app bar
- **Secret Photos** vault in Settings → Security: unlock with fingerprint or phone passcode (BiometricPrompt on Android 10+, device credential fallback on Android 8–9). Secret items are hidden from the normal library and can be moved in/out from selection bars
- **Selectable headline font** in Settings → Appearance: Ntype, Ndot or Inter (bundled Inter variable font)
- **Stack** destination: a Material You-style heap of recent photos you can flick through and tap to open
- **Customizable album shapes** (Material You): Rounded, Pill, Square, Squircle — set a default in Settings → Appearance, and override the shape per album from each album's ⋮ menu (with reset to default)
- Select all / deselect all in multi-selection bars
- NDot dot-matrix text composable (`NDotText`) alongside canvas dot-matrix headings
- Developer credit row: text only ("Maintained and developed by Neptunium"), removed the circular "N" logo

### Bug fixes
- Media permission check now requires both images + video (API 33+) before showing the full library — previously granting only one permission reported access but returned an empty gallery
- Fixed picker crash: `PickVisualMedia` launcher type mismatch (was passing `PickVisualMediaRequest` to the wrong contract)
- Viewer video leak: `VideoView` now keys on URI and stops playback on disposal
- Viewer crash guard when the viewed item leaves the media list

### Documentation
- Refreshed `README.md` with downloads, features, privacy, CI, and community links
- Added `CONTRIBUTING.md` (setup, build commands, contribution workflow, coding guidelines, release notes)
- Added `CODE_OF_CONDUCT.md` (Contributor Covenant 2.1)
- Added `AGENTS.md` with build instructions, file-by-file repository guide, architecture, and invariants

## 1.0.0
- Initial release: local gallery, custom albums, favorites, trash, settings, system theme (AMOLED/light/dark)
