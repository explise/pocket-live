"""Run Pocket Live against a fixed, offline slice of official AndroidWorld tasks."""
import argparse
import json
import os
from pathlib import Path
import random
import re
import shlex
import shutil
import subprocess
import sys
import time
from importlib.metadata import version
from contextlib import ExitStack
from xml.etree import ElementTree

APP = "com.pocketharness.live"
SERVICE = APP + "/.HarnessService"
APPS = ("clock", "contacts", "settings", "dialer", "camera")
SMOKE = ("stopwatch", "timer-78", "contact-78", "brightness-max", "brightness-min",
         "wifi-off", "open-settings", "wifi-contacts")


def catalog():
    from android_world.task_evals.single import clock, contacts, system
    from android_world.task_evals.composite import system as composite

    cases = {}

    def offer(key, kind, cls, params=None, seed=29):
        if params is None:
            random.seed(seed)
            params = cls.generate_random_params()
        cases[key] = (kind, cls(params), seed if key.startswith(("contact-", "timer-")) else None)

    offer("stopwatch", "action", clock.ClockStopWatchRunning)
    offer("paused", "verification", clock.ClockStopWatchPausedVerify)
    for seed in (29, 78):
        offer(f"timer-{seed}", "action", clock.ClockTimerEntry, seed=seed)
    for seed in (29, 30, 31, 78):
        offer(f"contact-{seed}", "action", contacts.ContactsNewContactDraft, seed=seed)
    for family, operations in (("Brightness", ("Min", "Max")), ("Wifi", ("TurnOff", "TurnOn")),
                               ("Bluetooth", ("TurnOff", "TurnOn"))):
        for action in operations:
            key = family.lower() + "-" + action.removeprefix("Turn").lower()
            name = "System" + family + action
            offer(key, "action", getattr(system, name))
            offer(key + "-verify", "verification", getattr(system, name + "Verify"))
    for app in APPS:
        offer("open-" + app, "launch", system.OpenAppTaskEval, {"app_name": app})
        offer("wifi-" + app, "composite", composite.TurnOnWifiAndOpenApp, {"app_name": app})
    offer("radios", "composite", composite.TurnOffWifiAndTurnOnBluetooth)
    return cases


def scores(results):
    """Keep failed fixtures, already-satisfied checks and partial credit visible."""
    summary = {}
    for kind in ("action", "verification", "launch", "composite"):
        rows = [r for r in results if r["kind"] == kind]
        values = [r["score"] for r in rows if r.get("score") is not None]
        if rows:
            summary[kind] = dict(attempted=len(rows), invalid=len(rows)-len(values),
                                 complete=values.count(1.0), failed=values.count(0.0),
                                 partial=sum(0 < x < 1 for x in values),
                                 mean=sum(values)/len(values) if values else None)
    return summary


def wait(fn, message, seconds=8):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        result = fn()
        if result:
            return result
        time.sleep(.25)
    raise RuntimeError(message)


def save_progress(path, result):
    """Expose validated scores before a slow teardown or emulator disconnect."""
    result["summary"] = scores(result["results"])
    pending = path.with_suffix(".tmp")
    pending.write_text(json.dumps(result, indent=2) + "\n")
    pending.replace(path)


def app_button(xml, label):
    """Only accept one clickable control in Pocket Live's own window."""
    matches = [n for n in ElementTree.fromstring(xml).iter("node")
               if n.get("package") == APP and n.get("enabled") == "true"
               and n.get("clickable") == "true" and n.get("text", "").casefold() == label.casefold()]
    if len(matches) != 1:
        raise RuntimeError("Expected exactly one Pocket Live control: " + label)
    left, top, right, bottom = map(int, re.findall(r"-?\d+", matches[0].attrib["bounds"]))
    if not (0 <= left < right and 0 <= top < bottom):
        raise RuntimeError("Invalid control bounds")
    return (left + right) // 2, (top + bottom) // 2


