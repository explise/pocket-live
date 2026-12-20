# Pocket Live pull request checks

Look for **PR quality** on the latest commit. GitHub can enforce it as a required
status check on `main`. The workflow alone cannot prevent the merge button from
being used. This PR does not change branch protection.

| Result | Meaning | Next step |
| --- | --- | --- |
| Tests failed | Whitespace, reviewer tests or the offline Java suite failed. | Fix the first failing step and push. |
| Blocked | At least one new major or critical issue scored 90 or higher and a second model call confirmed it on a changed line. | Verify the trigger and impact, then fix the defect or clarify the code and add a regression test. |
| Review incomplete | The provider, coverage check or output validation failed. | Inspect the job summary. Retry transient errors. Split oversized or unsupported changes for separate review. |
| Advisory | Lower severity, lower confidence, or disputed on verification. | Consider the suggestion during human review. |

The confidence score is a model estimate. A valid line reference proves the line
changed, not that a finding is correct. Check the surrounding code and reproduce
the issue. A clean review is not a guarantee. There is no PR-text override.
If a run was cancelled or failed before commenting, rely on the new commit's check,
not an older comment.

## Scope and trust

* The offline test job runs on the proposed merge with read-only contents access,
  no model secret and no persisted checkout credentials. The existing suite skips
  PolicyTest when local model weights are absent. It does not build the APK.
* Only ready, same-repository PRs from owners, members and collaborators use
  OpenCode Go. Drafts run tests until marked ready. External PRs run tests only
  and need human review. A green tests-only check does not indicate AI coverage.
* The separate review job loads the reviewer from the base commit. PR #1 pins
  the initial script by Git blob because it introduces the file. Review changes
  to the workflow itself manually. Anyone who can change a same-repository
  workflow is inside the Actions secret trust boundary.
* Changed paths and annotated patches, including removed lines and context,
  go to OpenCode Go. Keep secrets, personal data and private assets out of commits.
  PR descriptions, comments and unrelated repository files are excluded.
* Missing patches (including binary files), an incomplete diff, or over 120,000
  serialized patch characters fail the review. Splitting a binary into a separate
  PR still requires a maintainer decision. Never silently drop a file.
* Push an update to trigger a fresh run. For a stale base, update the branch
  before rerunning. The bot refreshes its own comment and includes the head SHA.

## Before requesting review

Keep changes focused. Describe the user-visible behavior, how it was tested,
and any changes to permissions, data sharing, or rollback behavior. Include a
regression test for fixes. For Android changes check cancellation, lifecycle,
screen changes, accessibility labels and failure paths on a device or emulator.

Run locally from the repository root with Python 3 and a JDK installed.

~~~sh
git diff --check origin/main...HEAD
python3 -B -m unittest discover -s .github/scripts -v
bash live/offline/check.sh
~~~
