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

## Backup and restore

The two arrows on the home screen open the backup page. **A backup on another device is the only thing that
survives a lost phone or an uninstalled app.**

- **Save a backup** puts every box, place, sticker, item, photo and history entry, and the bin, in one ZIP
  file, wherever you choose. The app reads the file back and compares it before it says that it is saved.
- **Restore a backup** checks every byte of the file first, shows what is in it, and then replaces everything
  in the app. If anything goes wrong on the way, nothing changes.
- What a restore replaced stays in the app for 30 days. **Put back** on the same page brings it back.

A backup isn't encrypted, so anyone who has the file can see what is in it. Any computer can open it:
`inventory.json` has the inventory, `photos` has the pictures, and `sha256sum -c checksums.txt` checks them.

## The web app for iPhone

`web` is Shedload as a web page, for using it on an iPhone or iPad until the iPhone app can be installed. It
has boxes, places, photos, scanning, search, import, and backup and restore, and it works offline.

**Turn it on once:** on GitHub, open Settings, then Pages, and set Source to GitHub Actions. From then on, each
push to the default branch that passes its tests is published at https://tunlezah.github.io/shedload/.

**Put it on the phone:** open that address in Safari, tap Share, then Add to Home Screen, and open it from there.
Do that before adding any boxes. Safari [deletes what a tab has stored](https://webkit.org/tracking-prevention/)
after a week without a visit. An app on the Home Screen is exempt, but it can't see what the tab stored.

- Everything stays on the phone, in the browser's own database. The page is public, but it holds only the app,
  and its security policy lets it contact nothing but its own address.
- **Deleting it from the Home Screen deletes its data**, so save backups. They are the same files as the Android
  app's, so either one can restore the other's. That is also how to move everything to the iPhone app later.
- iOS asks for the camera again each time the app is opened. If the camera won't start, take a photo of the
  sticker instead.
- "Where exactly, and notes" is the same thing as Notes in the Android app.

The rules in `web/js` are copies of the Kotlin ones. When a table, a list or an import rule changes, change both.
The tests in `web/test` read the Kotlin files and fail if the tables or lists differ. In `web`, `npm start` serves
the app on this computer, `npm test` checks the rules, and `npm run journey` uses the app as a person would.

## Layout

- `shared` – everything that isn't tied to one phone: sticker reader, scan logic and screens. The
  Android camera and scanner are in `androidMain`.
- `shared/schemas` – the database layout, written by the build. Keep every version: they are needed to
  test that an update keeps people's data.
- `androidApp` – the Android app itself, for Android 12 and later.
- `journeyTest` – starts, stops and restarts the installed app from the outside, as a person would.
- `iosApp` – the iPhone app. It builds and starts, but can't scan yet.
- `web` – the web app. It uses no framework and has no build step. `web/vendor` has the QR reader, zxing-wasm 3.1.9 (MIT), which holds zxing-cpp (Apache 2.0).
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
- A backup has to hold everything. A new table goes into `Everything`, and a new column needs a default so
  that old backups still open. If an older app would misread the result, raise `BACKUP_FORMAT`. Never change
  the sample backups in the tests: add another one.
- The sticker layout check is exact. Loosening it would change the ID of stickers already in use.
