# Docs+

An Android document scanner.

- Live page detection with auto-capture, manual shutter and batch scanning (book, ID card and whiteboard modes too)
- Cutout, perspective flattening, shadow removal, paper whitening, wrinkle smoothing and finger removal (OpenCV)
- Page layout: real size, A4 or Letter, or a custom position and margin
- Text recognition on the phone (ML Kit): select lines on the scan, copy all, export as text or Word
- Export and convert: PDF (searchable), JPG, PNG, Word (.docx, editable text or page images) and text
- Built-in viewer (scroll, page by page, reading mode) that also opens PDF, image and Word files from other apps
- Library with grid and list views, folders, favourites, search in names and recognized text
- Recycle bin that keeps deleted scans for 30 days
- Light, Dark, Total black and System themes
- Updates itself from GitHub releases (silent install on Android 12+)

## Install

Download the APK from the [latest release](https://github.com/patschgoo/Docs-/releases/latest) and open it on your phone.
After that, Docs+ checks for updates twice a day on Wi-Fi and installs them itself (Settings › About & updates).

## Build

```
./gradlew assembleRelease
```

Needs JDK 17 and the Android SDK (compileSdk 35). Every push to `main` builds a release in GitHub Actions.

Releases are signed with `app/debug.keystore` unless the `DOCSPLUS_KEYSTORE_B64`, `DOCSPLUS_KEYSTORE_PASSWORD`,
`DOCSPLUS_KEY_ALIAS` and `DOCSPLUS_KEY_PASSWORD` secrets are set. Changing the key later means reinstalling the app once.
