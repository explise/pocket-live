"""Local-only contracts for the optional provider benchmark."""
import unittest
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
