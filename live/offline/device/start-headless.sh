#!/usr/bin/env bash
# Fresh test instance only. The launcher deliberately stays in the foreground.
set -euo pipefail
cd "$(dirname "$0")/../.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
image="${LIVE_SYSTEM_IMAGE:-$ANDROID_HOME/system-images/android-33/google_apis/x86_64}"
template="${LIVE_AVD_CONFIG:-$HOME/.android/avd/AndroidWorldAvd.avd/config.ini}"
[[ -f "$template" && -f "$image/system.img" ]] || { echo 'Set LIVE_AVD_CONFIG and LIVE_SYSTEM_IMAGE' >&2; exit 1; }
devices="$(adb devices)"
if grep -q '^emulator-5586[[:space:]]' <<<"$devices"; then
    echo 'emulator-5586 is occupied. Reuse the active test session only after verifying its identity.' >&2
    exit 1
fi
export ANDROID_AVD_HOME="$(mktemp -d "${TMPDIR:-/tmp}/pocket-qa.XXXXXXXX")"
avd="$ANDROID_AVD_HOME/PocketLiveQA.avd"
mkdir "$avd"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-33\n' "$avd" > "$ANDROID_AVD_HOME/PocketLiveQA.ini"
# No userdata, snapshots or host camera/microphone from the template.
sed -E '/^(image.sysdir.1|disk.dataPartition.path|disk.dataPartition.size|sdcard.path|hw.camera.front|hw.camera.back|hw.audioInput|snapshot.present|skin.path) *=/d;s/AndroidWorldAvd/PocketLiveQA/g' "$template" > "$avd/config.ini"
printf 'image.sysdir.1 = %s/\ndisk.dataPartition.path = <temp>\ndisk.dataPartition.size = 6442450944\nhw.camera.front = none\nhw.camera.back = none\nhw.audioInput = no\n' "$image" >> "$avd/config.ini"
echo "Disposable session $ANDROID_AVD_HOME on emulator-5586"
exec emulator -avd PocketLiveQA -sysdir "$image" -port 5586 -grpc 8566 -grpc-use-token -no-window -no-snapshot -no-audio -no-boot-anim -gpu lavapipe -cores 3 -memory 2560
