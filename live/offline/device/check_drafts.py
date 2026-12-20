"""Run both unsent draft tests on a disposable emulator with Demo Mail and Gmail."""
import argparse
from pathlib import Path
import subprocess
import time
from xml.etree import ElementTree

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        parser.error("An emulator serial is required")
    args.out.mkdir(exist_ok=True, parents=True)

    def shell(*cmd):
        return subprocess.check_output(["adb", "-s", args.serial, "shell", *cmd],
                                       timeout=55, text=True).strip()

    if shell("getprop", "ro.hardware") not in ("ranchu", "goldfish"):
        raise RuntimeError("Emulator only")
    for scenario in ("draftRegression", "draftChoice"):
        shell("am", "force-stop", "dev.pocket.demomail")
        shell("am", "start", "-W", "-n", "com.pocketharness.live/.MainActivity")
        result = shell("am", "instrument", "-w", "-e", "pace", scenario,
                       "com.pocketharness.offlinecheck/com.pocketharness.live.OfflineCheck")
        (args.out / (scenario + ".log")).write_text(result)
        if not all(s in result for s in ("freshDraft=true", "namedEditorRequested=true",
                                         "INSTRUMENTATION_CODE: -1")):
            raise RuntimeError(result)
        for _ in range(25):
            focus = shell("dumpsys window | grep mCurrentFocus")
            if "dev.pocket.demomail/" in focus and ".Compose" in focus:
                break
            time.sleep(0.2)
        else:
            raise AssertionError("Expected Demo Mail, got " + focus)
        shell("uiautomator dump /sdcard/draft77.xml")
        dump = shell("cat /sdcard/draft77.xml")
        root = ElementTree.fromstring(dump)
        fields = [node.get("text") for node in root.iter("node")]
        for wanted in ("sam@example.test", "Whiteboard notes", "Ship the demo Friday",
                       "Offline draft · Sending unavailable"):
            if wanted not in fields:
                raise AssertionError("Incorrect draft field: " + wanted)
        if any(stale in fields for stale in ("Old train", "Old ticket", "Unrelated first note", "jo@example.test")):
            raise AssertionError("Stale data in editor")
        image = subprocess.check_output(["adb", "-s", args.serial, "exec-out", "screencap", "-p"], timeout=20)
        (args.out / (scenario + ".png")).write_bytes(image)
        print("PASS", scenario, flush=True)

if __name__ == "__main__":
    main()
