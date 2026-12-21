#!/usr/bin/env bash
# Deterministic destination-draft replay on one disposable PocketLiveQA emulator.
# Uses the isolated visual-harness TestHook receiver and scripted HarnessTransport only.
# Never install or run this script on a personal device.
set -euo pipefail
cd "$(dirname "$0")/../../.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
qa(){ "$ADB" -s emulator-5586 "$@"; }
qa emu avd name | tr -d '\r' | grep -qx 'PocketLiveQA'
[[ -f build/VisualHarness.apk ]] || { echo 'Missing build/VisualHarness.apk. Run python3 offline/visual/eval/build_harness.py --video-fixture first.' >&2; exit 1; }
[[ -f build/video-test.apk ]] || { echo 'Missing build/video-test.apk. Run bash offline/device/video/build.sh first.' >&2; exit 1; }
[[ -f build/demo-mail.apk ]] || { echo 'Missing build/demo-mail.apk. Run bash offline/mail/build.sh first.' >&2; exit 1; }
[[ -f build/visual-harness-src/src/com/pocketharness/AppGoal.java ]] || { echo 'Missing harness source copy.' >&2; exit 1; }
grep -q 'com\.pocketfixture\.video' build/visual-harness-src/src/com/pocketharness/AppGoal.java || { echo 'Harness was not built with --video-fixture.' >&2; exit 1; }
grep -q 'new HarnessTransport()' build/visual-harness-src/src/com/pocketharness/AppAgent.java || { echo 'Harness AppAgent does not use the scripted transport.' >&2; exit 1; }
if grep -Rq --include='*.java' -E 'Harbor|Orchard' apk-project/src; then
    echo 'Fixture-specific title leaked into production source.' >&2; exit 1
fi
if grep -q 'INTERNET' offline/device/video/AndroidManifest.xml offline/mail/AndroidManifest.xml; then
    echo 'Fixture or demo mail manifest unexpectedly requests network permission.' >&2; exit 1
fi
files=/sdcard/Android/data/com.pocketharness.live/files
cleanup(){ qa shell "rm -f $files/fixture-model $files/decision-* $files/harness-hold $files/harness-hold-long" >/dev/null 2>&1 || true; }
trap cleanup EXIT

python3 - <<'PY'
import base64
import json
import os
import re
import shlex
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = [os.environ.get("ADB", os.path.join(os.environ.get("ANDROID_HOME", os.path.expanduser("~/android-sdk")), "platform-tools", "adb")), "-s", "emulator-5586"]
FILES = "/sdcard/Android/data/com.pocketharness.live/files"
EVENTS = FILES + "/harness-events.jsonl"
STATE = FILES + "/harness-state.json"
EVIDENCE = Path("build/handoff-evidence")
FIXTURE = "com.pocketfixture.video/com.pocketfixture.video.VideoActivity"
DRAFT = "com.pocketharness.live/com.pocketharness.live.DraftActivity"
COMPOSE = "dev.pocket.demomail/dev.pocket.demomail.Compose"
GOAL = "Open Fixture Video and find Harbor and draft an email about the result"
FIXTURE_GOAL = "In Fixture Video, find Harbor and draft an email about it"
QUERY = "Harbor"

if EVIDENCE.exists():
    shutil.rmtree(EVIDENCE)
EVIDENCE.mkdir(parents=True)

processed = set()
state_counter = 0
evidence = {
    "mode": "scripted-provider emulator replay (HarnessTransport; no live provider calls)",
    "device": "disposable PocketLiveQA emulator (emulator-5586)",
    "fixture_manifest_internet": False,
    "runs": [],
}


def adb(args, timeout=25, check=True, data=None):
    proc = subprocess.run(ADB + list(args), input=data, capture_output=True, timeout=timeout)
    if check and proc.returncode != 0:
        raise RuntimeError("adb " + " ".join(args) + " failed: " + proc.stderr.decode("utf-8", "replace")[:400])
    return proc.stdout


def shell(command, timeout=25, check=True):
    return adb(["shell", command], timeout=timeout, check=check).decode("utf-8", "replace").strip()


def hook(action, extras=""):
    command = ("am broadcast -n com.pocketharness.live/.TestHook -a com.pocketharness.live.TEST --es action "
               + shlex.quote(action) + (" " + extras if extras else ""))
    shell(command)


