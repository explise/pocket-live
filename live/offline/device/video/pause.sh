#!/usr/bin/env bash
set -euo pipefail
qa(){ "$ANDROID_HOME/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | tr -d '\r' | grep -qx PocketLiveQA
hook(){ qa shell "am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action $1 ${2:-}" >/dev/null; }
request(){ hook request "--es text '$1'"; }
files=/sdcard/Android/data/com.pocketharness.live/files
panel(){
  hook state "--es nonce pause"
  sleep .6
  qa shell cat "$files/harness-state.json" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("panel"))'
}
expect(){
  for i in {1..10};do
    s=$(panel)
    if [[ "$s" == *"$1"* ]];then echo "$s"; return; fi
    sleep .4
  done
  echo "Missing $1 in $s";exit 1
}
qa shell am force-stop com.pocketfixture.video
qa shell am start -W -n com.pocketfixture.video/.VideoActivity >/dev/null
hook start
sleep 2
request "Open Fixture Video and find the forecast"
expect "Which forecast"
request "Pause task"
expect "Search paused"
old=$(qa shell pidof com.pocketharness.live)
qa shell settings put secure enabled_accessibility_services "''"
sleep 1
qa shell am force-stop com.pocketharness.live
hook start
qa shell settings put secure enabled_accessibility_services com.pocketharness.live/com.pocketharness.live.HarnessService
qa shell settings put secure accessibility_enabled 1
sleep 4
hook start
sleep 1
new=$(qa shell pidof com.pocketharness.live)
[[ -n "$new" && "$old" != "$new" ]]
echo "Process changed"
s=$(panel)
[[ "$s" != *"Which forecast"* ]]
request "Resume task"
expect "Which forecast"
request "Cancel"
expect "Task cancelled"
request "Resume task"
expect "No valid paused search"
echo "PASS paused search and single-use resume"
