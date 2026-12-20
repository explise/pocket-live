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

Check `build/handoff-evidence/summary.json` and the two destination XML files before rebuilding. The script checks the recipient, subject, exact body, one title occurrence and an offline composer without a Send action. It also tests cancellation, changed content, revoked consent, a window switch, exact-title navigation and a withheld provider response. The last case intentionally waits for the simulated transport to time out.

A scripted planner asks the question and interprets the ordinal. Spoken turns use injected transcripts. The replay measures Android execution and handoff, leaving speech recognition, real planner decisions and third-party mail behavior unverified.