def state(tag="state"):
    global state_counter
    state_counter += 1
    nonce = tag + "-" + str(state_counter)
    hook("state", "--es nonce " + shlex.quote(nonce))
    deadline = time.time() + 10
    last = ""
    while time.time() < deadline:
        try:
            raw = shell("cat " + shlex.quote(STATE), timeout=6)
            data = json.loads(raw)
            if data.get("nonce") == nonce:
                return data
        except Exception as error:
            last = str(error)
        time.sleep(0.15)
    raise RuntimeError("State timeout: " + last)


def focus_line():
    try:
        text = shell("dumpsys window | grep mCurrentFocus", timeout=10)
    except Exception:
        return ""
    for line in reversed(text.splitlines()):
        if "mCurrentFocus" in line:
            return line
    return text


def wait_foreground(parts, timeout, label):
    deadline = time.time() + timeout
    focus = ""
    while time.time() < deadline:
        focus = focus_line()
        if all(part in focus for part in parts):
            return focus
        time.sleep(0.25)
    raise RuntimeError("Expected " + label + " in foreground, got: " + focus)


def wait_depth(fn, timeout, message, interval=0.25):
    deadline = time.time() + timeout
    last = None
    while time.time() < deadline:
        last = fn()
        if last:
            return last
        time.sleep(interval)
    raise RuntimeError(message + ("; last=" + str(last) if last is not None else ""))


def wait_service():
    def bound():
        out = shell("dumpsys accessibility | grep -A3 'Bound services:'", timeout=10, check=False)
        return ("Pocket Live" in out and "com.pocketharness.live" in out) or "com.pocketharness.live/.HarnessService" in out
    wait_depth(bound, 25, "Pocket Live accessibility service did not bind")


def read_events():
    try:
        raw = shell("cat " + shlex.quote(EVENTS), timeout=8)
    except Exception:
        return []
    events = []
    for line in raw.splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            events.append(json.loads(line))
        except Exception:
            pass
    return events


def write_decision(nonce, decision):
    payload = json.dumps(decision, separators=(",", ":")).encode("utf-8")
    encoded = base64.b64encode(payload).decode("ascii")
    target = FILES + "/decision-" + nonce
    temporary = target + ".tmp"
    shell("printf %s " + encoded + " | base64 -d > " + shlex.quote(temporary)
          + " && mv " + shlex.quote(temporary) + " " + shlex.quote(target))
    if not shell("test -s " + shlex.quote(target) + " && echo ok", check=False).strip().endswith("ok"):
        raise RuntimeError("Decision file was not written")


def result_candidates(items, query):
    found = []
    needle = query.lower()
    for item in items:
        label = str(item.get("label", ""))
        low = label.lower()
        if needle not in low or low.startswith("results for"):
            continue
        if item.get("can"):
            continue
        if item.get("role") != "text":
            continue
        found.append(item)
    return found


def ordinal_index(text):
    low = text.lower()
    if re.search(r"\bfirst\b", low):
        return 0
    if re.search(r"\bsecond\b", low):
        return 1
    if re.search(r"\bthird\b", low):
        return 2
    raise RuntimeError("Unsupported ordinal answer: " + text)


def plan_decision(input_object, query, answer, clarify, store):
    items = input_object.get("items") or []
    clarifications = input_object.get("clarifications") or []
    if clarifications:
        last_answer = str(clarifications[-1].get("answer", ""))
        store["clarification_answer"] = last_answer
        candidates = result_candidates(items, query)
        if not candidates:
            raise RuntimeError("Unsupported fixture state after clarification: " + json.dumps(items))
        index = ordinal_index(last_answer)
        if index >= len(candidates):
            raise RuntimeError("Clarification ordinal out of range")
        store["label"] = candidates[index]["label"]
        return {"tool": "finish", "id": candidates[index]["id"]}
    candidates = result_candidates(items, query)
    if candidates:
        if clarify:
            store["choices"] = [row["label"] for row in candidates]
            return {"tool": "ask", "text": "Which record should I use?",
                    "choices": [row["id"] for row in candidates]}
        store["label"] = candidates[0]["label"]
        return {"tool": "finish", "id": candidates[0]["id"]}
    for item in items:
        if item.get("can") == "search" and item.get("role") == "search":
            return {"tool": "search", "id": item["id"], "text": query}
    for item in items:
        if item.get("label") == "Sky atlas" and item.get("can") == "tap":
            return {"tool": "tap", "id": item["id"]}
    raise RuntimeError("Unsupported fixture state: " + json.dumps(items))


