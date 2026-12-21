"""Local-only contracts for the optional provider benchmark."""
import json
import unittest
from unittest.mock import patch
import catalog_bench as bench
from catalog_bench import CASES, catalog_input, decision


class CatalogTest(unittest.TestCase):
    def test_all_routes(self):
        self.assertEqual(50, len(set(path[-1] for path in CASES)))
        for path in CASES:
            for index, name in enumerate(path):
                task = dict(items=[dict(id="n2", can="tap", label=name)])
                reply = decision(task, path)
                self.assertEqual(index, reply["plan"]["progress"])
                self.assertEqual("n2", reply["id"])
            task = dict(items=[dict(id="n1", label=path[-1], role="text")])
            self.assertEqual(dict(tool="finish", id="n1"), decision(task, path))

    def test_call_limit_stops_one_trial(self):
        path = CASES[0]
        goal = 'Open Fixture Video and find ' + path[-1]
        task = dict(request=goal, app="Fixture Video", tools=["wait"], history=[], items=[])
        events = "\n".join(json.dumps(dict(nonce="%036d" % n, request=goal, input=task))
                           for n in range(11))
        stats = dict(steps=0, actions=[])
        with patch.object(bench, "adb", return_value=events), patch.object(bench, "hook"), \
                patch.object(bench, "request", return_value='{"tool":"wait"}') as provider:
            self.assertFalse(bench.trial(0, path, True, stats, "synthetic"))
        self.assertEqual(10, provider.call_count)
        self.assertEqual("decision limit", stats["failure"])

    def test_recovery_only_contains_fresh_choices(self):
        raw = dict(app='Fixture Video', request='goal', tools=['tap'], history=[],
                   recovery=dict(reason='private',tap=['n9'],back='private'),
                   items=[dict(id='n1',label='Library',role='text'),
                          dict(id='n2',label='History',role='button',can='tap')])
        hint = catalog_input(raw,'goal')['recovery']
        self.assertEqual(['n2'],hint['tap'])
        self.assertNotIn('back',hint)
        self.assertNotIn('private',str(hint))

    def test_structured_history(self):
        row = dict(kind='OUTCOME',key='attempt1',value='tap changed',source='OBSERVATION',expires=1000)
        task = dict(app='Fixture Video', request='goal', tools=['tap'], items=[], history=[dict(row, extra='omit')])
        self.assertEqual([row], catalog_input(task,'goal')['history'])
        for invalid in [dict(source='USER'),dict(kind='ANSWER'),dict(key='private'),
                        dict(value='tap private'),dict(expires=True)]:
            task['history'] = [dict(row,**invalid)]
            with self.assertRaises(ValueError):
                catalog_input(task,'goal')

    def test_only_catalog_data(self):
        raw = dict(app="Fixture Video", request="goal", items=[], tools=["tap"],
                   history=["tap Kitchen → screen changed", "other user data"],
                   plan=dict(stages=["browse"], progress=0, extra="other user data"),
                   previousRoute=["tap", "other user data"], key="other user data")
        clean = catalog_input(raw, "goal")
        self.assertNotIn("other user data", repr(clean))
        self.assertEqual(raw["history"][0], clean["history"][0])
        self.assertEqual(dict(stages=["browse"], progress=0), clean["plan"])
        raw["plan"]["progress"] = True
        self.assertNotIn("plan", catalog_input(raw, "goal"))
        raw["items"] = [dict(id="n1", label="unknown", role="text")]
        with self.assertRaises(ValueError):
            catalog_input(raw, "goal")


if __name__ == "__main__":
    unittest.main()
