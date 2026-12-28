#!/usr/bin/env bash
# Fails if a finished APK could reach the network, back itself up to the cloud, or asks for a
# permission nobody decided on. Libraries can add these without anyone noticing.
set -euo pipefail

apk="$1"
sdk="${ANDROID_HOME:-/opt/android-sdk}"
aapt2="$(find "$sdk/build-tools" -name aapt2 | sort -V | tail -1)"

expected="$(sort <<'LIST'
android.permission.CAMERA
android.permission.VIBRATE
io.github.tunlezah.shedload.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
LIST
)"
actual="$("$aapt2" dump permissions "$apk" | sed -n "s/^uses-permission.*name='\([^']*\)'.*/\1/p" | sort -u)"
if [ "$actual" != "$expected" ]; then
    echo "Permissions changed in $apk (< expected, > actual):" >&2
    diff <(echo "$expected") <(echo "$actual") >&2 || true
    exit 1
fi

manifest="$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk")"
if ! grep -q 'allowBackup.*=false' <<<"$manifest" || ! grep -q dataExtractionRules <<<"$manifest"; then
    echo "Cloud backup is not switched off in $apk" >&2
    exit 1
fi

echo "$apk: no internet permission, cloud backup off"
