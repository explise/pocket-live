# Pocket Live · English offline edition

Pocket Live is an English voice and keyboard controller for Android 7+ (API 24). It bundles Vosk English speech recognition, a local command grammar and a bounded planner. It handles supported actions and short sequences. It cannot answer arbitrary questions, analyze images or plan unfamiliar workflows.

## Start here

1. Open Pocket Live and type a command or tap the microphone. Only speech needs microphone permission. You can use the home screen without Accessibility. The arrow submits a typed command, the microphone runs your final transcript, and Back cancels listening. Tap × inside a draft to clear it.
2. Try “What's my battery level?”, “Show my alarms”, “Open Wi-Fi settings”, “Open Calendar”, “Pause music”, “Next song” or “Set volume to 40 percent”. Volume controls affect media. Playback commands depend on a compatible player. A response that says a request was sent does not confirm the player acted on it.
3. Quick commands put an editable example into the field. Replace the highlighted time or type a destination or search term. More commands opens a list of examples. You can also use “Open” followed by a launcher app name.
4. “Directions to Central Park” uses a Google Maps link. “Find coffee near me” uses a geo link. “Search YouTube for jazz” opens YouTube results. “Search for the weather” uses Android's web search handler, falling back to a Google search link. These commands pass your query to the app that handles it. Search results and routing may require internet access.
5. Android chooses compatible apps, including its default handlers and chooser. Device manufacturers and installed apps vary. Some actions can open another screen or require a selection. The APK uses no device IDs, manufacturer-specific app packages for launching, or fixed tap coordinates.

## Optional floating controls

1. Tap Float over apps. Enable Pocket Live in Accessibility if prompted, then return and tap Float over apps again. Only use it on screens you trust. Android may restrict Accessibility for sideloaded apps. You can still use the home screen.
2. In another app, use the keyboard icon or waveform. Drag the keyboard icon to reposition the bar. A long press on the waveform opts into up to three voice turns in the same window. Tap × to stop. The square cancels a running command or finishes speech. Tap a short result to edit the previous command. The optional Quick Settings tile toggles the floating bar.
3. Try “What can I tap?”, “Highlight Display”, “Tap it”, “Choose the other one” (two buttons), “Which option is selected?”, “Read this screen” or “What did I just tap?”. Read returns visible accessibility text in the bar. It does not speak it aloud. Control names must be exposed by the app.
4. Try “Scroll down until you find Sound”. Live uses the first accessible scrollable container, stops at a repeated view or after five scrolls and highlights a labeled match. It does not press it.
5. Use “Open Clock then tap Timer” or “Highlight Forest then tap it”. Up to four supported steps are parsed before execution. Exact English launcher names work best. “Type hello” replaces the text in the currently focused, editable, non-password field. Earlier actions cannot be rolled back if a later step fails.

## Direct Clock commands

Submit a standalone command from home or from the bar over an unlocked app. “Set an alarm for 7 AM”, “Wake me up at seven thirty AM”, “Set a weekday alarm for 8 AM”, “Start a twenty minute timer” and “Wake me up in 20 minutes” bypass screen navigation. Durations use timers. Give AM or PM or a two-digit 24-hour time like 18:05. Today and tomorrow only work when the requested time is the next occurrence. Weekdays means Monday through Friday. Unsupported dates and incomplete times require a new command or manual setup.

Android forwards a request to a compatible Clock app. The app can show its own UI. “Sent to Clock” only indicates handoff. Verify important alarms in Clock. The startup dry run builds example requests and checks extras without starting activities.

## Privacy and limitations

The APK requests RECORD_AUDIO and com.android.alarm.permission.SET_ALARM. Accessibility is optional and only needed for the floating bar. There is no INTERNET permission, remote model endpoint, chat client, screen capture service or system speech provider in this build. There is no key in the archive. Upgrading preserves the previous app data, including any encrypted provider settings, which this version does not read. Apps opened or operated by the controller may themselves use the network. Android's keyboard is a separate application.

The English voice model unpacks once into private storage. The optional instrumentation test uses a locally generated synthetic “open clock” recording. It never opens Clock or the microphone. Voice sessions use live audio only while listening. Partial results can preview a target. Actions require a final transcript or a submitted command. English recognition can mishear names and negations. The local checks for negation and sensitive labels are incomplete. Avoid private screens, payments and destructive commands. Never rely on the model to authorize a transaction. A recent control, tap, and answer are kept in memory for up to 90 seconds of inactivity. Changing target windows on a command or closing Live clears references.

## Rebuild and verify

Use JDK 17, Android SDK platform 35 (34 also supported) and Android Build Tools 35.0.0. Set ANDROID_HOME or ANDROID_SDK_ROOT to your SDK directory. A sibling ../toolchain directory with jdk and sdk subfolders is also supported. The shell scripts use Bash, Python 3 and zip. Run these commands from live/. Install curl for the first build. The build downloads the Vosk speech archive and the Vosk and JNA Android libraries to offline/deps, verifies SHA-256 digests, and creates a local debug signing key. Subsequent builds use the cached files. No model binaries are tracked. The optional English classifier is absent in a clean checkout, so the app uses explicit commands and conservative label matching.

    bash build.sh
    bash offline/check.sh
    python3 offline/verify.py

The universal debug APK bundles arm64-v8a, armeabi-v7a, x86 and x86_64. Both 64-bit native libraries are checked for 16 KB load-segment alignment. A fresh build generates a new debug signing key. It cannot update an installation signed with another key. Never distribute a private signing key. This build targets SDK 34 and is intended for sideload testing, not Play Store distribution.

For the optional audio smoke test install libespeak-ng, NumPy and SciPy, run `python3 offline/sample.py`, then rebuild. To run the optional instrumentation smoke test on a disposable unlocked Android test device with adb, install a build from the same checkout first. The test temporarily stops the app process, which can interrupt an active Accessibility connection. Skip this on your everyday device.

    bash offline/device/build-test.sh
    adb install -r PocketHarness.apk
    adb install build/offline-test.apk
    adb shell am instrument -w com.pocketharness.offlinecheck/com.pocketharness.live.OfflineCheck
    adb uninstall com.pocketharness.offlinecheck

## Third-party files

The original Android app is based on https://github.com/explise/pocket-harness at 8de8a81. Runtime licenses and checksums are in offline/NOTICE.txt, offline/Apache-2.0.txt, offline/JNA-LICENSE and offline/pack.py. Vosk model small-en-us-0.15 is distributed by Alpha Cephei at https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip. The Vosk Android 0.3.75 and JNA 5.18.1 Android archives are from Maven Central.