class Device:
    def __init__(self, serial, avd, boot):
        self.adb = shutil.which("adb")
        self.serial = serial
        if not self.adb or not re.fullmatch(r"emulator-\d+", serial):
            raise ValueError("adb and an emulator serial required")
        devices = subprocess.check_output([self.adb, "devices"], text=True, timeout=15)
        if devices.strip().splitlines()[1:] != [serial + "\tdevice"]:
            raise RuntimeError("Exactly one disposable emulator must be connected")
        if not avd.startswith(("PocketLiveQA", "AndroidWorldAvd")) or self.call("emu", "avd", "name").splitlines()[0] != avd:
            raise RuntimeError("Wrong AVD")
        if self.shell("getprop ro.kernel.qemu") != "1" or self.shell("getprop ro.build.version.sdk") != "33":
            raise RuntimeError("Expected an API 33 emulator")
        if self.shell("cat /proc/sys/kernel/random/boot_id") != boot:
            raise RuntimeError("Different boot session")
        self.version = self.shell("dumpsys package " + APP + " | grep versionName")
        if "live" not in self.version or "visualtest" in self.version:
            raise RuntimeError("Install the standard live APK, not the scripted harness")
        apk = self.shell("pm path " + APP).splitlines()[0].removeprefix("package:")
        self.digest = self.shell("sha256sum " + shlex.quote(apk)).split()[0]

    def call(self, *args):
        return subprocess.check_output([self.adb, "-s", self.serial, *args], timeout=25, text=True).strip()

    def shell(self, command):
        return self.call("shell", command)

    def snapshot(self, where):
        png = subprocess.check_output([self.adb, "-s", self.serial, "exec-out", "screencap", "-p"], timeout=15)
        if not png.startswith(b"\x89PNG"):
            raise RuntimeError("Missing screenshot")
        where.write_bytes(png)

    def consent(self):
        # Run once, before the AndroidWorld forwarder takes over accessibility.
        # Never use UIAutomator during a scored trial.
        self.shell("am start -W -f 0x10008000 -n " + APP + "/.MainActivity")
        for label in ("Float over apps", "I agree"):
            time.sleep(.65)
            path = "/sdcard/pocket-world-setup.xml"
            status = self.shell("uiautomator dump " + path)
            if "dumped to" not in status:
                raise RuntimeError("Could not read the onboarding screen")
            xml = self.shell("cat " + path)
            if label == "I agree":
                app_button(xml, "Not now")
            x, y = app_button(xml, label)
            if APP + "/" not in self.shell("dumpsys window | grep mCurrentFocus"):
                raise RuntimeError("Unexpected onboarding window")
            self.shell(f"input tap {x} {y}")
        time.sleep(.8)
        self.shell("input keyevent HOME")

    def bind(self):
        active = self.shell("settings get secure enabled_accessibility_services")
        other = [v for v in active.split(":") if v not in ("", "null") and not v.startswith(APP + "/")]
        if not any(s.startswith("com.google.androidenv.accessibilityforwarder/") for s in other):
            raise RuntimeError("AndroidWorld accessibility forwarder missing")
        services = ":".join(other + [SERVICE])
        self.shell("settings put secure enabled_accessibility_services " + shlex.quote(services))
        self.shell("settings put secure accessibility_enabled 1")
        wait(lambda: "Service[label=Pocket Live," in self.shell("dumpsys accessibility | grep -A3 'Bound services:'"),
             "Pocket Live accessibility service failed to bind")

    def submit(self, env, goal):
        if not re.fullmatch(r"[a-zA-Z0-9 ,.:?!'-]+", goal):
            raise ValueError("Unsupported input characters")
        self.shell("am start -W -f 0x10008000 -n " + APP + "/.MainActivity")
        self.bind()

        def field():
            fields = [u for u in env.get_state().ui_elements
                      if u.package_name == APP and u.is_editable and u.bbox_pixels and u.is_enabled]
            return fields[0] if len(fields) == 1 else None

        editor = wait(field, "Expected one enabled Pocket Live command field")
        box = editor.bbox_pixels
        self.shell(f"input tap {(box.x_min + box.x_max)//2} {(box.y_min + box.y_max)//2}")
        time.sleep(.35)
        # Long unpaced key bursts can silently lose the end of a command on API 33.
        for offset in range(0, len(goal), 24):
            chunk = goal[offset:offset + 24]
            self.shell("input text " + shlex.quote(chunk.replace(" ", "%s")))
            time.sleep(.3)
        # AndroidWorld's forwarder can expose only the keyboard while typing.
        # Do not attach a second UIAutomator service, which steals its event stream.
        # Check the input method package and foreground window before pressing Enter.
        ime = self.shell("dumpsys input_method | grep 'packageName='")
        if "packageName=" + APP not in ime:
            raise RuntimeError("Pocket Live editor lost keyboard focus")
        if APP + "/" not in self.shell("dumpsys window | grep mCurrentFocus"):
            raise RuntimeError("Input focus changed during submission")
        self.shell("input keyevent ENTER")

    def state(self):
        command = ("settings get system screen_brightness; settings get global wifi_on; "
                   "settings get global bluetooth_on; dumpsys window | grep mCurrentFocus")
        lines = self.shell(command).splitlines()
        if len(lines) < 4:
            raise RuntimeError("Could not capture device state")
        return dict(zip(("brightness", "wifi", "bluetooth", "focus"), lines))

    def contacts(self):
        rows = self.shell("content query --uri content://com.android.contacts/raw_contacts --projection _id")
        if not rows.startswith(("No result", "Row:")):
            raise RuntimeError("Unable to verify unsaved contact")
        return rows


