# Shedload

Finds things in a shed. Point the phone at an Inabox sticker to open that box, or search to see
which box an item is in. Everything stays on the phone: no account, no server, and no internet
permission.

## Where it's up to

The app is built in six stages, and each one has to pass its test before the next starts.

| Stage | State |
| --- | --- |
| 1. Scan proof | Live scans of N1 and N2 passed on a phone. 32 of the 34 payloads are still unchecked |
| 2. Boxes and items | Built, with boxes inside boxes. Not passed until it has been tried on a phone |
| 3. Find | Built ahead of stage 2's check. Not passed until it has been tried on a phone |
| 4. Spreadsheet | Import built, not yet tried on a phone. Export not started |
| 5. AI handoff | Not started |
| 6. Finish | Not started |

A box can be inside another box, to any depth. One without a sticker, such as a shed or a shelf, is
called a place. It has a name instead of a code.

## Importing an inventory file

The button with a downward arrow on the home screen imports a CSV file in UTF-8. It shows what would change
before saving anything, and it never deletes anything. The first row names the columns:

```
box_code,box_name,box_kept_in,item_id,name,quantity,unit,category,brand_model,size_spec,search_words,notes,confidence
```

- There is one row for each item, with its box repeated on every row. A row with nothing from `item_id`
  onwards only describes a box.
- `box_kept_in` is the code of the box that this box is in, or the name of a place. Leave it blank for a
  box that isn't in another one. An item always needs a box or a place.
- Leave `box_code` blank for a place. `box_name` is then what tells it apart.
- `item_id` is what matches a row to an item already in the app, so never change one or use it twice. Its
  form is in `ItemId.kt`. `unit` and `category` have to be in the lists in `ItemLists.kt`.
- `confidence` is high, medium or low, or blank once a person has checked the item.

Importing a corrected file again updates what nobody has touched in the app. Items edited or moved in the
app, and boxes with another name or place there, stay as they are unless you tick "Use the file for these".
A blank box name or place on either side is filled in from the other or left alone, never erased. An item
that was removed in the app and has left the bin comes back if it is still in the file.

## The sticker check

To finish the first check, put `sticker-test-data.csv` in `shared/src/jvmTest/resources`. Until then
that test is skipped and only N1 and N2 are covered.

## Layout

- `shared` – everything that isn't tied to one phone: sticker reader, scan logic and screens. The
  Android camera and scanner are in `androidMain`.
- `shared/schemas` – the database layout, written by the build. Keep every version: they are needed to
  test that an update keeps people's data.
- `androidApp` – the Android app itself, for Android 12 and later.
- `journeyTest` – starts, stops and restarts the installed app from the outside, as a person would.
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
Artifacts at the bottom of the page.

### Set up a signing key before storing anything you care about

Until this is done, GitHub signs each APK with a throwaway key. Android then refuses to install one
over another, and **uninstalling the old app deletes every box, item and photo in it**.

Make a key once, on your own computer. It asks for a password, and `keytool` comes with any JDK.

```bash
keytool -genkeypair -keystore shedload.jks -alias shedload -keyalg RSA -keysize 4096 -validity 20000 -dname CN=Shedload
```

```bash
base64 < shedload.jks | tr -d '\n' > shedload.jks.txt
```

On GitHub, open Settings, then Secrets and variables, then Actions, and add two repository secrets:

- `SHEDLOAD_KEY` – the contents of `shedload.jks.txt`
- `SHEDLOAD_KEY_PASSWORD` – the password

Keep `shedload.jks` and its password somewhere safe, never in this repository, and delete
`shedload.jks.txt`. If the key is lost, the next update needs an uninstall. If it leaks, someone else
can sign an app that your phone accepts as an update to this one.

The tests also draw every screen to `shared/build/screens`. On each push, GitHub Actions runs them,
runs the app on Android 12 and 15 emulators, and builds the iPhone app. None of that proves the
camera can read a real sticker. That has to be tried on a phone.

## Rules

- Shared code never uses an Android-only library. Camera, scanner and vibration sit behind the
  interfaces in `platform/Platform.kt`.
- The scanner hands over raw bytes. Only `StickerReader` turns them into a sticker ID, and nothing
  converts a payload to text first.
- Every change to a database table needs a new version number and a migration. Never let Room fall
  back to deleting the data.
- The sticker layout check is exact. Loosening it would change the ID of stickers already in use.
