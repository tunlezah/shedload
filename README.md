# Shedload

Finds things in a shed. Point the phone at an Inabox sticker to open that box, or search to see
which box an item is in. Everything stays on the phone: no account, no server, and no internet
permission.

## Where it's up to

The app is built in six stages, and each one has to pass its test before the next starts.

| Stage | State |
| --- | --- |
| 1. Scan proof | Built. Not passed until all 34 payloads and live scans of N1 and N2 have been checked |
| 2. Boxes and items | Not started |
| 3. Find | Not started |
| 4. Spreadsheet | Not started |
| 5. AI handoff | Not started |
| 6. Finish | Not started |

To finish the first check, put `sticker-test-data.csv` in `shared/src/jvmTest/resources`. Until then
that test is skipped and only N1 and N2 are covered.

## Layout

- `shared` – everything that isn't tied to one phone: sticker reader, scan logic and screens. The
  Android camera and scanner are in `androidMain`.
- `androidApp` – the Android app itself, for Android 12 and later.
- `iosApp` – the iPhone app. It builds and starts, but can't scan yet.
- `tools` – the APK privacy check and the script that draws the test QR codes.

## Build and test

Needs JDK 21 and the Android 37.1 SDK. The iPhone app also needs a Mac with Xcode.

```bash
./gradlew :shared:jvmTest
```

```bash
./gradlew :androidApp:assembleDebug
```

Every push also builds an APK. Open the run under Actions, and download `shedload-<commit>.apk` from
Artifacts at the bottom of the page. GitHub signs each one with a throwaway key, so uninstall the
old app before installing a new one.

The tests also draw every screen to `shared/build/screens`. On each push, GitHub Actions runs them,
starts the app on Android 12 and 15 emulators, and builds the iPhone app. None of that proves the
camera can read a real sticker. That has to be tried on a phone.

## Rules

- Shared code never uses an Android-only library. Camera, scanner and vibration sit behind the
  interfaces in `platform/Platform.kt`.
- The scanner hands over raw bytes. Only `StickerReader` turns them into a sticker ID, and nothing
  converts a payload to text first.
- The sticker layout check is exact. Loosening it would change the ID of stickers already in use.
