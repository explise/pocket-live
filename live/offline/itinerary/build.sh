#!/usr/bin/env bash
# Builds the independent Travel Board fixture APK (dev.pocket.itinerary). No network permission.
set -eu
cd "$(dirname "$0")/../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then PLATFORM="$SDK/platforms/android-34/android.jar"; fi
if [ -d ../toolchain/jdk ]; then export JAVA_HOME="$(cd ../toolchain/jdk && pwd)"; export PATH="$JAVA_HOME/bin:$PATH"; fi
rm -rf build/itinerary
mkdir -p build/itinerary/classes
"$BT/aapt2" link -o build/itinerary/app.apk -I "$PLATFORM" --manifest offline/itinerary/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM" -d build/itinerary/classes offline/itinerary/ItineraryActivity.java
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output build/itinerary build/itinerary/classes/dev/pocket/itinerary/*.class
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('build/itinerary/app.apk','a') as z:
    z.write('build/itinerary/classes.dex','classes.dex')
PY
export POCKET_TEST_KEYSTORE_PASS="${POCKET_TEST_KEYSTORE_PASS:-android}"
KS="${POCKET_TEST_KEYSTORE:-debug.keystore}"
"$BT/apksigner" sign --ks "$KS" --ks-pass env:POCKET_TEST_KEYSTORE_PASS --key-pass env:POCKET_TEST_KEYSTORE_PASS --ks-key-alias "${POCKET_TEST_KEY_ALIAS:-androiddebugkey}" --out build/itinerary.apk build/itinerary/app.apk
echo "Itinerary APK → $(pwd)/build/itinerary.apk"