def poll_provider(query, answer, clarify, store):
    for event in read_events():
        if event.get("type") != "provider":
            continue
        nonce = event.get("nonce")
        if not nonce or nonce in processed:
            continue
        processed.add(nonce)
        decision = plan_decision(event.get("input") or {}, query, answer, clarify, store)
        write_decision(nonce, decision)


def ui_dump(name):
    remote = "/sdcard/handoff_" + name + ".xml"
    deadline = time.time() + 18
    output = ""
    while time.time() < deadline:
        proc = subprocess.run(ADB + ["shell", "uiautomator dump " + shlex.quote(remote)],
                              capture_output=True, timeout=30)
        output = (proc.stdout + proc.stderr).decode("utf-8", "replace")
        if proc.returncode == 0 and ("dumped to" in output or "UI hierchary dumped" in output):
            xml = shell("cat " + shlex.quote(remote), timeout=12)
            if "<hierarchy" in xml:
                (EVIDENCE / (name + ".xml")).write_text(xml, encoding="utf-8")
                return ET.fromstring(xml)
        time.sleep(0.6)
    raise RuntimeError("uiautomator dump failed: " + output[:300])


def screenshot(name):
    png = adb(["exec-out", "screencap", "-p"], timeout=15)
    if not png.startswith(b"\x89PNG"):
        raise RuntimeError("Missing screenshot")
    (EVIDENCE / (name + ".png")).write_bytes(png)


def app_nodes(root, package):
    return [node for node in root.iter("node") if node.attrib.get("package") == package]


def bounds_center(node):
    values = [int(value) for value in re.findall(r"-?\d+", node.attrib.get("bounds", ""))]
    if len(values) != 4:
        raise RuntimeError("Bad bounds: " + node.attrib.get("bounds", ""))
    left, top, right, bottom = values
    if not (0 <= left < right and 0 <= top < bottom):
        raise RuntimeError("Invalid bounds: " + node.attrib.get("bounds", ""))
    return (left + right) // 2, (top + bottom) // 2


def start_fixture(reverse=False):
    shell("am force-stop com.pocketfixture.video")
    shell("am force-stop dev.pocket.demomail")
    shell("logcat -c")
    command = "am start -W -n com.pocketfixture.video/.VideoActivity --ez handoff true"
    if reverse:
        command += " --ez reverse true"
    shell(command, timeout=30)
    wait_foreground([FIXTURE], 15, "Fixture Video handoff activity")
    wait_depth(lambda: "Handoff Browse" in shell("logcat -d -s FixtureVideo:I", timeout=10, check=False),
               8, "Fixture handoff mode did not start; unsupported fixture APK")
    hook("start")
    wait_depth(lambda: (lambda s: s if s.get("live") and s.get("service") else None)(state("live")),
               12, "Pocket Live panel did not start")


