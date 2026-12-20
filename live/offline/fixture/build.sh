#!/usr/bin/env bash
# Builds the independent offline fixture APK (dev.pocket.fixture). No network permission.
set -eu
cd "$(dirname "$0")/../.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-../toolchain/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then PLATFORM="$SDK/platforms/android-34/android.jar"; fi
if [ -d ../toolchain/jdk ]; then export JAVA_HOME="$(cd ../toolchain/jdk && pwd)"; export PATH="$JAVA_HOME/bin:$PATH"; fi
rm -rf build/fixture
mkdir -p build/fixture/classes
"$BT/aapt2" link -o build/fixture/app.apk -I "$PLATFORM" --manifest offline/fixture/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34
javac --release 8 -classpath "$PLATFORM" -d build/fixture/classes offline/fixture/FixtureActivity.java
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output build/fixture build/fixture/classes/dev/pocket/fixture/*.class
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('build/fixture/app.apk','a') as z:
    z.write('build/fixture/classes.dex','classes.dex')
PY
KS="${POCKET_DEBUG_KEYSTORE:-debug.keystore}"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out build/fixture.apk build/fixture/app.apk
echo "Fixture APK → $(pwd)/build/fixture.apk"
