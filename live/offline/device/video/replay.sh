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
run_goal "Open Fixture Video and find Aurora" "Aurora forecast" false "Aurora forecast"