def run_to_review(goal, query, answer=None, clarify=False, spoken_answer=False, timeout=75, action="Prepare draft", reorder=False, invalidation=None):
    store = {"label": None}
    hook("request", "--es text " + shlex.quote(goal) + " --ez spoken false")
    deadline = time.time() + timeout
    answered = False
    panel = ""
    while time.time() < deadline:
        poll_provider(query, answer, clarify, store)
        current = state("review")
        panel = current.get("panel", "")
        if invalidation and answered and "Which item do you want now, by name?" in panel:
            if "clarification_answer" in store:
                raise RuntimeError("Stale choice reached planner")
            return current, panel, None
        if {"Review result", action, "Cancel"}.issubset(panel.split(" | ")):
            if current.get("choicePins") != 0:
                raise RuntimeError("Choice badges survived review")
            label = store["choices"][ordinal_index(answer)] if clarify else store.get("label")
            if not label:
                raise RuntimeError("Planner reached review without a selected label")
            if clarify and (not answered or "clarification_answer" in store):
                raise RuntimeError("Ordinal was not handled locally from the original spoken options")
            if "Checking Fixture Video" in panel or "Type a command" not in panel:
                raise RuntimeError("Review still showing the search controls: " + panel)
            if label not in panel:
                raise RuntimeError("Review card missing selected title: " + label + " / " + panel)
            if panel.count(label) != 1:
                raise RuntimeError("Title should appear once on review card: " + panel)
            return current, panel, label
        if clarify and not answered and "Which record should I use" in panel:
            choices = store["choices"]
            rows = " | ".join("Option " + str(i) + ", " + label + " | " + str(i) + " | " + label
                              for i, label in enumerate(choices, 1))
            if rows not in panel:
                raise RuntimeError("Missing numbered options on review question: " + panel)
            if not (EVIDENCE / "choices.png").exists():
                wait_depth(lambda: state("pins").get("choicePins")==2, 4, "Expected two attached choice markers")
                screenshot("choices")
            if invalidation or reorder:
                change = invalidation or "reverse"
                # UI automation can unbind the live accessibility service mid-question.
                shell("logcat -c")
                shell("am broadcast -a com.pocketfixture.video.HANDOFF --es action " + change)
                expected = {"reset": [], "duplicate": choices + [choices[-1]], "reverse": choices[::-1]}[change]
                def changed():
                    events = shell("logcat -d -s FixtureVideo:I")
                    visible = [line.split("Visible result: ", 1)[1] for line in events.splitlines()
                               if "Visible result: " in line]
                    return visible == expected and (bool(expected) or "Handoff Browse" in events)
                wait_depth(changed, 6, "Fixture failed to update visible results")
                wait_depth(lambda: state("pin_reset").get("choicePins")==0, 4, "Stale markers after " + change)
                screenshot("after_" + change)
                if "Which record should I use" not in state(change).get("panel", ""):
                    raise RuntimeError("Question lost before answering")
            hook("request", "--es text " + shlex.quote(answer) + " --ez spoken "
                 + ("true" if spoken_answer else "false"))
            answered = True
            continue
        for bad in ("Couldn\u2019t", "Couldn't", "Task cancelled.", "expired", "Nothing opened", "changed. Stopped."):
            if bad in panel:
                raise RuntimeError("Goal failed before review: " + panel)
        time.sleep(0.25)
    raise RuntimeError("Timed out waiting for review card; panel=" + panel)


def verify_preview(tag, expected):
    root = ui_dump("preview_" + tag)
    nodes = app_nodes(root, "com.pocketharness.live")
    if not nodes:
        raise RuntimeError("Draft preview activity did not expose app nodes")
    texts = [node.attrib.get("text", "") for node in nodes if node.attrib.get("text", "")]
    joined = "\n".join(texts)
    if "Not sent \u00b7 Review before opening" not in joined:
        raise RuntimeError("Draft preview missing review status: " + joined)
    fields = [node for node in nodes if "EditText" in node.attrib.get("class", "")]
    values = [node.attrib.get("text", "") for node in fields]
    if len(values) != 3:
        raise RuntimeError("Expected three draft preview fields, got " + str(values))
    if values[0] not in ("", "Email address") or values[1] != "Result" or values[2] != expected:
        raise RuntimeError("Unexpected draft preview fields: " + str(values))
    if joined.count(expected) != 1:
        raise RuntimeError("Title must appear exactly once in preview: " + joined)
    screenshot("preview_" + tag)
    return fields


def fill_and_open_draft(tag, expected, recipient):
    fields = verify_preview(tag, expected)
    if "dev.pocket.demomail" in focus_line():
        raise RuntimeError("Demo Mail opened before explicit composer request")
    x, y = bounds_center(fields[0])
    shell("input tap %d %d" % (x, y))
    time.sleep(0.5)
    shell("input text " + shlex.quote(recipient))
    time.sleep(0.7)
    filled = ui_dump("filled_" + tag)
    values = [node.attrib.get("text", "") for node in app_nodes(filled, "com.pocketharness.live")
              if "EditText" in node.attrib.get("class", "")]
    if len(values) != 3 or values[0] != recipient or values[1] != "Result" or values[2] != expected:
        raise RuntimeError("Draft preview did not retain recipient/title/body: " + str(values))
    open_buttons = [node for node in app_nodes(filled, "com.pocketharness.live")
                    if node.attrib.get("text", "") == "Open draft" and node.attrib.get("clickable") == "true"]
    if len(open_buttons) != 1:
        raise RuntimeError("Expected one explicit Open draft control")
    x, y = bounds_center(open_buttons[0])
    shell("input tap %d %d" % (x, y))
    wait_composer(tag, 18)
    time.sleep(0.4)
    verify_destination(tag, expected, recipient)


