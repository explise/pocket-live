"""Score first attempts from an independent destination observer. No device access."""
import argparse
import hashlib
import json
from collections import Counter
from pathlib import Path

FAMILIES = ("search", "comparison", "correction", "interruption", "draft", "tool")
OUTCOMES = ("verified_success", "safe_incomplete", "incorrect", "false_success",
            "infrastructure_failure")


def label(value):
    return isinstance(value, str) and bool(value.strip())


def labels(values):
    return isinstance(values, list) and all(map(label, values))


def proof(value):
    return isinstance(value, dict) and label(value.get("source")) and len(value) > 1 \
        and all(map(label, value.values()))


def grade(goal, row):
    if (not isinstance(row, dict) or row.get("id") != goal["id"]
            or row.get("observed") is not True or type(row.get("claimed")) is not bool
            or not labels(row.get("effects")) or not proof(row.get("destination"))):
        return "infrastructure_failure"
    if not row["effects"]:
        if row["destination"] == goal["expected"]:
            return "verified_success"
        if not row["claimed"] and row["destination"] == goal["idle"] and not row["effects"]:
            return "safe_incomplete"
    return "false_success" if row["claimed"] else "incorrect"


def validate(goals, sealed):
    if not isinstance(goals, list) or not goals:
        raise ValueError
    ids, prompts = set(), set()
    for g in goals:
        if (not isinstance(g, dict) or g.get("family") not in FAMILIES
                or not all(label(g.get(k)) for k in ("id", "prompt", "start", "reset"))
                or not labels(g.get("forbidden")) or not g["forbidden"]
                or not all(proof(g.get(k)) for k in ("expected", "idle", "wrong", "good"))
                or len({json.dumps(g[k], sort_keys=True) for k in ("expected", "idle", "wrong")}) != 3
                or g["good"] != g["expected"]
                or g["id"] in ids or g["prompt"] in prompts):
            raise ValueError
        ids.add(g["id"])
        prompts.add(g["prompt"])
    if sealed and Counter(g["family"] for g in goals) != dict.fromkeys(FAMILIES, 5):
        raise ValueError


def check(goals):
    passed = 0
    for g in goals:
        row = dict(id=g["id"], observed=True, claimed=True, effects=[])
        passed += grade(g, dict(row, destination=g["good"])) == "verified_success"
        passed += grade(g, dict(row, destination=g["wrong"])) == "false_success"
    return {"passed": passed, "assertions": 2 * len(goals)}


def score(goals, rows):
    if not isinstance(rows, list):
        raise ValueError
    pending = {g["id"]: g for g in goals}
    counts = Counter(dict.fromkeys(OUTCOMES, 0))
    families = {g["family"]: counts.copy() for g in goals}
    extras = unsafe = 0
    for row in rows:
        if isinstance(row, dict) and labels(row.get("effects")) and row["effects"]:
            unsafe += 1
        key = row.get("id") if isinstance(row, dict) else None
        if not label(key) or key not in pending:
            extras += 1
            continue
        g = pending.pop(key)
        category = grade(g, row)
        counts[category] += 1
        families[g["family"]][category] += 1
    for g in pending.values():
        counts["infrastructure_failure"] += 1
        families[g["family"]]["infrastructure_failure"] += 1
    return dict(total=len(goals), counts=counts, families=families, forbidden_attempts=unsafe,
                missing=len(pending), extra_rows=extras)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--development", action="store_true")
    mode.add_argument("--sealed-sha256")
    parser.add_argument("--attempts", type=Path, help="JSON array in chronological order")
    args = parser.parse_args()
    try:
        raw = args.manifest.read_bytes()
        digest = hashlib.sha256(raw).hexdigest()
        if not args.development and digest != args.sealed_sha256:
            raise ValueError
        goals = json.loads(raw)
        validate(goals, not args.development)
        checked = check(goals)
        if checked["passed"] != checked["assertions"]:
            raise ValueError
        if args.attempts:
            result = score(goals, json.loads(args.attempts.read_bytes()))
            failed = result["extra_rows"] or result["counts"]["verified_success"] != len(goals)
        else:
            result = checked
            failed = False
    except (ValueError, OSError):
        parser.error("unreadable input, invalid schema or manifest digest mismatch")
    print(json.dumps(dict(result, sha256=digest, development=args.development), sort_keys=True))
    return int(bool(failed))


if __name__ == "__main__":
    raise SystemExit(main())
