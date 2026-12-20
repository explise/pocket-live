"""Typed public UI tests on a fresh PocketLiveQA emulator only. No real account or provider."""
import argparse
import json
from pathlib import Path
import re
import shlex
import subprocess
import time
from xml.etree import ElementTree

APP = "com.pocketharness.live"


class MemoryUI:
    def __init__(self, serial, out):
        self.adb = ["adb", "-s", serial]
        self.out = out
        self.results = []
        out.mkdir(exist_ok=True, parents=True)
        if not serial.startswith("emulator-") or self.run("emu", "avd", "name").splitlines()[0] != "PocketLiveQA":
            raise RuntimeError("This test writes synthetic memories. Use start-headless.sh only.")
        if self.shell("getprop ro.hardware") not in ("ranchu", "goldfish"):
            raise RuntimeError("Emulator required")

    def run(self, *args):
        return subprocess.check_output(self.adb + list(args), timeout=35, text=True).strip()

    def shell(self, cmd):
        return self.run("shell", cmd)

    def screen(self):
        # Secure Memory windows may suppress screenshots. Check the live accessibility
        # labels, without changing flags, and only retain expected synthetic results.
        path = "/sdcard/pocket-qa-memory.xml"
        raw = self.shell(f"uiautomator dump {path} >/dev/null && cat {path} && rm -f {path}")
        return [n.attrib for n in ElementTree.fromstring(raw).iter("node") if n.get("package") == APP]

    def expect(self, *strings):
        for _ in range(3):
            nodes = self.screen()
            labels = {n.get("text") for n in nodes} | {n.get("content-desc") for n in nodes}
            if all(s in labels for s in strings):
                return nodes
            time.sleep(0.3)
        raise AssertionError(f"Expected {strings}, got {sorted(str(x) for x in labels if x)}")

    def tap(self, nodes, label):
        for n in nodes:
            if label.casefold() in (n["text"].casefold(), n["content-desc"].casefold()):
                x, y, xx, yy = map(int, re.findall(r"\d+", n["bounds"]))
                self.shell(f"input tap {(x+xx)//2} {(y+yy)//2}")
                time.sleep(0.25)
                return
        raise AssertionError(f"Control missing: {label}")

    def home(self):
        self.shell(f"am force-stop {APP}; am start -W -n {APP}/.MainActivity")
        return self.expect("Type or speak")

    def submit(self, nodes, command, *expected):
        self.tap(nodes, "Type or speak")
        encoded = shlex.quote(command.replace(" ", "%s"))
        self.shell(f"input text {encoded}; input keyevent 66")
        time.sleep(0.4)
        return self.expect(*expected)

    def passed(self, name, screenshot=False):
        if screenshot:
            image = subprocess.check_output(self.adb + ["exec-out", "screencap", "-p"], timeout=20)
            (self.out / (name + ".png")).write_bytes(image)
        self.results.append(name)
        print("PASS", name, flush=True)
        (self.out / "steps.json").write_text(json.dumps(self.results, indent=2) + "\n")

    def test(self):
        self.shell("input keyevent 224; wm dismiss-keyguard")
        nodes = self.submit(self.home(), "Remember that my project is Atlas", "Remembered project.")
        self.passed("save")
        nodes = self.submit(self.home(), "What is my project?", "project · Atlas")
        self.passed("recall-after-force-stop", True)
        nodes = self.submit(nodes, "Remember that my project is Nova", "Updated project.")
        self.passed("replace")
        nodes = self.submit(nodes, "Show my memories", "Memory", "Nova", "Edit project", "Forget project")
        self.passed("list")
        self.tap(nodes, "Done")
        nodes = self.submit(self.expect("Type or speak"), "Draft an email from memory project",
                            "Not sent · Review before opening", "project", "Nova", "Cancel")
        if any(n["text"] in ("Send", "Atlas") for n in nodes):
            raise AssertionError("Stale value or send action in review")
        self.passed("draft-review", True)
        self.tap(nodes, "Cancel")
        nodes = self.submit(self.home(), "Forget my project", "Forgot project.")
        self.passed("forget")
        nodes = self.submit(self.home(), "Recall project", "I don’t have that saved.")
        self.passed("deletion-persisted")
        nodes = self.submit(nodes, "Remember that my PIN is 9876",
                            "Keep passwords, codes and sensitive details out of memory.")
        self.passed("sensitive-refusal", True)
        nodes = self.submit(nodes, "Show my memories", "0 of 40 saved on this device")
        self.passed("empty-after-refusal")
        self.tap(nodes, "Done")
        nodes = self.submit(self.expect("Type or speak"), "Remember that my project is Atlas", "Remembered project.")
        nodes = self.submit(nodes, "Show my memories", "Edit project", "Atlas")
        self.tap(nodes, "Edit project")
        nodes = self.expect("Atlas")
        self.tap(nodes, "Atlas")
        self.shell("input keyevent KEYCODE_MOVE_END; input keyevent 67 67 67 67 67; input text Orion")
        self.tap(self.expect("Orion"), "Save")
        nodes = self.expect("Orion", "Forget project")
        self.passed("edit-row")
        self.tap(nodes, "Forget project")
        nodes = self.expect("This cannot be undone. Your whiteboards will stay untouched.")
        self.tap(nodes, "Forget")
        self.expect("0 of 40 saved on this device")
        nodes = self.submit(self.home(), "Recall project", "I don’t have that saved.")
        self.passed("delete-row")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    MemoryUI(args.serial, args.out).test()
