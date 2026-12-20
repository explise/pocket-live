# Cross-screen task replay

Run on a disposable PocketLiveQA emulator with no user accounts. The test build exposes a broadcast receiver and uses a scripted provider. Never distribute the harness APK or install it on a personal phone.

From the live directory, start the emulator with `bash offline/device/start-headless.sh`. With the SDK and JDK configured, run the following in another terminal.

```sh
bash build.sh
python3 offline/visual/eval/build_harness.py --video-fixture
bash offline/device/video/build.sh
bash offline/device/video/replay.sh
```

The first goal must search, skip a sponsored result and a subscription control, open a mock video and start playback. The second goal uses a decoded voice transcript to navigate from Browse through Library to History. The tests check the destination app and the assistant’s own reported result. No microphone, network account or provider credential is needed.

The production assistant uses the installed YouTube app for playback and resolves named apps locally for navigation. It can use screen labels with the configured provider when the user opts in. Only the first decision can include an optional app image. With screen sharing off, it chooses matching video cards and direct navigation targets locally. It stops after six decisions, 45 seconds, an app switch during execution or a failed safety check.
