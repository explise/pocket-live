# Pocket Live 0.80 · Android guide

[Overview](../README.md) · [Everyday tasks](EVERYDAY.md) · [Build](#rebuild-and-verify) · [Privacy](#cloud-tools-and-privacy) · [Release checks](RELEASE.md)

Pocket Live accepts English speech and text on Android 7+ (com.pocketharness.live). Basic commands run locally. Optional cloud tools can explain accessible screen text, compare items and help edit a whiteboard or draft.

## Start here

1. Open Pocket Live and type a command or tap the microphone. Only speech needs microphone permission. You can use the home screen without Accessibility. The arrow submits a typed command, the microphone runs your final transcript, and Back cancels listening. Tap × inside a draft to clear it.
2. Try “What's my battery level?”, “Show my alarms”, “Open Wi-Fi settings”, “Open Calendar”, “Pause music”, “Next song” or “Set volume to 40 percent”. Volume controls affect media. Playback commands depend on a compatible player. A response that says a request was sent does not confirm the player acted on it.
3. Quick commands put an editable example into the field. Replace the highlighted time or type a destination or search term. More commands opens a list of examples. You can also use “Open” followed by a launcher app name.
4. “Directions to Central Park” uses a Google Maps link. “Find coffee near me” uses a geo link. “Search YouTube for jazz” opens YouTube results. “Search for the weather” uses Android's web search handler, falling back to a Google search link. These commands pass your query to the app that handles it. Search results and routing may require internet access.
5. Android chooses compatible apps, including its default handlers and chooser. Device manufacturers and installed apps vary. Some actions can open another screen or require a selection. The APK uses no device IDs, manufacturer-specific app packages for launching, or fixed tap coordinates.

## Speech input

On Android 13 and later, the 0.80 voice preview checks for an installed English language pack using Android’s on-device recognizer. Home screen and floating bar commands prefer the matching phone locale, then US English or another installed English pack. The listening label shows the selected language. If no compatible local service is available before speech starts, the app uses bundled Vosk. It never invokes the general network speech recognizer.

The app keeps Vosk for continuous board dictation, playback controls and draft review. A spoken command can still go to a configured cloud provider as text when cloud assistance is enabled.

## Whiteboards and drafts

Start with “Open a whiteboard” or “Start a new whiteboard called Movie Night.” Speak one thought at a time. “Change the last note to meet at seven” replaces the previous line. “Save the board” finishes the session. Use “Show my Movie Night board” to reopen it.

To reuse your notes, say “Draft an email from note one” or “Draft an email from my latest whiteboard.” Check the draft and choose a mail app. The recipient and final send stay under your control.

### Draft an email about a search result

This preview uses the floating bar, a configured provider and screen text access. Try “In Calendar, find Team picnic and draft an email about it” with a public test event. Support depends on whether the source app exposes accessible search and result text.

Answer a clarification if prompted. Check the result on the review card. **Prepare draft** copies just that title into a local preview with an empty recipient. If the source changes, repeat the search. Enter a recipient, check the body and choose **Open draft** to continue in a mail app. You control sending there.

To keep a result on the phone, try “In Calendar, find Team picnic and put it on a new whiteboard” or “In Calendar, find Team picnic and put it on a new checklist.” Choose the matching **Create board** or **Create checklist** action by voice or touch. Each starts a new document with the approved title. Existing notes stay separate.

When two plausible results appear, the planner can ask a numbered question. You can say “the second one” or answer in your own words. Pocket Live checks the source again before continuing. The planner can revise its next step, and the floating bar can show the current stage. During a floating session it can reuse a recent route in the same app for up to three minutes. The route contains tool names only.

The [offline handoff replay](offline/device/video/README.md#reviewed-email-handoff) uses a test catalog and Demo Mail. Real Calendar and mail clients need separate verification.

## Optional floating controls

1. Tap Float over apps and review the disclosure. Choose I agree to continue. Enable Pocket Live in Accessibility if prompted, then return and tap Float over apps again. Only use it on screens you trust. Android may restrict Accessibility for sideloaded apps. You can still use the home screen.
2. In another app, use the keyboard icon or waveform. Drag the keyboard icon to reposition the bar. A long press on the waveform opts into up to three voice turns in the same window. Tap × to stop. The square cancels a running command or finishes speech. Tap a short result to edit the previous command. The optional Quick Settings tile toggles the floating bar.
3. Try “What can I tap?”, “Highlight Display”, “Tap it”, “Choose the other one” (two buttons), “Which option is selected?”, “Read this screen” or “What did I just tap?”. Read returns visible accessibility text in the bar. It does not speak it aloud. Control names must be exposed by the app.
4. Try “Scroll down until you find Sound”. Live uses the first accessible scrollable container, stops at a repeated view or after five scrolls and highlights a labeled match. It does not press it.
5. Use “Open Clock then tap Timer” or “Highlight Forest then tap it”. Up to four supported steps are parsed before execution. Exact English launcher names work best. “Type hello” replaces the text in the currently focused, editable, non-password field. Earlier actions cannot be rolled back if a later step fails.

## Direct Clock commands

Submit a standalone command from home or from the bar over an unlocked app. “Set an alarm for 7 AM”, “Wake me up at seven thirty AM”, “Set a weekday alarm for 8 AM”, “Start a twenty minute timer” and “Wake me up in 20 minutes” bypass screen navigation. Durations use timers. Give AM or PM or a two-digit 24-hour time like 18:05. Today and tomorrow only work when the requested time is the next occurrence. Weekdays means Monday through Friday. In the floating bar, an ambiguous alarm time can prompt a follow-up. Answer within one minute to keep the schedule. Unsupported dates require a new command or manual setup.

Android forwards a request to a compatible Clock app. The app can show its own UI. “Sent to Clock” only indicates handoff. Verify important alarms in Clock. The startup dry run builds example requests and checks extras without starting activities.

## Memory and follow-ups

- For a quick follow-up, ask “Name a planet with rings” and then “Tell me more”. Pocket Live can include the last three cloud exchanges in later requests to the same provider in the same window. Each expires after three minutes. Screen-based replies are reused only with matching screen content and sharing enabled. Say “Clear conversation” or close the floating bar to erase this temporary history. Saved facts stay in Memory.

- Tap the floating mic once to start a hands-free conversation. Wait for “Listening” before each turn. Say “Stop listening” or tap the listening mic to end it. The session times out after 90 seconds without a completed utterance. Locking the phone or losing microphone access stops it. A long press still limits the session to three turns.
- When Pocket Live opens a supported app for you, recent chat can follow you into the verified destination. Screen-based replies stay with their original screen. Switching apps manually can pause listening.
- After confirming a visual choice, say “Remember this selection” within 30 seconds. You have two minutes to ask “What's my saved choice?” or “Draft an email from my saved selection”. Say “Forget my saved selection” to clear it sooner.
- For a fact that should survive a restart, try “Remember that my project is Atlas”, “What is my project?” and “Update memory project to Nova”. Say “Draft an email from memory project” to review an unsent draft. Open **Memory** on the home screen to review or delete entries.
- Saved facts use an encrypted file backed by Android Keystore. On upgrade, the app removes old preferences after verifying migration. If migration fails, the old data stays available for retry. Avoid storing secrets. A draft you open in another app can share its contents with that app.

## Translate a selected message

Configure a cloud provider and enable screen text in DeepSeek settings. Select one visible message in the chat app, then say **“Translate this message”** in the floating bar. The translation request shares the selected text with your provider. Avoid private messages. Some apps hide the selection from Android accessibility, and Pocket Live skips sensitive screens.

Choose a suggested reply by voice (“second one”) or touch. Check the English meaning and the outgoing translation. Say **“Other replies”** to go back or **“Insert draft”** to append it to the existing message. Pocket Live rechecks the conversation and draft before insertion. If it cannot identify a supported message field, use **Copy draft**. You decide when to send.

## Cloud tools and privacy

To try cloud assistance, configure your own provider and API key in DeepSeek settings. Provider requests can include your commands. Enable screen text only when you want to send accessible screen content to the provider. Test with a sample list such as “Oats 750 ml ₹90” and “Soy 1 L ₹129” and ask “Which gives me more for my money?” Check quantities and times yourself, especially multipacks and time ranges.

Open **Privacy & access** to revoke accessibility, disable screen sharing for both providers or go offline. Going offline keeps saved keys. Select the provider in DeepSeek settings and tap **Remove saved key** to delete its key. Older credentials without a provider binding require re-entry. A key from one service cannot authenticate to the other.

The app waits for a complete streamed response before validating or executing a plan. To check a live provider after running the JVM suite, use `python3 offline/device/check_provider.py --live go` with OPENCODE_API_KEY or `--live direct` with DEEPSEEK_API_KEY. This optional check consumes one request. It sends the public planner prompt and one synthetic Settings goal, validates the plan using the Android stream reader on the host JVM and prints timing. It does not exercise Android networking or execute the action.

The local “go offline” command has limited wording support. Avoid sensitive screens, payments and destructive commands. Accessibility can read screen content and act on controls. Check which field is focused before dictating text.

## Release status

This is a development build. See [release signing and checks](RELEASE.md) for a sideloadable APK. The [AndroidWorld runner](offline/world/README.md) checks typed goals on a disposable emulator. It does not measure microphone accuracy or conversation latency. Use the [latency fixture](offline/device/latency/README.md) for speech timing. Before release, verify live provider authentication, recovery from failed actions, microphone behavior on physical devices and the release signing process.

## Rebuild and verify

On Linux, install JDK 17, Android SDK platform 35 and Build Tools 35.0.0. Set ANDROID_HOME to the SDK directory and put the JDK tools on PATH. Install Bash, curl, zip, Python 3, NumPy, SciPy and libespeak-ng.so.1 (Debian package libespeak-ng1). From the repository root run

    cd live
    bash build.sh
    python3 offline/verify.py
    bash offline/check.sh
    bash offline/device/build-test.sh
    bash offline/fixture/build.sh

The first build downloads checksum-verified public Vosk English speech files and Android libraries including ONNX Runtime into offline/deps. It synthesizes audio cues locally and packages `live/PocketHarness.apk` with a local debug key. Use a clean checkout and keep this key private. An APK signed with a different key cannot update an existing installation.

The seven tool prompts ship as text. Model weights, training data and optional test datasets are excluded. The public build lacks the private parser, learned planning and reply assets and optional Whisper preview. Some workflows require these assets. Without steps.bin, the app uses deterministic checks for labeled screen steps and switches. The JVM suite always exercises this fallback and tests the optional classifier when present.

The last two commands compile test APKs. Run device and visual evaluations only on a disposable emulator with synthetic data. The scripts can change device state and interrupt accessibility sessions.

## Third-party files

Pocket Live builds on [the original Android app at 8de8a81](https://github.com/explise/pocket-live/tree/8de8a81). Runtime licenses and checksums are in offline/NOTICE.txt, offline/Apache-2.0.txt, offline/JNA-LICENSE and offline/pack.py. Vosk model small-en-us-0.15 is distributed by Alpha Cephei at https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip. The Vosk Android 0.3.75 and JNA 5.18.1 Android archives are from Maven Central.
