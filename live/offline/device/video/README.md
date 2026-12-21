# Cross-screen task replay

Run on a disposable PocketLiveQA emulator with no user accounts. The test build exposes a broadcast receiver and uses a scripted provider. Never distribute the harness APK or install it on a personal phone.

From the live directory, start the emulator with `bash offline/device/start-headless.sh`. With the SDK and JDK configured, run the following in another terminal.

```sh
bash build.sh
python3 offline/visual/eval/build_harness.py --video-fixture
bash offline/device/video/build.sh
bash offline/device/video/replay.sh
```

The playback goal must skip the sponsored result and subscription control, search, choose a video and verify playback. The second goal uses a decoded voice transcript to navigate from Browse through Library to History. The third deliberately enters an empty section, backs out, opens Sky atlas, searches for Aurora and reports the visible result. The script checks both fixture events and the assistant's panel. The default provider is scripted.

## Catalog benchmark

After the playback replay, run these from the live directory on the same disposable emulator.

```sh
python3 -B offline/device/video/test_catalog.py
python3 -B offline/device/video/catalog_bench.py
```

The directory contains 50 synthetic titles across five categories and ten shelves. Each run starts at the directory, with shuffled buttons. The scripted planner knows the route. A pass requires the expected panel text, the fixture in the foreground, and a matching final destination event from the fixture. The JSON lines in `build/catalog-oracle.jsonl` measure execution including emulator and test overhead. Preserve results before rebuilding.

With approval to spend OpenCode Go allowance, add `--live` to use Flash Fast for decisions. The host sends only reconstructed synthetic text and the action prompt. The live planner receives the goal and current screen without the answer path. Each case stops after ten model calls. HTTP errors stop the run. Resume at the first unattempted case with `--start N` to preserve the order, shuffle seeds and earlier results. Resumed reports include `-from-N` in their name. Provider timings measure the whole response in milliseconds. Use `--limit 1` for a smoke test. Results go to `build/catalog-live.jsonl`. Neither mode covers third-party apps, speech recognition or the Android network transport.

## Optional live test

Run `python3 offline/device/video/live_model.py` immediately after a successful replay on the disposable emulator. This uses the host's OPENCODE_API_KEY and allowance. Only allowlisted synthetic fixture labels and goals are reconstructed into text requests. No real phone screens or API key are transferred to the emulator. The host passes replies to the test transport, and the Android app checks and executes the resulting tool calls. This tests model selection and Android execution together. It does not test the Android HTTP stack, screenshots or microphone.

## Scope

With provider screen sharing enabled, the controller can inspect the requested app, choose labeled navigation targets, type a literal search phrase into an empty recognized search field, scroll in supported directions, go back after an observed navigation step, wait, stop, or report a visible result. The app verifies playback separately. Local shortcuts and the older offline selection path still work without cloud access.

Browsing stays in one named app. A reviewed draft can hand a single result title to a mail composer. Its context contains at most six recent outcomes. Repeating the same operation on an unchanged screen is blocked. Three failed or unchanged steps, 16 decisions, 90 seconds, cancellation, lock, an unexpected app change or loss of consent can end the run. Image opt-in permits a numbered app image when the screen changes. Screen data can contain personal information. Keep sharing disabled on private screens.

## Clarifications

After the scripted replay run `bash offline/device/video/clarify.sh` on the same disposable emulator. It checks that the agent pauses for a forecast choice, keeps a mock private code out of provider input, uses a decoded voice answer to finish the original request, and stops on cancellation or a switch to another app. The script uses synthetic text and decoded transcripts. It does not turn on a real microphone.

On a phone with provider screen sharing enabled, a task can ask up to three distinct questions. Each answer has its own 90-second timeout while the task clock is paused. A spoken request can use local speech output and one microphone follow-up if available. Typed replies work from the floating bar. Answers are sent to the configured provider as task context and can refine a search. They cannot authorize sensitive actions or change the target app.

## Reviewed email handoff

On an empty PocketLiveQA emulator, build the video fixture and harness as above. This test reinstalls the test apps and clears their data. Run it separately from the other replays.

```sh
bash offline/mail/build.sh
bash offline/device/video/handoff.sh
```

Check `build/handoff-evidence/summary.json` and the two destination XML files before rebuilding. The script checks the recipient, subject, exact body, one title occurrence and an offline composer without a Send action. It also tests cancellation, changed content, revoked consent, a window switch, exact-title navigation and a withheld provider response. The replay also checks that numbered options match the visible result order and that a reviewed title appears exactly once in a new board or checklist. The last case intentionally waits for the simulated transport to time out.

A scripted planner asks the question and interprets the ordinal. Spoken turns use injected transcripts. The replay measures Android execution and handoff, leaving speech recognition, real planner decisions and third-party mail behavior unverified.

## Questions and interrupted searches

After replay.sh on the same disposable PocketLiveQA device, run these tests in order.

```sh
bash offline/device/video/clarify.sh
bash offline/device/video/context.sh
bash offline/device/video/hands-free.sh
bash offline/device/video/session.sh
bash offline/device/video/pause.sh
```

The hands-free check exercises recorder state with simulated recognition results. The session check creates and closes the live bar while the service remains bound. The pause check temporarily disables the test service, force-stops the package, verifies a different process starts and explicitly resumes the search. It expects one successful resume and rejects a second attempt.

Say or type “Pause task” while answering the first clarification for an eligible public search. Use “Resume task” in the same app within ten minutes or “Delete paused task” to discard it. The record contains the public category, package, provider scope and issue time. It excludes conversation text, answers, screen captures and approvals. Resuming consumes the record before planning. Changing provider or app invalidates it.

To exercise reviewed transfers separately, build the demo mail destination with `bash offline/mail/build.sh` and run `bash offline/device/video/handoff.sh`. This test resets the disposable fixture apps. Its evidence stays under `build/handoff-evidence`.
