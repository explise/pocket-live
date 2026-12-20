"""Summarize explicit AndroidWorld report.json files without pooling builds.

Usage:
    python3 live/offline/world/summary.py REPORT.json [REPORT.json ...]
    (from live/: python3 offline/world/summary.py REPORT.json [REPORT.json ...])

Only the standard library is used. The output is one JSON object partitioned
by APK sha256, provider and input mode (typed/spoken). Raw prompts, device IDs,
screenshots and other report details are never copied into the summary; only
aggregate counts, rates and partition keys are emitted. Passing the same report
path more than once counts it once.
"""
import argparse
import json
import math
import os
from pathlib import Path
import sys

REQUIRED_TOP = ("sha256", "provider", "typed", "results")
REQUIRED_ROW = ("case", "kind", "score")


class SummaryError(Exception):
    """A report is missing required data or has an incompatible schema."""


def _text(value):
    return isinstance(value, str) and bool(value.strip())


def _load(path):
    try:
        with open(path, "r", encoding="utf-8") as handle:
            data = json.load(handle)
    except OSError as error:
        raise SummaryError("{}: cannot read report: {}".format(path, error)) from error
    except (ValueError, UnicodeError) as error:
        raise SummaryError("{}: invalid JSON: {}".format(path, error)) from error
    if not isinstance(data, dict):
        raise SummaryError("{}: top-level JSON must be an object".format(path))
    for field in REQUIRED_TOP:
        if field not in data:
            raise SummaryError("{}: missing required field: {}".format(path, field))
    if not _text(data["sha256"]):
        raise SummaryError("{}: sha256 must be a non-empty string".format(path))
    if not _text(data["provider"]):
        raise SummaryError("{}: provider must be a non-empty string".format(path))
    if not isinstance(data["typed"], bool):
        raise SummaryError("{}: typed must be a boolean".format(path))
    results = data["results"]
    if not isinstance(results, list):
        raise SummaryError("{}: results must be a list".format(path))
    planned = data.get("planned")
    if planned is not None:
        if not isinstance(planned, list):
            raise SummaryError("{}: planned must be a list".format(path))
        if any(not _text(case) for case in planned):
            raise SummaryError("{}: planned entries must be non-empty strings".format(path))
        if len(set(planned)) != len(planned):
            raise SummaryError("{}: planned contains duplicate case names".format(path))

    rows = []
    seen_cases = set()
    for index, row in enumerate(results):
        where = "{}: results[{}]".format(path, index)
        if not isinstance(row, dict):
            raise SummaryError("{}: trial must be an object".format(where))
        for field in REQUIRED_ROW:
            if field not in row:
                raise SummaryError("{}: missing required field: {}".format(where, field))
        case = row["case"]
        kind = row["kind"]
        score = row["score"]
        if not _text(case):
            raise SummaryError("{}: case must be a non-empty string".format(where))
        if not _text(kind):
            raise SummaryError("{}: kind must be a non-empty string".format(where))
        if case in seen_cases:
            raise SummaryError("{}: duplicate trial case: {}".format(where, case))
        seen_cases.add(case)
        if score is not None:
            if isinstance(score, bool) or not isinstance(score, (int, float)) or not math.isfinite(score):
                raise SummaryError("{}: score must be null or a finite number".format(where))
            if score < 0 or score > 1:
                raise SummaryError("{}: score must be between 0 and 1".format(where))
            score = float(score)
        rows.append({"case": case, "kind": kind, "score": score})
    if planned is not None:
        extra = sorted(seen_cases - set(planned))
        if extra:
            raise SummaryError("{}: result case not in planned: {}".format(path, extra[0]))
    missing = 0 if planned is None else sum(1 for case in planned if case not in seen_cases)
    return {
        "sha256": data["sha256"].strip().lower(),
        "provider": data["provider"].strip(),
        "input_mode": "typed" if data["typed"] else "spoken",
        "rows": rows,
        "missing": missing,
        "planned": len(planned) if planned is not None else None,
    }


def _unique_reports(paths):
    loaded = []
    seen_paths = set()
    seen_inodes = set()
    for raw in paths:
        path = Path(raw)
        try:
            resolved = path.resolve(strict=True)
            info = os.stat(resolved)
        except OSError as error:
            raise SummaryError("{}: cannot open report: {}".format(raw, error)) from error
        if not resolved.is_file():
            raise SummaryError("{}: not a report file".format(raw))
        key = str(resolved)
        inode = (info.st_dev, info.st_ino)
        if key in seen_paths or inode in seen_inodes:
            continue
        seen_paths.add(key)
        seen_inodes.add(inode)
        loaded.append((str(resolved), _load(resolved)))
    return loaded


def _partition_summary(rows_by_case, missing):
    trials = [row for case_rows in rows_by_case.values() for row in case_rows]
    scores = [row["score"] for row in trials]
    attempted = len(trials)
    invalid = sum(1 for score in scores if score is None)
    complete = sum(1 for score in scores if score == 1.0)
    failed = sum(1 for score in scores if score == 0.0)
    partial = sum(1 for score in scores if score is not None and 0.0 < score < 1.0)
    distinct_tasks = len(rows_by_case)

    first_attempts = [rows_by_case[case][0]["score"] for case in rows_by_case]
    first_complete = sum(1 for score in first_attempts if score == 1.0)
    repeated = [case for case, rows in rows_by_case.items() if len(rows) > 1]
    consistent = sum(1 for case in repeated
                     if all(row["score"] == rows_by_case[case][0]["score"] for row in rows_by_case[case]))
    return {
        "attempted": attempted,
        "invalid": invalid,
        "partial": partial,
        "failed": failed,
        "complete": complete,
        "distinct_tasks": distinct_tasks,
        "missing": missing,
        "first_attempt_complete": first_complete,
        "first_attempt_completion": (first_complete / distinct_tasks) if distinct_tasks else None,
        "repeated_tasks": len(repeated),
        "consistent_repeated_tasks": consistent,
        "repeated_task_consistency": (consistent / len(repeated)) if repeated else None,
    }


def summarize(paths):
    loaded = _unique_reports(paths)
    partitions = {}
    for _resolved, report in loaded:
        key = (report["sha256"], report["provider"], report["input_mode"])
        partition = partitions.get(key)
        if partition is None:
            partition = {"rows_by_case": {}, "missing": 0}
            partitions[key] = partition
        partition["missing"] += report["missing"]
        for row in report["rows"]:
            partition["rows_by_case"].setdefault(row["case"], []).append(row)
    output = []
    for key in sorted(partitions):
        sha256, provider, mode = key
        summary = _partition_summary(partitions[key]["rows_by_case"], partitions[key]["missing"])
        summary.update({"sha256": sha256, "provider": provider, "input_mode": mode})
        output.append(summary)
    return {"schema": 1, "reports": len(loaded), "partitions": output}


def main(argv=None):
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("reports", nargs="+", metavar="REPORT_JSON",
                        help="explicit path(s) to AndroidWorld report.json")
    args = parser.parse_args(argv)
    try:
        result = summarize(args.reports)
    except SummaryError as error:
        parser.exit(2, "summary: error: {}\n".format(error))
    json.dump(result, sys.stdout, indent=2, sort_keys=True)
    sys.stdout.write("\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
