#!/usr/bin/env bash
# Disposable emulator only. Actual recorder lifecycle, simulated recognition results.
set -euo pipefail
qa(){ "${ANDROID_HOME:?}/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | grep -q PocketLiveQA
hook(){ qa shell "am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action $1 ${2:-}" >/dev/null; }
files=/sdcard/Android/data/com.pocketharness.live/files
await_voice(){
    local state=""
    for attempt in {1..14}; do
        sleep 1
        hook state "--es nonce talk"
        sleep .4
        state=$(qa shell cat "$files/harness-state.json" | python3 -c 'import sys,json
s=json.load(sys.stdin)
print(s.get("handsFree"),s.get("recording"),s.get("active"),s.get("panel"))')
        if [[ "$state" == "$1"* && "$state" == *"${2:-}"* ]]; then echo "$state"; return; fi
    done
    echo "Expected $1 ${2:-}, got $state"; exit 1
}
qa shell pm grant com.pocketharness.live android.permission.RECORD_AUDIO
qa shell am force-stop com.pocketfixture.video
qa shell am start -W -n com.pocketfixture.video/.VideoActivity >/dev/null
sleep 2
hook start
sleep 1
hook hands_free
await_voice "True True" "Listening"
sleep 12
await_voice "True True" "Listening"
hook hands_free "--es text 'Ask DeepSeek Name a fixture planet'"
await_voice "True True" "Saturn"
hook hands_free "--es text 'No, I meant Mars'"
await_voice "True True" "Fixture answer"
hook hands_free "--es text 'Stop listening'"
await_voice "False False"
sleep 2
await_voice "False False"
qa shell cat "$files/harness-events.jsonl" | python3 -c '
import sys,json
data=[json.loads(line)["input"] for line in sys.stdin if "\"type\":\"chat_fixture\"" in line]
assert data[-1]["request"]=="No, I meant Mars",data[-1:]
assert data[-1]["recent"][-1]==dict(request="Name a fixture planet",answer="Saturn")
print("PASS: silence, automatic follow-up, correction, stop")
'
