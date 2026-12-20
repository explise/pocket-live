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
if [ -n "${SPEECH74_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    python3 offline/device/voices74.py
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/speech74.dat)
fi
if [ -n "${ROUTES_FILE:-}" ]; then
    mkdir -p build/fixtures/assets
    cp "$ROUTES_FILE" build/fixtures/assets/routes.txt
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/routes.txt)
fi
if [ -n "${INTERRUPT_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cp {inputs,outputs,path}-24000-2-1.pcm build/fixtures/assets/
    for tag in 68 69 69b; do
        cp "interrupt$tag.dat" build/fixtures/assets/
        cut -d' ' -f1 "measured$tag.log" >"build/fixtures/assets/mixes$tag.txt"
    done
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/*-24000-2-1.pcm assets/mixes*.txt assets/interrupt*.dat)
fi
if [ -n "${TOUR_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cp tour70.dat build/fixtures/assets/
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/tour70.dat)
fi
if [ -n "${SUGGEST_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cp suggest73.dat build/fixtures/assets/
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/suggest73.dat)
fi
if [ -n "${QUESTION_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cat questions66.dat preview71.dat > build/fixtures/assets/questions66.dat
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/questions66.dat)
fi
if [ -n "${MIXED_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cp mixed63.dat build/fixtures/assets/
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/mixed63.dat)
fi
if [ -n "${EXPORT_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    cp offline/device/export.json export62.dat build/fixtures/assets/
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/export.json assets/export62.dat)
fi
if [ -n "${CAFE_TEST:-}" ]; then
    mkdir -p build/fixtures/assets
    (cd build/fixtures && touch assets/cafe.txt && zip -q ../test-unsigned.apk assets/cafe.txt)
fi
if [ -n "${DIAGRAM_FILE:-}" ]; then
    mkdir -p build/fixtures/assets
    cp "$DIAGRAM_FILE" build/fixtures/assets/diagrams.json
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/diagrams.json)
fi
if [ -n "${NAMES_FILE:-}" ]; then
    mkdir -p build/fixtures/assets
    cp "$NAMES_FILE" build/fixtures/assets/names.dat
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/names.dat)
fi
if [ -n "${BOARD_FILE:-}" ]; then
    mkdir -p build/fixtures/assets
    cp "$BOARD_FILE" build/fixtures/assets/board.dat
    if [ "${BOARD_FILE##*/}" = fresh55.dat ]; then
        (cd build/fixtures && touch assets/fresh.txt && zip -q ../test-unsigned.apk assets/fresh.txt)
    fi
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/board.dat)
fi
if [ -n "${SPOKEN_FILE:-}" ]; then
    mkdir -p build/fixtures/assets
    cp "$SPOKEN_FILE" build/fixtures/assets/spoken.dat
    (cd build/fixtures && zip -q ../test-unsigned.apk assets/spoken.dat)
fi
javac --release 8 -classpath "$PLATFORM:build/classes:offline/deps/*" -d build/check offline/device/{OfflineCheck,AudioTasks,SpokenTasks,VisualCheck}.java
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output build/check build/check/com/pocketharness/live/{OfflineCheck,AudioTasks,SpokenTasks}.class build/check/com/pocketharness/live/VisualCheck*.class
zip -q -j build/test-unsigned.apk build/check/classes.dex
export POCKET_TEST_KEYSTORE_PASS="${POCKET_TEST_KEYSTORE_PASS:-android}"
KS="${POCKET_TEST_KEYSTORE:-debug.keystore}"
"$BT/apksigner" sign --ks "$KS" --ks-pass env:POCKET_TEST_KEYSTORE_PASS --key-pass env:POCKET_TEST_KEYSTORE_PASS --ks-key-alias "${POCKET_TEST_KEY_ALIAS:-androiddebugkey}" --out build/offline-test.apk build/test-unsigned.apk
