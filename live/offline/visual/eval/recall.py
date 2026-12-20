"""Exercise opt-in local recall through the isolated visual harness on one emulator."""
import argparse
import json
from pathlib import Path

from eval import Device, check


def run(d):
    d.start_fixture("trains")
    d.setup_provider()
    d.request("Which trains get in before nine?")
    d.wait_state(lambda s: s.get("choiceActive"), 10, "verified train choices")
    mark = d.event_mark()
    d.request("the second one", spoken=True)
    d.wait_state(lambda s: s.get("selected") == "Express · 08:45", 8, "confirmed selection")
    d.request("remember this selection")
    saved = d.wait_state(lambda s: "Saved for two minutes" in s.get("panel", ""), 6, "remember confirmation")
    check(not saved.get("selected"), "selection should no longer be in the provider context")
    d.screenshot("saved")

    # A different real app, not another page in the fixture.
    d.sh("am start -W -a android.settings.SETTINGS")
    d.wait_state(lambda s: "com.android.settings" in s.get("active", ""), 8, "new app")
    d.request("Show my saved selection")
    d.wait_state(lambda s: "Express · 08:45" in s.get("panel", ""), 6, "local recall")
    d.screenshot("recalled-in-settings")
    d.request("send my saved selection")
    d.wait_state(lambda s: "Say “Show my saved selection”" in s.get("panel", ""), 6, "refusal")
    check("com.android.settings" in d.foreground(), "send command escaped local refusal")
    d.request("Draft an email from my saved selection")
    d.wait_foreground("com.pocketharness.live/.DraftActivity", 8)
    fields = " | ".join(d.ui_texts())
    for wanted in ("Not sent", "Saved selection", "Express · 08:45", "Open draft"):
        check(wanted in fields, "missing local review field " + wanted)
    for other in ("Coastal", "Valley"):
        check(other not in fields, "unselected row in local draft")
    d.screenshot("review")

    d.sh("am start -W -a android.settings.SETTINGS")
    d.wait_state(lambda s: "com.android.settings" in s.get("active", ""), 8, "return to settings")
    d.request("Forget my saved selection")
    d.wait_state(lambda s: "Saved selection cleared" in s.get("panel", ""), 6, "forgotten")
    d.request("Draft an email from my saved selection")
    d.wait_state(lambda s: "Select a row first" in s.get("panel", ""), 6, "no stale recovery")
    check("com.android.settings" in d.foreground(), "stale review opened")
    check(not d.provider_events(mark), "recall made an unexpected provider call")
    return {"status": "PASS", "providerCallsAfterSelection": 0, "draft": "review only",
            "newApp": "com.android.settings", "forgetVerified": True}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--serial", required=True)
    p.add_argument("--out", type=Path, required=True)
    args = p.parse_args()
    d = Device(args.serial, args.out)
    d.prepare_harness()
    try:
        result = run(d)
        print(json.dumps(result))
        (args.out / "recall.json").write_text(json.dumps(result, indent=2) + "\n")
    except Exception:
        d.screenshot("recall-failed")
        raise
    finally:
        d.broadcast("cleanup")


if __name__ == "__main__":
    main()
