#!/usr/bin/env python3
"""Read TurnTiming NDJSON on stdin. Each measured transition contributes one sample."""
import json
import math
import statistics
import sys
from collections import Counter

PAIRS = (
    "SUBMIT_OBSERVED", "SPEECH_END_OBSERVED", "START_OBSERVED",
    "OBSERVED_REQUEST", "REQUEST_FIRST_TOKEN", "FIRST_TOKEN_DECISION",
    "OBSERVED_DECISION", "DECISION_ACTION", "ACTION_OBSERVED", "ACTION_VERIFIED",
    "DECISION_VERIFIED",
)
OUTCOMES = ("SUCCESS", "TIMEOUT", "FAILED", "CANCELLED", "UNVERIFIED")


def stats(values):
    ordered = sorted(values)
    return {
        "n": len(ordered),
        "medianMs": statistics.median(ordered) if ordered else None,
        "p95Ms": ordered[math.ceil(.95 * len(ordered)) - 1] if ordered else None,
    }


def summarize(rows):
    samples = {key: [] for key in PAIRS + ("elapsed",)}
    counts = Counter()
    for row in rows:
        counts[row["outcome"]] += 1
        samples["elapsed"].append(row["elapsedNs"] / 1e6)
        events = [e for e in row["events"] if e[0] != "USAGE"]
        for before, after in zip(events, events[1:]):
            key = before[0] + "_" + after[0]
            if key in PAIRS:
                samples[key].append((after[1] - before[1]) / 1e6)
    return {"outcomes": {k: counts[k] for k in OUTCOMES},
            "timings": {k: stats(v) for k, v in samples.items()}}


def report(rows):
    groups = {"input": ("TYPED", "AUDIO"), "mode": ("SCRIPTED", "LIVE", "LOCAL")}
    return {name: summarize(r for r in rows if r[field] == name)
            for field, names in groups.items() for name in names}


if __name__ == "__main__":
    print(json.dumps(report([json.loads(line) for line in sys.stdin if line.strip()]), indent=2))
