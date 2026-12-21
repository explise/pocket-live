#!/usr/bin/env bash
set -euo pipefail
qa(){ "${ANDROID_HOME:?}/platform-tools/adb" -s emulator-5586 "$@"; }
qa emu avd name | tr -d '\r' | grep -qx PocketLiveQA
events=/sdcard/Android/data/com.pocketharness.live/files/harness-events.jsonl
size=$(qa shell "wc -l < $events" | tr -d '\r ')
qa shell am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action bar_session
qa shell cat "$events" | python3 -c '
import json,sys
rows=[json.loads(s) for s in list(sys.stdin)[int(sys.argv[1]):]]
if not any(r.get("type")=="bar_session" and r.get("started") is True and r.get("ended") is True for r in rows):
    raise SystemExit("No fresh start and teardown evidence")
print("Live session created and cleared")
' "$size"
