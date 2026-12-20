# Pocket Live

**An Android assistant you can talk to while you work.**

Ask Pocket Live to highlight a control, turn a spoken idea into a checklist, or carry a choice from one app into an email draft. It understands English voice and text. Everyday commands and speech recognition run on your phone.

[Get started](live/README.md#start-here) · [Build for Android](#build-for-android) · [Privacy](#what-stays-on-your-phone) · [Testing](#testing)

## Try a conversation

| Say | What happens |
| --- | --- |
| “Open a whiteboard” | Start a board and dictate notes. |
| “What can I tap?” → “Highlight Display” | The floating bar marks a matching control in Settings. |
| “Remember this selection” → “Draft an email from my saved selection” | Carry a confirmed choice across apps for two minutes and review an unsent draft. |
| “Remember that my project is Atlas” → “What is my project?” | Save a fact locally and recall it after restarting. |
| “Prepare a timer for 15 minutes” | Enter the duration in a compatible Clock app. You start the timer. |

For hands-free follow-ups, say **“Keep listening”** in the floating bar. The session stays in the same unlocked window for up to 90 seconds. Say **“Stop listening”** to end it.

## Build for Android

Pocket Live 0.80 is a development build for Android 7 and newer. The active project is in [live/](live/). Follow the [Linux prerequisites](live/README.md#rebuild-and-verify), then run

```sh
git clone https://github.com/explise/pocket-live.git
cd pocket-live/live
bash build.sh
python3 offline/verify.py
bash offline/check.sh
```

The debug APK is `live/PocketHarness.apk`. The filename and Android package `com.pocketharness.live` retain their original names. The build downloads the public Vosk speech model and Android libraries. Private model weights, API keys and signing files stay outside Git.

## What stays on your phone

- **Voice** uses local Vosk recognition. You can type without granting microphone access.
- **Memory** stores saved facts in an encrypted file on the device. Open Memory to review, edit or delete entries.
- **Screen controls** require Android Accessibility. Read the disclosure before enabling them. Use Privacy & access to turn them off.
- **Cloud assistance** is optional. DeepSeek or OpenCode Go can receive your request and, if enabled, visible screen text. Avoid sensitive screens. [Manage providers and sharing](live/README.md#cloud-tools-and-privacy).

## Testing

Screen controls depend on the labels and actions exposed by each Android app. Test with synthetic data first. Check important alarms, drafts and settings in the destination app.

| What to check | Guide |
| --- | --- |
| Typed task completion on a disposable emulator | [AndroidWorld](live/offline/world/README.md) |
| Speech startup and decoding delay | [Device latency](live/offline/device/latency/README.md) |
| Signing, distribution and phone testing | [Release checklist](live/RELEASE.md) |

## Project history

Pocket Live grew out of [Pocket Harness](LEGACY.md). The root-level Android project and its [HTTP examples](API-CURL.md) describe that earlier app. See [third-party notices](live/README.md#third-party-files) and the [MIT license declaration](package.json).
