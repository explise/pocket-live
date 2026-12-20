#!/usr/bin/env bash
# Run immediately after replay.sh on the same disposable emulator.
set -euo pipefail
qa(){ "${ANDROID_HOME:?}/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | grep -q PocketLiveQA
hook(){ qa shell "am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action $1 ${2:-}" >/dev/null; }
files=/sdcard/Android/data/com.pocketharness.live/files
await_panel(){
    local text=""
    for attempt in {1..20}; do
        hook state "--es nonce check"
        sleep .4
        text=$(qa shell cat "$files/harness-state.json" | python3 -c 'import json,sys;print(json.load(sys.stdin).get("panel",""))')
        if [[ "$text" == *"$1"* ]]; then echo "$text"; return; fi
    done
    echo "Missing $1 in $text"; exit 1
}
ask(){
    qa shell am force-stop com.pocketfixture.video
    qa shell input keyevent HOME
    sleep 1
    hook request "--es text 'Open Fixture Video and find the forecast'"
    await_panel "Which forecast should I look for?"
}
ask
hook request "--es text '123456'"
await_panel "without private details"
hook request "--es text 'Aurora' --ez spoken true"
await_panel "On screen · Aurora forecast"
qa shell cat "$files/harness-events.jsonl" | python3 -c '
import json,sys
data=[json.loads(line)["input"] for line in sys.stdin if "\"type\":\"provider\"" in line]
assert not any("123456" in str(d) for d in data)
assert data[-1]["clarifications"]==[dict(question="Which forecast should I look for?",answer="Aurora")]
assert data[-1]["request"]=="Open Fixture Video and find the forecast"
'
ask
hook request "--es text 'cancel'"
await_panel "Task cancelled"
ask
qa shell input keyevent HOME
sleep 1
hook request "--es text 'Aurora'"
await_panel "app or provider changed"
