# Changelog

## Unreleased

### Design (Nothing OS / nothing.in)
- Reworked UI to match Nothing: AMOLED-black background, frosted-glass cards, pill controls and dot-matrix headings
- Real Nothing fonts from [xeji01/nothingfont](https://github.com/xeji01/nothingfont): **Ntype 82 Mono** (UI/body), **Ntype 82** (headlines), **NDot 55** (dot-matrix display)
- New app icon + outline logo (`photos.png` / `photos logo.png`)
- No more "Google" Material look — Nothing glass surfaces, tinted accents, monospace labels

### Features
- **Stack** destination: a Material You-style heap of recent photos you can flick through and tap to open
- **Customizable album shapes** (Material You): Rounded, Pill, Square, Squircle — set in Settings → Appearance
- Select all / deselect all in multi-selection bars
- NDot dot-matrix text composable (`NDotText`) alongside canvas dot-matrix headings

### Bug fixes
- Media permission check now requires both images + video (API 33+) before showing the full library — previously granting only one permission reported access but returned an empty gallery
- Fixed picker crash: `PickVisualMedia` launcher type mismatch (was passing `PickVisualMediaRequest` to the wrong contract)
- Viewer video leak: `VideoView` now keys on URI and stops playback on disposal
- Viewer crash guard when the viewed item leaves the media list

## 1.0.0
- Initial release: local gallery, custom albums, favorites, trash, settings, system theme (AMOLED/light/dark)
