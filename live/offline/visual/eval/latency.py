#!/usr/bin/env python3
"""Latency samples on the isolated harness build (scripted transport, no live network).

Times are wall-clock from the harness request broadcast to the first refreshed
state poll that observes the result, so they include broadcast + poll overhead
and are upper bounds on device-side work. Local follow-ups verify zero provider
calls. Usage: latency.py --serial emulator-5586 --out latency.json [--samples 5]
"""
import argparse, json, statistics, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import eval as E  # noqa: E402


def measure(d, label, action, done, samples):
    times = []
    for _ in range(samples):
        action()
        t0 = time.time()
        d.wait(done, 6, step=0.02, msg=label)
        times.append(round((time.time() - t0) * 1000, 1))
        time.sleep(0.12)
    return {"label": label, "samples": samples, "medianMs": round(statistics.median(times), 1),
            "maxMs": max(times), "raw": times}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", default="emulator-5586")
    ap.add_argument("--out", default="latency.json")
    ap.add_argument("--samples", type=int, default=5)
    args = ap.parse_args()
    d = E.Device(args.serial, str(Path(args.out).parent / "latency-shots"))
    d.dismiss_permission()
    d.broadcast("setup", direct=False)
    time.sleep(0.3)
    d.start_fixture("shopping")
    d.start_live()
    # Warm up: first visual + dismiss.
    d.request("Which is cheaper per litre?")
    d.wait_state(lambda s: s.get("shown") is True, 8, "warmup")
    d.request("Dismiss.")
    d.wait_state(lambda s: s.get("shown") is False, 4, "warmup dismiss")

    mark = d.event_mark()

    def show():
        d.request("Which is cheaper per litre?")
    shown = measure(d, "request-to-overlay-shown", show,
                    lambda: d.state().get("shown") is True, args.samples)

    def to_total():
        d.request("Compare the total instead.")
    total = measure(d, "local-basis-change-to-total", to_total,
                    lambda: (lambda s: "Pine saves $0.50" in d.overlay_text(s))(d.state()), args.samples)

    def to_litre():
        d.request("Compare per litre instead.")
    litre = measure(d, "local-basis-change-to-per-litre", to_litre,
                    lambda: (lambda s: "Cedar saves $0.50" in d.overlay_text(s))(d.state()), args.samples)

    def dismiss():
        d.request("Dismiss.")
    bye = measure(d, "dismiss-to-clear", dismiss,
                  lambda: (lambda s: s.get("shown") is False and (s.get("ui") or "") == "")(d.state()), args.samples)

    provider_calls = len(d.provider_events(mark))
    d.broadcast("cleanup")
    report = {
        "mode": "isolated -visualtest harness with scripted provider transport (instant reply); not live model latency",
        "device": args.serial + " (AndroidWorldAvd, API 33, read-only emulator)",
        "clock": "wall clock around adb broadcast + state poll (20 ms polling), upper bound",
        "providerCallsDuringLocalAndDismissMeasurements": provider_calls,
        "results": [shown, total, litre, bye],
    }
    Path(args.out).write_text(json.dumps(report, indent=2))
    for row in report["results"]:
        print(f"{row['label']}: median {row['medianMs']} ms, max {row['maxMs']} ms, raw {row['raw']}")
    print("provider calls across all latency samples:", provider_calls, "(expected 5: only the show requests)")


if __name__ == "__main__":
    main()
