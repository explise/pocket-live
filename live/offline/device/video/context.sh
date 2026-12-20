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
turn "Clear conversation" false "Conversation cleared"
turn "Ask DeepSeek Name a fixture planet" false Saturn
turn "Tell me more" true "Fixture answer"
turn "Make it shorter" false "Fixture answer"
turn "Clear conversation" true "Conversation cleared"
turn "Ask DeepSeek Tell me more" false "Fixture answer"
qa shell cat "$files/harness-events.jsonl" | python3 -c '
import sys,json
turns=[json.loads(line)["input"] for line in sys.stdin if "\"type\":\"chat_fixture\"" in line][-4:]
q=dict(request="Name a fixture planet",answer="Saturn")
a=dict(request="Tell me more",answer="Fixture answer")
assert [t.get("recent",[]) for t in turns]==[[],[q],[q,a],[]], turns
print("PASS: typed/voice continuity, ordering and reset")
'
turn "Clear conversation" false "Conversation cleared"
turn "Ask DeepSeek what is on this screen" false "what is visible on this screen"
turn "Tell me more" false "what is visible on this screen"
qa shell cat "$files/harness-events.jsonl" | python3 -c '
import sys,json
turns=[json.loads(line)["input"] for line in sys.stdin if "\"type\":\"provider\"" in line][-2:]
assert turns[0]["request"]=="what is on this screen",turns
assert turns[1]["request"]=="Tell me more",turns
assert turns[1]["context"]["recent"]==[dict(request=turns[0]["request"],answer="I can help with what is visible on this screen.")],turns
print("PASS: same-screen follow-up")
'
