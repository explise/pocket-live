#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then PLATFORM="$SDK/platforms/android-34/android.jar"; fi
if [ -d ../toolchain/jdk ]; then export JAVA_HOME="$(cd ../toolchain/jdk && pwd)"; export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build/check
"$BT/aapt2" link -o build/test-unsigned.apk -I "$PLATFORM" --manifest offline/device/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM:build/classes:offline/deps/*" -d build/check offline/device/OfflineCheck.java
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output build/check build/check/com/pocketharness/live/OfflineCheck.class
zip -q -j build/test-unsigned.apk build/check/classes.dex
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out build/offline-test.apk build/test-unsigned.apk
