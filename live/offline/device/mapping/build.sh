#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
[[ -f "$PLATFORM" ]] || PLATFORM="$SDK/platforms/android-34/android.jar"
SRC=offline/device/mapping
OUT=$(mktemp -d build/mapping.XXXXXXXX)
mkdir "$OUT/classes" "$OUT/dex"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLATFORM" --manifest "$SRC/AndroidManifest.xml" --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM:build/classes:offline/deps/*" -d "$OUT/classes" "$SRC/MappingCheck.java"
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output "$OUT/dex" "$OUT/classes/com/pocketharness/live/"*.class
zip -q -j "$OUT/base.apk" "$OUT/dex/classes.dex"
export POCKET_TEST_KEYSTORE_PASS="${POCKET_TEST_KEYSTORE_PASS:-${POCKET_KEYSTORE_PASS:-android}}"
"$BT/apksigner" sign --ks "${POCKET_TEST_KEYSTORE:-${POCKET_KEYSTORE:-debug.keystore}}" --ks-pass env:POCKET_TEST_KEYSTORE_PASS --key-pass env:POCKET_TEST_KEYSTORE_PASS --ks-key-alias "${POCKET_TEST_KEY_ALIAS:-${POCKET_KEY_ALIAS:-androiddebugkey}}" --out build/mapping-test.apk "$OUT/base.apk"
