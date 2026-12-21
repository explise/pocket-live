#!/usr/bin/env bash
# Run after offline/device/start-headless.sh, build.sh and the --video-fixture harness build.
set -euo pipefail
cd "$(dirname "$0")/../../.."
qa(){ "${ANDROID_HOME:?}/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | grep -q PocketLiveQA
grep -q com.pocketfixture.video build/visual-harness-src/src/com/pocketharness/AppGoal.java
hook(){ qa shell "am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action $1 ${2:-}" >/dev/null; }
qa install --no-incremental -r build/video-test.apk
qa install --no-incremental -r build/VisualHarness.apk
qa shell input keyevent KEYCODE_WAKEUP
qa shell wm dismiss-keyguard
hook setup
qa shell settings put secure enabled_accessibility_services com.pocketharness.live/com.pocketharness.live.HarnessService
qa shell settings put secure accessibility_enabled 1
sleep 2
hook start
run_goal(){
    qa shell am force-stop com.pocketfixture.video
    qa shell input keyevent HOME
    sleep 1
    local since
    since=$(qa shell date '+%s' | tr -d '\r')
    hook request "--es text '$1' --ez spoken $3"
    for attempt in {1..20}; do
        sleep 1
        logs=$(qa logcat -d -v epoch -s FixtureVideo:I | awk -v since="$since" '$1+0 >= since')
        if grep -q FAIL <<<"$logs"; then echo "$logs"; exit 1; fi
        if grep -q "$2" <<<"$logs"; then
            sleep 2
            hook state "--es nonce verify"
            sleep 1
            qa shell cat /sdcard/Android/data/com.pocketharness.live/files/harness-state.json |
                python3 -c 'import sys,json; s=json.load(sys.stdin)["panel"]; print(s); assert sys.argv[1] in s' "$4"
            return
        fi
    done
    echo "$logs"; exit 1
}
run_goal "Open YouTube and play something" "Playing ocean waves" false "YouTube is playing"
run_goal "Open Fixture Video and go to History" "History" true "Opened History"
events=/sdcard/Android/data/com.pocketharness.live/files/harness-events.jsonl
qa shell "touch ${events%/*}/reject-heading"
run_goal "Open Fixture Video and find Aurora" "Aurora forecast" false "Aurora forecast"

qa shell cat "$events" | python3 -c '
import json,sys
turns=[json.loads(line) for line in sys.stdin]
turns=[t for t in turns if t.get("request")=="Open Fixture Video and find Aurora" and "decision" in t]
first=next(i for i,t in reversed(list(enumerate(turns))) if t["decision"].get("tool")=="tap"
           and any(x["id"]==t["decision"]["id"] and x["label"]=="Browse" for x in t["input"]["items"]))
retry=turns[first+1]["input"]
assert retry["recovery"]["tap"]==[x["id"] for x in retry["items"] if x.get("can")=="tap"][:12]
assert "recovery" not in turns[-1]["input"]
print("PASS rejected heading, current choices, recovery reset")
'

# The spoken follow-up must see the verified result in the same screen context.
hook request "--es text 'What did you find' --ez spoken true"
for attempt in {1..15}; do
    sleep .6
    if qa shell cat "$events" | python3 -c '
import json,sys
events=[json.loads(line) for line in sys.stdin]
matches=[e["input"] for e in events if e.get("request")=="What did you find" and e.get("type")=="provider"]
if not matches:sys.exit(1)
assert matches[-1]["context"]["recent"][-1]==dict(request="Open Fixture Video and find Aurora",answer="Aurora forecast")
'; then echo "PASS spoken follow-up on verified result"; break; fi
    if [[ "$attempt" == 15 ]]; then echo "Missing verified lookup context"; exit 1; fi
done

# Exercise the current window with the cloud fixture enabled. No provider calls expected.
provider_count(){ qa shell cat "$events" | grep -c '"type":"provider"'; }
before=$(provider_count)
picture(){
    qa shell am force-stop com.pocketfixture.video
    qa shell am start -W -n com.pocketfixture.video/.VideoActivity --ez pictures true >/dev/null
    sleep 1
    hook request "--es text '$1' --ez spoken $3"
    if [[ -n "${4:-}" ]]; then
        sleep 2
        hook state "--es nonce asking"
        sleep 1
        qa shell cat /sdcard/Android/data/com.pocketharness.live/files/harness-state.json | grep -q 'Which picture'
        hook request "--es text '$4'"
    fi
    for attempt in {1..12}; do
        sleep .5
        result=$(qa logcat -d -s FixtureVideo:I | tail -1)
        if [[ "$result" == *"$2"* ]]; then echo "$result"; return; fi
        if [[ "$result" == *FAIL* ]]; then break; fi
    done
    echo "Expected $2, got $result"; exit 1
}
picture "Click on an image" "First photo" true
picture "Tap the second photo" "Second photo" false
picture "Open the sunset picture" "Native photo" false
picture "Tap the cat picture" "Second photo" false "the second one"
[[ "$(provider_count)" == "$before" ]]
