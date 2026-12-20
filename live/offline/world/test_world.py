"""Host-only checks for case selection, scoring and device preconditions."""
import json
from pathlib import Path
import shlex
import tempfile
import unittest
from unittest.mock import Mock, patch
import run


class BenchmarkTests(unittest.TestCase):
    def test_paced_input_roundtrips_at_chunk_boundaries(self):
        goal = "A" * 23 + "  David's phone: 212-555-0123. Do NOT hit save."
        editor = Mock(package_name=run.APP, is_editable=True, is_enabled=True)
        editor.bbox_pixels = Mock(x_min=0, x_max=20, y_min=0, y_max=20)
        env = Mock()
        env.get_state.return_value.ui_elements = [editor]
        device = Mock(spec=run.Device)
        device.shell.return_value = "packageName=" + run.APP + "/.MainActivity"
        with patch("run.time.sleep"):
            run.Device.submit(device, env, goal)
        commands = [call.args[0] for call in device.shell.call_args_list]
        chunks = [shlex.split(c)[2].replace("%s", " ") for c in commands
                  if c.startswith("input text ")]
        self.assertTrue(all(len(chunk) <= 24 for chunk in chunks))
        self.assertEqual("".join(chunks), goal)
        self.assertEqual(commands[-1], "input keyevent ENTER")

    def test_onboarding_requires_one_enabled_app_control(self):
        item = ('<node package="com.pocketharness.live" enabled="true" clickable="true" '
                'text="I AGREE" bounds="[10,30][90,80]"/>')
        self.assertEqual(run.app_button(item, "I agree"), (50, 55))
        for invalid in (item.replace("com.pocketharness.live", "other.app"),
                        item.replace('enabled="true"', 'enabled="false"'),
                        "<hierarchy>" + item + item + "</hierarchy>"):
            with self.assertRaises(RuntimeError):
                run.app_button(invalid, "I agree")

    def test_saved_score_survives_incomplete_teardown(self):
        row = dict(kind="composite", score=.5, teardown="pending")
        result = {"results": [row]}
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "report.json"
            run.save_progress(path, result)
            saved = json.loads(path.read_text())
            self.assertEqual(saved["summary"]["composite"]["partial"], 1)
            self.assertEqual(saved["results"][0]["teardown"], "pending")
            row["teardown"] = "complete"
            run.save_progress(path, result)
            self.assertEqual(json.loads(path.read_text())["results"], [row])
            self.assertFalse(path.with_suffix(".tmp").exists())

    def test_categories(self):
        cases = run.catalog()
        self.assertEqual(len(cases), 31)
        for names, expected in ((cases, (13, 7, 5, 6)), (run.SMOKE, (6, 0, 1, 1))):
            kinds = [cases[k][0] for k in names]
            self.assertEqual(tuple(kinds.count(k) for k in
                                   ("action", "verification", "launch", "composite")), expected)
        self.assertNotEqual(cases["timer-29"][1].goal, cases["timer-78"][1].goal)
        self.assertNotEqual(cases["contact-29"][1].goal, cases["contact-78"][1].goal)

    def test_gates(self):
        state = {"wifi":"0", "brightness":"255", "bluetooth":"1"}
        for case in ("wifi-on", "wifi-off-verify", "wifi-contacts", "brightness-min",
                     "brightness-max-verify", "bluetooth-off"):
            self.assertTrue(run.valid_fixture(case, state))
        for case in ("wifi-off", "wifi-on-verify", "brightness-max", "brightness-min-verify",
                     "bluetooth-on", "radios"):
            self.assertFalse(run.valid_fixture(case, state))
        self.assertTrue(run.valid_fixture("radios", dict(state, wifi="1", bluetooth="0")))

    def test_partial_and_invalid(self):
        groups = run.scores([{"kind":"composite", "score":0.5}, {"kind":"launch", "score":1},
                             {"kind":"action", "score":None}, {"kind":"action", "score":0}])
        self.assertEqual(groups["action"]["invalid"], 1)
        self.assertEqual(groups["action"]["failed"], 1)
        self.assertEqual(groups["composite"]["complete"], 0)
        self.assertEqual(groups["composite"]["partial"], 1)
        self.assertEqual(groups["launch"]["complete"], 1)


if __name__ == "__main__":
    unittest.main()