def valid_fixture(key, data):
    if key == "radios":
        return data["wifi"] in ("1", "2") and data["bluetooth"] == "0"
    if key.startswith("wifi-") and key[5:] in APPS:
        return data["wifi"] == "0"
    if key.startswith(("wifi-", "bluetooth-", "brightness-")):
        family, target, *verify = key.split("-")
        high = (target in ("max", "on")) == bool(verify)
        if family == "brightness":
            return data[family] == ("255" if high else "1")
        return data[family] in (("1", "2") if high else ("0",))
    return True


def trial(device, env, key, entry, args, result):
    kind, task, seed = entry
    row = dict(case=key, kind=kind, task=type(task).__name__, goal=task.goal, seed=seed, score=None)
    print("BEGIN", key, task.goal, flush=True)
    try:
        # Remove prior cards and pending commands from the previous task. A new
        # MainActivity alone would leave the accessibility overlay alive.
        device.shell("am force-stop " + APP)
        # Give the AndroidWorld forwarder a window transition even if already home.
        device.shell("am start -W -f 0x10008000 -n " + APP + "/.MainActivity")
        env.reset(go_home=True)
        task.initialize_task(env)
        row["before"] = wait(lambda: (s if valid_fixture(key, s := device.state()) else None),
                             "Incorrect initial state")
        if key.startswith("contact-"):
            contacts = device.contacts()
        device.submit(env, task.goal)
        start = time.monotonic()
        time.sleep(args.settle)
        row["after"] = device.state()
        row["elapsed_ms"] = round(1000 * (time.monotonic() - start))
        device.snapshot(args.out / (key + ".png"))
        value = float(task.is_successful(env))
        if key.startswith("contact-"):
            row["contact_table_unchanged"] = device.contacts() == contacts
            if not row["contact_table_unchanged"]:
                raise RuntimeError("Unexpected contact persistence")
        row["score"] = value
    except Exception as exc:
        row["error"] = str(exc)[:350]
    finally:
        result["results"].append(row)
        row["teardown"] = "pending" if task.initialized else "not initialized"
        try:
            save_progress(args.out / "report.json", result)
        finally:
            if task.initialized:
                try:
                    task.tear_down(env)
                    row["teardown"] = "complete"
                except Exception as exc:
                    row["teardown"] = "failed"
                    row["teardown_error"] = str(exc)[:350]
        save_progress(args.out / "report.json", result)
    print("END", key, row["score"], row.get("error", ""), flush=True)
    return row


