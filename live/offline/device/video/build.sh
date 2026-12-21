#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
[[ -f "$PLATFORM" ]] || PLATFORM="$SDK/platforms/android-34/android.jar"
SRC=offline/device/video
OUT=$(mktemp -d build/video.XXXXXXXX)
mkdir "$OUT/classes" "$OUT/dex" "$OUT/assets"
cp "$SRC/catalog.txt" "$OUT/assets/"
"$BT/aapt2" link -A "$OUT/assets" -o "$OUT/base.apk" -I "$PLATFORM" --manifest "$SRC/AndroidManifest.xml" --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM:build/classes:offline/deps/*" -d "$OUT/classes" "$SRC/VideoActivity.java"
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output "$OUT/dex" "$OUT/classes/com/pocketfixture/video/"*.class
zip -q -j "$OUT/base.apk" "$OUT/dex/classes.dex"
export POCKET_TEST_KEYSTORE_PASS="${POCKET_TEST_KEYSTORE_PASS:-${POCKET_KEYSTORE_PASS:-android}}"
"$BT/apksigner" sign --ks "${POCKET_TEST_KEYSTORE:-${POCKET_KEYSTORE:-debug.keystore}}" --ks-pass env:POCKET_TEST_KEYSTORE_PASS --key-pass env:POCKET_TEST_KEYSTORE_PASS --ks-key-alias "${POCKET_TEST_KEY_ALIAS:-${POCKET_KEY_ALIAS:-androiddebugkey}}" --out build/video-test.apk "$OUT/base.apk"