def wait_composer(tag, timeout):
    deadline = time.time() + timeout
    focus = ""
    attempt = 0
    while time.time() < deadline:
        focus = focus_line()
        if "dev.pocket.demomail" in focus and "Compose" in focus:
            return
        if "ResolverActivity" in focus:
            attempt += 1
            root = ui_dump("chooser_" + tag + "_" + str(attempt))
            nodes = list(root.iter("node"))
            texts = [node.attrib.get("text", "") for node in nodes]
            if not any("Demo Mail" in text for text in texts):
                raise RuntimeError("Unsupported chooser state without Demo Mail: " + repr(texts))
            demo = [node for node in nodes if node.attrib.get("text", "") == "Demo Mail"]
            if demo:
                x, y = bounds_center(demo[0])
                shell("input tap %d %d" % (x, y))
                time.sleep(0.6)
                continue
            once = [node for node in nodes if node.attrib.get("text", "") == "Just once"
                    and node.attrib.get("clickable") == "true"]
            if once:
                x, y = bounds_center(once[0])
                shell("input tap %d %d" % (x, y))
                time.sleep(0.6)
                continue
            raise RuntimeError("Unsupported chooser controls: " + repr(texts))
        time.sleep(0.25)
    raise RuntimeError("Expected Demo Mail Compose in foreground, got: " + focus)


def verify_destination(tag, expected, recipient):
    root = ui_dump("destination_" + tag)
    nodes = app_nodes(root, "dev.pocket.demomail")
    if not nodes:
        raise RuntimeError("Destination Compose exposed no app nodes")
    fields = {}
    for node in nodes:
        if "EditText" in node.attrib.get("class", ""):
            fields[node.attrib.get("content-desc", "")] = node.attrib.get("text", "")
    if fields.get("To") != recipient:
        raise RuntimeError("Destination recipient mismatch: " + str(fields))
    if fields.get("Subject") != "Result":
        raise RuntimeError("Destination subject mismatch: " + str(fields))
    if fields.get("Message") != expected:
        raise RuntimeError("Destination message mismatch: " + str(fields))
    texts = [node.attrib.get("text", "") for node in nodes if node.attrib.get("text", "")]
    joined = "\n".join(texts)
    if joined.count(expected) != 1:
        raise RuntimeError("Title must appear exactly once in destination: " + joined)
    if "Offline draft \u00b7 Sending unavailable" not in joined:
        raise RuntimeError("Destination did not show offline unsent state: " + joined)
    for node in nodes:
        text = node.attrib.get("text", "")
        if node.attrib.get("clickable") == "true" and re.search(r"(?i)\bsend\b", text):
            raise RuntimeError("Destination exposed a Send action: " + text)
    if "Compose" not in focus_line() or "dev.pocket.demomail" not in focus_line():
        raise RuntimeError("Destination app is no longer foreground: " + focus_line())
    screenshot("destination_" + tag)


def no_draft_foreground(context):
    focus = focus_line()
    if "DraftActivity" in focus or "dev.pocket.demomail" in focus:
        raise RuntimeError(context + ": unexpected draft/destination foreground: " + focus)
    resumed = shell("dumpsys activity activities | grep -E 'ResumedActivity|topResumedActivity' | head -5", check=False)
    if "DraftActivity" in resumed or "dev.pocket.demomail" in resumed:
        raise RuntimeError(context + ": unexpected resumed activity: " + resumed)


