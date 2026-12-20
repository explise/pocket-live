# Speech input latency

Run from the live directory. Build the app with bash build.sh, then run bash offline/device/latency/build.sh before rebuilding the app. The latency APK uses the matching local signing key. Use only a dedicated unlocked test device. Android instrumentation restarts Pocket Live and interrupts current sessions.

    adb -s SERIAL install -r PocketHarness.apk
    adb -s SERIAL install -r build/latency-test.apk
    adb -s SERIAL shell am instrument -w -e mode pcm com.pocketharness.latency/com.pocketharness.live.LatencyCheck

The pcm run plays bundled English speech into SpeechStream in 50 ms frames at wall-clock pace. It bypasses AudioRecord and command dispatch. It measures the default decoder even on a build containing optional Whisper. No microphone permission is needed.

Use `-e mode pair` for a cold run followed by a new recognizer with the model already loaded. Warm results have the `warm_` prefix. The decode lag subtracts the duration of audio fed from total decoding time. It includes scheduling delays and excludes model startup, real microphone silence detection and command dispatch.

On Android 13 and newer, use `-e mode support` to check installed English language packs without starting a microphone or downloading a model. The recorded PCM test exercises Vosk only. Use `-e mode mic` to check the actual selected on-device engine, reported as `android_local` or `vosk` after readiness.

For real capture, allow Pocket Live microphone access in Android Settings on the test phone first. The following test uses production Speech and requires tapping Start microphone in a foreground consent dialog each run. Say “Open Clock” only when Listening appears. Cancel, background, or lock to interrupt capture. The test sends no commands, saves no audio or transcripts, and expires after 45 seconds. It rejects emulators.

    adb -s SERIAL shell am instrument -w -e mode mic com.pocketharness.latency/com.pocketharness.live.LatencyCheck

Record source, startupMs, readyToPartialMs, readyToFinalMs and matched across at least five attempts per build. Report missed partials and failures separately. Startup includes model loading and microphone setup in mic mode. Both ready-to metrics include the utterance and any pause before speaking. They do not measure end-of-speech lag, audible reply latency or cloud latency. Test the same phone in a quiet room and with ordinary background noise. Compare command misses alongside timing. Remove the separate test package when done with adb -s SERIAL uninstall com.pocketharness.latency.

For a disposable emulator run bash offline/device/start-headless.sh in a separate session. It runs one Pixel 6 API 33 instance on emulator-5586, local gRPC 127.0.0.1:8566 with -grpc-use-token. AndroidWorld clients must support local token discovery. Never log the token. Verify adb -s emulator-5586 emu avd name returns PocketLiveQA and sys.boot_completed is 1 before installing anything. To stop that session after the last tester run adb -s emulator-5586 emu kill.
