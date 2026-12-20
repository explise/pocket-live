#!/usr/bin/env bash
# Builds PocketHarness.apk from scratch — no Gradle, just aapt2/javac/d8/apksigner.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TC="$ROOT/../toolchain"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$TC/sdk}}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then PLATFORM="$SDK/platforms/android-34/android.jar"; fi
SRC="$ROOT/apk-project"
OUT="$ROOT/build"

if [ -d "$TC/jdk" ]; then export JAVA_HOME="$TC/jdk"; fi
if [ -z "${JAVA_HOME:-}" ]; then JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"; export JAVA_HOME; fi
export PATH="$JAVA_HOME/bin:$PATH"

rm -rf "$OUT"
mkdir -p "$SRC/assets" "$OUT/classes" "$OUT/dex"
cd "$OUT"
python3 "$ROOT/offline/pack.py"
python3 "$ROOT/offline/sample.py"
DEPS="$ROOT/offline/deps"
JARS=("$DEPS"/onnxruntime-android-1.22.0.jar "$DEPS"/jna-5.18.1.jar "$DEPS"/vosk-android-0.3.75.jar)

echo "[1/6] aapt2: compile + link resources & manifest"
"$BT/aapt2" compile --dir "$SRC/res" -o compiled.zip
mkdir -p gen
"$BT/aapt2" link \
    -o unsigned.apk \
    -I "$PLATFORM" \
    --manifest "$SRC/AndroidManifest.xml" -A "$SRC/assets" \
    --min-sdk-version 24 --target-sdk-version 34 \
    --version-code 93 --version-name "0.79.0-live" \
    --auto-add-overlay \
    --java gen \
    compiled.zip

echo "[2/6] javac"
find "$SRC/src" "$OUT/gen" -name '*.java' > sources.txt
javac --release 8 -classpath "$PLATFORM:$DEPS/*" -d classes @sources.txt

echo "[3/6] d8: dex"
find classes -name '*.class' > classlist.txt
"$BT/d8" --release --lib "$PLATFORM" --min-api 24 \
    --output dex "${JARS[@]}" $(tr '\n' ' ' < classlist.txt)
test -f dex/classes.dex

echo "[4/6] pack classes.dex into apk"
cp unsigned.apk full.apk
if command -v zip >/dev/null 2>&1; then
  (cd dex && zip -q -j ../full.apk classes.dex)
elif command -v python3 >/dev/null 2>&1; then
  python3 - <<'PY'
import zipfile
z = zipfile.ZipFile('full.apk', 'a')
z.write('dex/classes.dex', 'classes.dex')
z.close()
PY
else
  echo "need zip or python3"; exit 1
fi

python3 "$ROOT/offline/pack.py" full.apk
echo "[5/6] zipalign"
"$BT/zipalign" -f -p 4 full.apk aligned.apk

echo "[6/6] sign (debug keystore)"
KS="${POCKET_KEYSTORE:-$ROOT/debug.keystore}"
if [[ -z "${POCKET_KEYSTORE:-}" && ! -f "$KS" ]]; then
    keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Pocket Live Debug"
fi
test -f "$KS"
export POCKET_KEYSTORE_PASS="${POCKET_KEYSTORE_PASS:-android}"
"$BT/apksigner" sign --ks "$KS" --ks-pass env:POCKET_KEYSTORE_PASS --key-pass env:POCKET_KEYSTORE_PASS --ks-key-alias "${POCKET_KEY_ALIAS:-androiddebugkey}" \
    --out "$ROOT/PocketHarness.apk" aligned.apk
"$BT/apksigner" verify "$ROOT/PocketHarness.apk"

echo ""
echo "BUILD OK → $ROOT/PocketHarness.apk"
ls -la "$ROOT/PocketHarness.apk"
