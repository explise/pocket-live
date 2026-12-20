"""Host-only checks for the AndroidWorld report summary CLI."""
import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest

import summary


def report(sha="a" * 64, provider="off", typed=True, results=None, planned=None):
    data = {
        "benchmark": "Selected AndroidWorld tasks",
        "android_world": "0.1.0",
        "typed": typed,
        "provider": provider,
        "package": dict(versionName="0.80.0-live"),
        "sha256": sha,
        "settle_seconds": 9,
        "results": results if results is not None else [],
    }
    if planned is not None:
        data["planned"] = planned
    return data


def trial(case, score, kind="action", goal=None, **extra):
    row = {
        "case": case,
        "kind": kind,
        "task": "FixtureTask",
        "goal": goal or "Synthetic private prompt for " + case,
        "seed": None,
        "score": score,
        "before": {"focus": "device-serial-1234"},
        "after": {"focus": "device-serial-1234"},
        "teardown": "complete",
    }
    row.update(extra)
    return row


class SummaryTests(unittest.TestCase):
    def write(self, directory, name, data):
        path = Path(directory) / name
        path.write_text(json.dumps(data), encoding="utf-8")
        return path

    def test_partitions_do_not_pool_builds_providers_or_modes(self):
        with tempfile.TemporaryDirectory() as tmp:
            a = self.write(tmp, "a.json", report(
                sha="a" * 64, provider="off", typed=True,
                results=[trial("stopwatch", 1)]))
            b = self.write(tmp, "b.json", report(
                sha="b" * 64, provider="off", typed=True,
                results=[trial("stopwatch", 0)]))
            c = self.write(tmp, "c.json", report(
                sha="a" * 64, provider="direct", typed=False,
                results=[trial("timer-29", 0.5, kind="composite")]))
            result = summary.summarize([str(a), str(b), str(c)])
            self.assertEqual(result["reports"], 3)
            self.assertEqual(len(result["partitions"]), 3)
            keys = {(row["sha256"], row["provider"], row["input_mode"])
                    for row in result["partitions"]}
            self.assertEqual(keys, {("a" * 64, "off", "typed"),
                                     ("b" * 64, "off", "typed"),
                                     ("a" * 64, "direct", "spoken")})
            first = [row for row in result["partitions"] if row["sha256"] == "a" * 64][0]
            self.assertEqual(first["attempted"], 1)
            self.assertEqual(first["partial"], 1)

    def test_flaky_task_and_repeated_consistency(self):
        with tempfile.TemporaryDirectory() as tmp:
            one = self.write(tmp, "one.json", report(results=[
                trial("flaky", 1), trial("steady", 1)], planned=["flaky", "steady"]))
            two = self.write(tmp, "two.json", report(results=[
                trial("flaky", 0), trial("steady", 1)], planned=["flaky", "steady"]))
            result = summary.summarize([str(one), str(two)])
            self.assertEqual(result["reports"], 2)
            row = result["partitions"][0]
            self.assertEqual(row["attempted"], 4)
            self.assertEqual(row["distinct_tasks"], 2)
            self.assertEqual(row["complete"], 3)
            self.assertEqual(row["failed"], 1)
            self.assertEqual(row["invalid"], 0)
            self.assertEqual(row["partial"], 0)
            self.assertEqual(row["first_attempt_complete"], 2)
            self.assertEqual(row["first_attempt_completion"], 1.0)
            self.assertEqual(row["repeated_tasks"], 2)
            self.assertEqual(row["consistent_repeated_tasks"], 1)
            self.assertEqual(row["repeated_task_consistency"], 0.5)

    def test_identical_input_path_is_counted_once(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = self.write(tmp, "same.json", report(results=[trial("stopwatch", 1)]))
            once = summary.summarize([str(path)])
            twice = summary.summarize([str(path), str(path)])
            self.assertEqual(once["reports"], 1)
            self.assertEqual(twice["reports"], 1)
            self.assertEqual(once["partitions"], twice["partitions"])
            self.assertEqual(twice["partitions"][0]["attempted"], 1)
            relative = str(Path(tmp) / "." / "same.json")
            self.assertEqual(summary.summarize([str(path), relative])["partitions"],
                             once["partitions"])

    def test_missing_trial_and_invalid_result(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = self.write(tmp, "missing.json", report(
                planned=["present", "bad", "absent"],
                results=[trial("present", 1), trial("bad", None)]))
            result = summary.summarize([str(path)])
            row = result["partitions"][0]
            self.assertEqual(row["attempted"], 2)
            self.assertEqual(row["distinct_tasks"], 2)
            self.assertEqual(row["missing"], 1)
            self.assertEqual(row["complete"], 1)
            self.assertEqual(row["invalid"], 1)
            self.assertEqual(row["failed"], 0)
            self.assertEqual(row["first_attempt_completion"], 0.5)
            self.assertEqual(row["repeated_task_consistency"], None)

    def test_rejects_missing_fields_and_incompatible_schemas(self):
        with tempfile.TemporaryDirectory() as tmp:
            cases = {
                "no_sha": (report(), lambda d: d.pop("sha256")),
                "bad_typed": (report(typed="yes"), None),
                "bad_results": (report(results={}), None),
                "no_row_score": (report(results=[{"case": "a", "kind": "action"}]), None),
                "bad_score": (report(results=[trial("a", "1")]), None),
                "range_score": (report(results=[trial("a", 1.5)]), None),
                "bool_score": (report(results=[trial("a", True)]), None),
                "duplicate_case": (report(results=[trial("a", 1), trial("a", 0)]), None),
                "extra_case": (report(planned=["a"], results=[trial("b", 1)]), None),
                "bad_planned": (report(planned=["a", "a"], results=[trial("a", 1)]), None),
            }
            for name, (data, mutate) in cases.items():
                if mutate:
                    mutate(data)
                path = self.write(tmp, name + ".json", data)
                with self.subTest(name=name):
                    with self.assertRaises(summary.SummaryError) as caught:
                        summary.summarize([str(path)])
                    self.assertIn("json" if name == "broken" else name, str(caught.exception).lower() + " " + name)
                    self.assertTrue(str(caught.exception))
            broken = Path(tmp) / "broken.json"
            broken.write_text("{not json", encoding="utf-8")
            with self.assertRaises(summary.SummaryError):
                summary.summarize([str(broken)])
            with self.assertRaises(summary.SummaryError):
                summary.summarize([str(Path(tmp) / "missing.json")])
            with self.assertRaises(summary.SummaryError):
                summary.summarize([str(tmp)])

    def test_cli_output_has_no_raw_prompts_devices_or_images(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = self.write(tmp, "r.json", report(results=[trial(
                "stopwatch", 1, goal="my private goal", device_id="device-serial-1234",
                screenshot="screenshot-secret.png")]))
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                self.assertEqual(summary.main([str(path)]), 0)
            text = out.getvalue()
            data = json.loads(text)
            self.assertEqual(data["schema"], 1)
            for forbidden in ("private goal", "device-serial-1234", "screenshot-secret",
                              "goal", "before", "after", "stopwatch"):
                self.assertNotIn(forbidden, text)
            with self.assertRaises(SystemExit) as raised, contextlib.redirect_stderr(io.StringIO()):
                summary.main([str(path), str(Path(tmp) / "missing.json")])
            self.assertEqual(raised.exception.code, 2)


if __name__ == "__main__":
    unittest.main()