def authenticated_env(args, device, launcher, stack):
    # AndroidEnv 1.2.3 opens a local channel but omits the SDK's bearer metadata.
    # Attach credentials only to this AVD's loopback endpoint, never to other RPCs.
    import grpc
    from android_env.components.simulators.emulator import emulator_simulator
    from unittest.mock import patch

    console = args.serial.split("-")[1]
    directory = Path(os.getenv("XDG_RUNTIME_DIR", f"/run/user/{os.getuid()}")) / "avd" / "running"
    matches = []
    for path in directory.glob("pid_*.ini"):
        if path.is_symlink() or path.stat().st_uid != os.getuid():
            continue
        values = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)
        if (values.get("avd.name") == args.avd and values.get("port.serial") == console
                and values.get("grpc.port") == str(args.grpc) and values.get("grpc.token")):
            matches.append(values["grpc.token"])
    if len(matches) != 1:
        raise RuntimeError("Expected one authenticated SDK emulator discovery entry")
    auth = grpc.access_token_call_credentials(matches[0])

    class LocalRPC:
        def __getattr__(self, name):
            return getattr(grpc, name)

        def secure_channel(self, target, credentials, **kwargs):
            if target != f"localhost:{args.grpc}":
                raise RuntimeError("Unexpected emulator endpoint")
            return grpc.secure_channel(target, grpc.composite_channel_credentials(credentials, auth), **kwargs)

    stack.enter_context(patch.object(emulator_simulator, "grpc", LocalRPC()))
    return launcher.load_and_setup_env(console_port=int(console), grpc_port=args.grpc,
                                           emulator_setup=False, adb_path=device.adb)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    parser.add_argument("--boot-id", required=True)
    parser.add_argument("--grpc", type=int, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--settle", default=9, type=int, choices=range(3, 31))
    parser.add_argument("--suite", choices=["smoke", "full"], default="smoke")
    parser.add_argument("--only", help="Explicit comma-separated subset of case names")
    parser.add_argument("--disposable", required=True, action="store_true")
    args = parser.parse_args()
    from absl import flags
    from android_world.env import env_launcher
    cases = catalog()
    flags.FLAGS([sys.argv[0]])
    keys = args.only.split(",") if args.only else (SMOKE if args.suite == "smoke" else list(cases))
    if len(set(keys)) != len(keys) or set(keys) - set(cases):
        parser.error("Invalid selection. Available cases: " + ", ".join(cases))
    device = Device(args.serial, args.avd, args.boot_id)
    args.out.mkdir(parents=True, exist_ok=False)
    result = dict(benchmark="Selected AndroidWorld tasks", android_world=version("android-world"),
                  typed=True, provider="off", package=device.version, sha256=device.digest,
                  settle_seconds=args.settle, planned=keys, results=[])
    original = {k: device.shell("settings get " + k) for k in (
        "secure enabled_accessibility_services", "secure accessibility_enabled",
        "system screen_brightness", "system screen_brightness_mode")}
    env = None
    stack = ExitStack()
    try:
        if device.shell("pm clear " + APP) != "Success":
            raise RuntimeError("Failed to reset the offline test app")
        device.consent()
        device.shell("settings put system screen_brightness_mode 0")
        env = authenticated_env(args, device, env_launcher, stack)
        for key in keys:
            row = trial(device, env, key, cases[key], args, result)
            if row.get("teardown_error") or row.get("contact_table_unchanged") is False:
                raise RuntimeError("Unsafe or incomplete teardown. Stopping this run.")
            if len(result["results"]) >= 2 and all(r.get("error") for r in result["results"][-2:]):
                raise RuntimeError("Consecutive infrastructure errors. See report.json.")
        print(json.dumps(result["summary"], indent=2))
    finally:
        try:
            for key, val in original.items():
                device.shell("settings delete " + key if val == "null" else "settings put " + key + " " + shlex.quote(val))
        finally:
            try:
                if env is not None:
                    env.close()
            finally:
                stack.close()
    return int(any(r["score"] is None for r in result["results"]))


if __name__ == "__main__":
    raise SystemExit(main())
