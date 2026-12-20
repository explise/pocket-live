"""Host-only checks for case selection, scoring and device preconditions."""
import unittest
import run


class BenchmarkTests(unittest.TestCase):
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
