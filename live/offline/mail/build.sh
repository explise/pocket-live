#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then PLATFORM="$SDK/platforms/android-34/android.jar"; fi
if [ -d ../toolchain/jdk ]; then export JAVA_HOME="$(cd ../toolchain/jdk && pwd)"; export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build/mail
"$BT/aapt2" link -o build/mail/app.apk -I "$PLATFORM" --manifest offline/mail/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM" -d build/mail offline/mail/Compose.java
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output build/mail build/mail/dev/pocket/demomail/Compose*.class
zip -q -j build/mail/app.apk build/mail/classes.dex
export POCKET_TEST_KEYSTORE_PASS="${POCKET_TEST_KEYSTORE_PASS:-android}"
KS="${POCKET_TEST_KEYSTORE:-debug.keystore}"
"$BT/apksigner" sign --ks "$KS" --ks-pass env:POCKET_TEST_KEYSTORE_PASS --key-pass env:POCKET_TEST_KEYSTORE_PASS --ks-key-alias "${POCKET_TEST_KEY_ALIAS:-androiddebugkey}" --out build/demo-mail.apk build/mail/app.apk
