import json
import os
import tempfile
import unittest
from unittest.mock import patch

import code_review as gate


FILE = {"filename": "example.py", "additions": 2, "deletions": 1,
        "patch": "@@ -2,2 +2,2 @@\n old\n-removed\n+new\n@@ -22,0 +23 @@\n+more"}
FINDING = dict(change=2, severity="major",
               confidence=90, problem="Reproducible issue", fix="Guard the input")


def completion(text, reason="stop"):
    return {"choices": [{"finish_reason": reason, "message": {"content": text}}]}


def response(*findings):
    return completion(json.dumps({"findings": findings}))


class ReviewTest(unittest.TestCase):
    def setUp(self):
        self.patches, self.changes = gate.prepare([FILE], 1)

    def test_line_numbers(self):
        self.assertEqual(set(self.changes.values()), {("example.py", "LEFT", 3),
                                       ("example.py", "RIGHT", 3), ("example.py", "RIGHT", 23)})
        self.assertIn("3|+more", self.patches[0]["patch"])
        self.assertIn("1|-removed", self.patches[0]["patch"])

    def test_fenced_response_and_server_side_locations(self):
        fence = chr(96) * 3
        text = fence + "json\n" + json.dumps({"findings": [FINDING]}) + "\n" + fence
        parsed = gate.validate(completion(text), self.changes)
        self.assertEqual(parsed[0]["path"], "example.py")
        self.assertEqual(parsed[0]["line"], 3)
        with self.assertRaises(gate.Incomplete):
            gate.validate(completion(text + " extra"), self.changes)

    def test_scope(self):
        for invalid in (dict(change=0), dict(change=4), dict(change=True), dict(path="other.py")):
            with self.subTest(invalid=invalid), self.assertRaises(gate.Incomplete):
                gate.validate(response({**FINDING, **invalid}), self.changes)

    def test_incomplete_files(self):
        for files in ([], [dict(FILE, patch=None)], [dict(FILE, additions=5)],
                      [dict(FILE, patch="bad")], [dict(FILE, patch=FILE["patch"] + "x"*gate.LIMIT)]):
            with self.assertRaises(gate.Incomplete):
                gate.prepare(files, 1)

    def test_threshold(self):
        for level, confidence, expected in [("major", 90, 1), ("critical", 100, 1),
                                             ("major", 89, 0), ("minor", 100, 0), ("suggestion", 99, 0)]:
            parsed = gate.validate(response(dict(FINDING, severity=level, confidence=confidence)), self.changes)
            self.assertEqual(int(gate.candidate(parsed[0])), expected)
        self.assertEqual(gate.report(gate.validate(response(), self.changes))[1], 0)
        self.assertFalse(gate.blocks(dict(FINDING, confirmed=False)))

    @patch.object(gate, "infer")
    def test_verification(self, infer):
        for votes, status in [('{"1":true}', 1), ('{"1":false}', 0)]:
            infer.side_effect = [response(FINDING), completion(votes)]
            verdict = gate.report(gate.review(self.patches, self.changes))
            self.assertEqual(verdict[1], status)
            self.assertEqual("disputed" in verdict[0], status == 0)
        for votes in ['{}', '{"1":"false"}', '{"2":true}', '{"1":false,"1":true}']:
            infer.side_effect = [response(FINDING), completion(votes)]
            with self.assertRaises(gate.Incomplete):
                gate.review(self.patches, self.changes)

    @patch.object(gate, "infer", return_value=response(dict(FINDING, severity="minor")))
    def test_no_second_call_for_advice(self, infer):
        self.assertEqual(gate.report(gate.review(self.patches, self.changes))[1], 0)
        infer.assert_called_once()

    def test_invalid_response_never_passes(self):
        for reply in ({}, completion("bad"), completion('{"findings":[]}', "length"),
                      completion('{"findings":[], "findings":[]}'), completion("{}"),
                      response(*[FINDING]*11), response(dict(FINDING, confidence=True)),
                      response(dict(FINDING, severity="low")), response(dict(FINDING, extra="pass")),
                      response(dict(FINDING, fix=" ")), response(dict(FINDING, confidence=101))):
            with self.assertRaises(gate.Incomplete):
                gate.validate(reply, self.changes)

    def test_untrusted_output_is_rendered_as_text(self):
        body, _ = gate.report(gate.validate(response(dict(FINDING, severity="minor", problem="~~~\n@everyone\n![tracking](https://example.org)")), self.changes))
        self.assertNotIn("@everyone", body)
        self.assertEqual(body.count("~~~"), 2)

    @patch.dict(os.environ, HEAD_SHA="head", BASE_SHA="base")
    @patch.object(gate, "github")
    def test_stale_run_cannot_publish(self, api):
        api.side_effect = [[], {"head": {"sha": "different"}, "base": {"sha": "base"}}]
        with self.assertRaises(gate.Incomplete):
            gate.publish(1, "stale")
        self.assertEqual(api.call_count, 2)

    @patch.dict(os.environ, HEAD_SHA="head", BASE_SHA="base")
    @patch.object(gate, "github")
    def test_only_updates_existing_bot_comment_on_later_page(self, api):
        def comment(login):
            return {"user": {"login": login}, "id": 42, "body": gate.MARKER}
        api.side_effect = [[comment("other")]*100, [comment("github-actions[bot]")],
                           {"head": {"sha": "head"}, "base": {"sha": "base"}}, {}]
        gate.publish(1, "hello")
        self.assertEqual(api.call_args.args[:2], ("/issues/comments/42", "PATCH"))

    def test_main_conclusions(self):
        with tempfile.NamedTemporaryFile() as summary, patch.dict(
            os.environ, PR_NUMBER="1", GITHUB_STEP_SUMMARY=summary.name
        ), patch.object(gate, "current", return_value={"changed_files": 1}), patch.object(
            gate, "pages", return_value=[FILE]
        ), patch.object(gate, "publish") as publish, patch.object(gate, "review") as review:
            review.side_effect = [[], [dict(gate.validate(response(FINDING), self.changes)[0], confirmed=True)],
                                  gate.Incomplete("provider down"), []]
            self.assertEqual([gate.main() for _ in range(3)], [0, 1, 2])
            self.assertIn("Review incomplete", publish.call_args.args[1])
            publish.side_effect = gate.Incomplete("stale")
            self.assertEqual(gate.main(), 2)

    def test_error_body_never_logged(self):
        with patch.object(gate.urllib.request, "build_opener") as opener:
            opener.return_value.open.side_effect = gate.urllib.error.HTTPError(
                gate.INFERENCE, 401, "private", {}, None)
            with self.assertRaises(gate.Incomplete) as caught:
                gate.request(gate.INFERENCE, "private")
            self.assertNotIn("private", str(caught.exception))
