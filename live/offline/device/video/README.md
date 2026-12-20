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

Each task stays in a single app. Its context contains at most six recent outcomes. Repeating the same operation on an unchanged screen is blocked. Three failed or unchanged steps, 16 decisions, 90 seconds, cancellation, lock, an unexpected app change or loss of consent can end the run. Image opt-in permits a numbered app image when the screen changes. Screen data can contain personal information. Keep sharing disabled on private screens.