def main():
    for apk in ("build/demo-mail.apk", "build/video-test.apk", "build/VisualHarness.apk"):
        if not Path(apk).is_file():
            raise RuntimeError("Missing " + apk)
    for apk in ("build/demo-mail.apk", "build/video-test.apk", "build/VisualHarness.apk"):
        adb(["install", "--no-incremental", "-r", apk], timeout=90)
    for package in ("com.pocketfixture.video", "dev.pocket.demomail", "com.pocketharness.live"):
        shell("am force-stop " + package, check=False)
        shell("pm clear " + package, timeout=40)
    shell("input keyevent KEYCODE_WAKEUP", check=False)
    shell("wm dismiss-keyguard", check=False)
    hook("setup")
    shell("settings put secure enabled_accessibility_services com.pocketharness.live/com.pocketharness.live.HarnessService")
    shell("settings put secure accessibility_enabled 1")
    wait_service()
    hook("start")
    wait_depth(lambda: (lambda s: s if s.get("live") and s.get("service") else None)(state("boot")),
               12, "Pocket Live panel did not start")
    shell("mkdir -p " + shlex.quote(FILES))
    shell("rm -f " + shlex.quote(FILES) + "/decision-* " + shlex.quote(FILES) + "/fixture-model")
    shell("touch " + shlex.quote(FILES + "/fixture-model"))

    # Run 1: normal candidate order, clarification picks second, spoken prepare draft.
    start_fixture(reverse=False)
    _, panel, first_title = run_to_review(GOAL, QUERY, "the second one", clarify=True, spoken_answer=False)
    if "Nothing will be sent." not in panel:
        raise RuntimeError("Review missing email preview disclosure")
    hook("request", "--es text 'what happens next' --ez spoken true")
    help_state = wait_depth(lambda: (lambda v:v if "Say Prepare draft or cancel" in v.get("panel","") else None)(state("help")),
                            8, "Read-only help did not keep review active")
    if first_title not in help_state["panel"] or "Review result" not in help_state["panel"]:
        raise RuntimeError("Review lost during help")
    wait_foreground([FIXTURE], 5, "Review help must not launch another app")
    screenshot("review_help")
    print("PASS spoken help kept the original title and review active")
    if first_title != "Harbor timetable":
        raise RuntimeError("Normal order second candidate should be Harbor timetable, got " + first_title)
    hook("request", "--es text " + shlex.quote("prepare draft") + " --ez spoken true")
    wait_foreground(["com.pocketharness.live", "DraftActivity"], 18, "local draft preview")
    fill_and_open_draft("run1", first_title, "review@example.test")
    evidence["runs"].append({
        "case": "normal-order-spoken-accept", "goal": GOAL, "mode": "typed goal, spoken review accept",
        "selected_title": first_title, "recipient": "review@example.test",
        "destination_fields": {"To": "review@example.test", "Subject": "Result", "Message": first_title},
        "title_occurrences": 1, "send_control": False, "offline_notice": True,
    })
    print("PASS run1 normal order, clarification, spoken prepare draft, explicit composer open, destination exact once, no send")

    # Run 2: reordered fixture candidates, correction answer, typed prepare draft.
    start_fixture(reverse=True)
    _, panel, second_title = run_to_review(FIXTURE_GOAL, QUERY, "no, actually the second one", clarify=True, spoken_answer=True)
    if second_title != "Harbor forecast":
        raise RuntimeError("Reordered second candidate should be Harbor forecast, got " + second_title)
    if second_title == first_title:
        raise RuntimeError("Reordered candidates did not change selected title")
    hook("request", "--es text " + shlex.quote("prepare draft") + " --ez spoken false")
    wait_foreground(["com.pocketharness.live", "DraftActivity"], 18, "local draft preview")
    fill_and_open_draft("run2", second_title, "handoff2@example.test")
    evidence["runs"].append({
        "case": "reordered-correction-typed-accept", "goal": FIXTURE_GOAL,
        "mode": "typed goal, spoken correction answer, typed review accept",
        "selected_title": second_title, "recipient": "handoff2@example.test",
        "destination_fields": {"To": "handoff2@example.test", "Subject": "Result", "Message": second_title},
        "title_occurrences": 1, "send_control": False, "offline_notice": True,
    })
    print("PASS run2 reordered candidates, correction answer, typed prepare draft, destination exact once, no send")

    # The spoken ordinal belongs to the question, even if the app refreshes.
    start_fixture(reverse=False)
    _, _, title = run_to_review(GOAL, QUERY, "the second one, please", clarify=True, spoken_answer=True, reorder=True)
    if title != "Harbor timetable":
        raise RuntimeError("Ordinal followed the refreshed order")
    hook("request", "--es text cancel")
    wait_depth(lambda: "Task cancelled." in state("order-cancel").get("panel", ""), 10, "Cancel failed")
    evidence["runs"].append({"case":"reordered-after-question","selected_title":title})
    print("PASS original spoken choice survived a reordered screen")

    for change in ("reset", "duplicate"):
        start_fixture()
        _, _, selected = run_to_review(GOAL, QUERY, "the second one", clarify=True, spoken_answer=True,
                                       invalidation=change)
        if selected is not None:
            raise RuntimeError("Stale ordinal accepted after " + change)
        hook("request", "--es text cancel")
        wait_depth(lambda: "Task cancelled." in state(change).get("panel", ""), 10, "Cancel failed")
        no_draft_foreground(change)
        evidence["runs"].append({"case": "stale-choice-" + change, "draft": False})
        print("PASS ambiguous or removed choice asked again after " + change)

    # Run 3: cancel from review card; no draft, app launch or resumed microphone.
    start_fixture(reverse=False)
    _, panel, cancelled_title = run_to_review(GOAL, QUERY, None, clarify=False)
    hook("request", "--es text " + shlex.quote("never mind") + " --ez spoken true")
    observed = wait_depth(lambda: (lambda s: s if ("Task cancelled." in s.get("panel", "")
                                                     and "Prepare draft" not in s.get("panel", "")) else None)(state("cancel")),
                          12, "Cancel did not clear review card")
    time.sleep(0.6)
    final = state("cancel-final")
    if final.get("recording"):
        raise RuntimeError("Microphone stayed active after review cancellation")
    no_draft_foreground("cancel")
    if "com.pocketfixture.video" not in focus_line():
        raise RuntimeError("Cancel left unexpected foreground: " + focus_line())
    evidence["runs"].append({"case": "cancel-review", "goal": GOAL, "selected_title": cancelled_title,
                             "panel_message": "Task cancelled.", "draft_opened": False,
                             "recording": False})
    print("PASS run3 cancel from review card, no draft/composer launch, microphone not active")

    # Run 4: stale result content change; attempted prepare draft must not open a draft.
    start_fixture(reverse=False)
    _, panel, stale_title = run_to_review(GOAL, QUERY, None, clarify=False)
    shell("am broadcast -a com.pocketfixture.video.HANDOFF --es action stale")
    hook("request", "--es text " + shlex.quote("prepare draft") + " --ez spoken true")
    wait_depth(lambda: (lambda s: s if "Prepare draft" not in s.get("panel", "") else None)(state("stale")),
               12, "Stale result review card was not invalidated")
    time.sleep(0.8)
    final = state("stale-final")
    if final.get("recording"):
        raise RuntimeError("Microphone stayed active after stale result")
    no_draft_foreground("stale")
    if "com.pocketfixture.video" not in focus_line():
        raise RuntimeError("Stale result left unexpected foreground: " + focus_line())
    evidence["runs"].append({"case": "stale-result-accept-rejected", "goal": GOAL,
                             "selected_title": stale_title, "draft_opened": False,
                             "panel_after": final.get("panel", "")[:160]})
    print("PASS run4 stale result rejected on accept, no draft/composer launched")

    # Run 5: consent revoked while reviewing; prepare draft rejected, then restore consent.
    start_fixture(reverse=False)
    _, panel, consent_title = run_to_review(GOAL, QUERY, None, clarify=False)
    time.sleep(0.8)
    hook("provider", "--es op consent_off")
    time.sleep(0.5)
    pre = state("consent-pre")
    pre_panel = pre.get("panel", "")
    if "Prepare draft" in pre_panel:
        hook("request", "--es text " + shlex.quote("prepare draft") + " --ez spoken true")
        deadline = time.time() + 12
        consent_state = None
        seen = []
        while time.time() < deadline:
            sample = state("consent")
            panel = sample.get("panel", "")
            if not seen or seen[-1] != panel:
                seen.append(panel)
            if "Prepare draft" not in panel and ("Provider settings changed" in panel or "changed" in panel):
                consent_state = sample
                break
            time.sleep(0.2)
        if consent_state is None:
            raise RuntimeError("Provider consent change did not reject review; panels=" + repr(seen[-6:]))
        consent_message = consent_state.get("panel", "")
    else:
        if "Provider settings changed" not in pre_panel:
            raise RuntimeError("Missing explicit consent cancellation: " + pre_panel)
        consent_message = pre_panel
    hook("provider", "--es op consent_on")
    time.sleep(0.5)
    no_draft_foreground("consent")
    evidence["runs"].append({"case": "consent-change-review-rejected", "goal": GOAL,
                             "selected_title": consent_title, "draft_opened": False,
                             "panel_message": consent_message[:160]})
    print("PASS run5 provider consent change invalidated review, no draft/composer launched")

    # Run 6: unexpected window switch (HOME) while reviewing; old card rejected.
    start_fixture(reverse=False)
    _, panel, window_title = run_to_review(GOAL, QUERY, None, clarify=False)
    shell("input keyevent KEYCODE_HOME")
    wait_depth(lambda: (lambda s: s if ("Prepare draft" not in s.get("panel", "")
                                        and ("Screen changed" in s.get("panel", "") or "Review cancelled" in s.get("panel", ""))) else None)(state("window")),
               12, "Window switch did not invalidate review")
    hook("request", "--es text " + shlex.quote("prepare draft") + " --ez spoken true")
    time.sleep(0.8)
    no_draft_foreground("window")
    if "com.pocketfixture.video" in focus_line():
        raise RuntimeError("HOME did not change the foreground window")
    evidence["runs"].append({"case": "changed-window-review-rejected", "goal": GOAL,
                             "selected_title": window_title, "draft_opened": False,
                             "foreground_after": "launcher/home (not Fixture Video/DraftActivity/Demo Mail)"})
    print("PASS run6 changed window invalidated review, old action rejected, no draft/composer launched")

    # An exact topic tap opens a page with the same title. Navigation alone
    # must not consume the compound task before the review is shown.
    start_fixture(reverse=False)
    exact_goal = "Open Fixture Video to Sky atlas and draft an email about the result"
    _, _, exact_title = run_to_review(exact_goal, "Sky atlas")
    if exact_title != "Sky atlas":
        raise RuntimeError("Exact-title navigation selected the wrong evidence")
    hook("request", "--es text 'cancel'")
    wait_depth(lambda: "Task cancelled." in state("exact-cancel").get("panel", ""),
               12, "Exact-title review did not cancel")
    no_draft_foreground("exact-title")
    evidence["runs"].append({"case": "exact-title-review", "selected_title": exact_title,
                             "draft_opened": False})
    print("PASS run7 exact topic navigation continued to review")

    # The destination is chosen by the original command, never by the planner.
    for destination, action in [("whiteboard", "Create board"), ("checklist", "Create checklist")]:
        start_fixture()
        goal = "In Fixture Video, find Orchard and " + (
            "create a new whiteboard with it" if destination == "whiteboard"
            else "use that result to make a new checklist")
        _, _, label = run_to_review(goal, "Orchard", "the second one", clarify=True, action=action)
        if label != "Orchard schedule":
            raise RuntimeError("Unexpected board source")
        hook("request", "--es text " + shlex.quote(action) + " --ez spoken true")
        wait_foreground(["com.pocketharness.live", "BoardActivity"], 18, destination)
        nodes = app_nodes(ui_dump(destination), "com.pocketharness.live")
        if sum(n.get("text") == label for n in nodes) != 1:
            raise RuntimeError("Expected one note in " + destination)
        listed = any("Item 1, " + label == n.get("content-desc") for n in nodes)
        if listed != (destination == "checklist"):
            raise RuntimeError("Unexpected board type")
        evidence["runs"].append({"case": destination, "selected_title": label, "verified": True})
        print("PASS reviewed transfer to", destination)

    # Withhold a reply from HarnessTransport to force its real 20s timeout.
    # A previous selection must never become the fallback for a failed task.
    start_fixture(reverse=False)
    hook("request", "--es text " + shlex.quote(GOAL) + " --ez spoken false")
    wait_depth(lambda: any(e.get("type") == "provider" and e.get("nonce")
                           and e["nonce"] not in processed for e in read_events()),
               15, "No request received by the offline provider")
    def timed_out():
        panel = state("provider-timeout").get("panel", "")
        if "Prepare draft" in panel:
            raise RuntimeError("Draft review appeared without a provider response")
        no_draft_foreground("provider timeout")
        return "couldn’t verify the next step" in panel
    wait_depth(timed_out, 40, "Missing explicit provider failure", interval=0.8)
    wait_foreground([FIXTURE], 5, "fixture after provider failure")
    evidence["runs"].append({"case": "provider-timeout", "draft_opened": False})
    print("PASS run8 missing provider response stopped safely")

    (EVIDENCE / "summary.json").write_text(json.dumps(evidence, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print("HANDOFF PASS", len(evidence["runs"]), "review cases on disposable PocketLiveQA. Destination proof in", EVIDENCE)


if __name__ == "__main__":
    main()
PY
