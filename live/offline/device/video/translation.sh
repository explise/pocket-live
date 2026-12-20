#!/usr/bin/env bash
# Run after replay.sh. Only the isolated harness can answer these fixture prompts.
set -euo pipefail
qa(){ "${ANDROID_HOME:?}/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | grep -q PocketLiveQA
hook(){ qa shell "am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action $1 ${2:-}" >/dev/null; }
files=/sdcard/Android/data/com.pocketharness.live/files
turn(){
    hook request "--es text '$1' --ez spoken $2"
    for attempt in {1..15}; do
        sleep .6
        hook state "--es nonce chat"
        sleep .5
        panel=$(qa shell cat "$files/harness-state.json" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("panel",""))')
        if [[ "$panel" == *"$3"* ]]; then echo "$panel"; return; fi
    done
    echo "Expected $3, got $panel"; exit 1
}
qa shell am force-stop com.pocketfixture.video
qa shell am start -W -n com.pocketfixture.video/.VideoActivity --ez chat true >/dev/null
sleep 1
turn "Translate this message" false "Suggested replies"
if [[ -n "${PREVIEW_DIR:-}" ]];then qa exec-out screencap -p > "$PREVIEW_DIR/translation.png"; fi
turn "the second one" true "Insert draft"
if [[ -n "${PREVIEW_DIR:-}" ]];then qa exec-out screencap -p > "$PREVIEW_DIR/reply.png"; fi
turn "other replies" true "Suggested replies"
turn "the second one" true "Insert draft"
turn "insert draft" true "Draft inserted"
qa logcat -d -s FixtureVideo:I |tail -1|grep -F 'Draft preserved'
