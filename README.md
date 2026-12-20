<h1 align="center"><img src="design/live/identity/header.svg" width="100%" alt="Pocket Live"></h1>

<p align="center"><strong>A voice and text agent for Android that works across your apps.</strong></p>
<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="live/README.md">Android guide</a> ·
  <a href="#privacy-and-control">Privacy</a> ·
  <a href="#build-and-test">Build and test</a> ·
  <a href="live/README.md#release-status">Release status</a>
</p>

Ask Pocket Live to find a setting, compare what’s on screen, or turn notes into an email draft. A floating bar keeps the conversation in the app you’re using. You can also run everyday commands directly from Pocket Live.

**Developer preview · Android 7+ · English**<br>
Basic commands and speech recognition run on your phone. Cloud assistance is optional.

## Quick start

1. [Build and install the preview](#build-and-test). Open Pocket Live and type **“What’s my battery level?”** No API key or Accessibility access is needed for this command.
2. Tap the microphone and say **“Start a timer for 15 minutes.”** Check Clock to confirm the timer started.
3. For cross-app control, tap **Float over apps**, review the requested access, and enable Pocket Live in Android Accessibility. Return to Pocket Live and tap **Float over apps** again.
4. Open Settings and ask **“What can I tap?”** If Display is listed, say **“Highlight Display”** and then **“Tap it.”**

## What you can do

| Task | Try saying | How it works |
| --- | --- | --- |
| Navigate an app | “Open Clock then tap Timer” | Opens the app and looks for a labeled control using Accessibility. |
| Find a setting | “Scroll down until you find Sound” | Scrolls through the current view and highlights the match. |
| Search nearby | “Find coffee near me” | Hands the search to a compatible maps app. |
| Control media | “Pause music” or “Set volume to 40 percent” | Uses Android media controls. Playback depends on the active player. |
| Compare prices | “Which gives me more for my money?” | With cloud assistance and screen text enabled, compares visible prices and quantities. |
| Reuse a choice | “Remember this selection” → “Draft an email from my saved selection” | Keeps a confirmed choice for two minutes and opens an unsent draft for review. |
| Recall a fact | “Remember that my project is Atlas” → “What is my project?” | Saves the fact on your phone. Review or delete it in **Memory**. |

### From a spoken idea to an email

> **You**   Start a new whiteboard called Movie Night.<br>
> **You**   Pick a movie by Friday.<br>
> **You**   Change the last note to meet at seven.<br>
> **You**   Save the board.<br>
> **You**   Draft an email from note one.

Review the corrected draft, choose a mail app, and add a recipient. You decide when to send it.

Tap the floating microphone once to start a hands-free conversation. Say **“Stop listening”** to finish. Pocket Live stops after 90 seconds without a completed utterance.

Select a message in a supported chat app and say **“Translate this message”** to preview English meanings and reply drafts. [Set up translation and screen access](live/README.md#translate-a-selected-message).

Explore the [design studies](design/README.md) and [café concept film](design/live/trailer/concept.mp4). The film illustrates planned interactions, including a scripted walk and reminder.

## Privacy and control

- **Microphone** is optional. Speech recognition runs locally with bundled Vosk. You can always type.
- **Accessibility** lets Pocket Live read exposed text and controls, tap, scroll, and enter text. Check the focused field before dictating. Avoid sensitive screens. Some apps expose too little information for reliable control.
- **Cloud assistance** sends requests to the provider you configure, DeepSeek or OpenCode Go. Commands can include transcribed speech. Enable screen text in settings only when you want to share accessible screen content.
- **Memory** stores saved facts locally. Version 0.79 uses app-private preferences without extra encryption. Keep secrets out of saved facts.

See the [provider and privacy guide](live/README.md#cloud-tools-and-privacy) for configuration and key removal.

## Build and test

The active Android project is in [live/](live/). Follow the [Linux setup instructions](live/README.md#rebuild-and-verify) for JDK 17, the Android SDK, and speech dependencies.

```sh
git clone https://github.com/explise/pocket-live.git
cd pocket-live/live
bash build.sh
python3 offline/verify.py
bash offline/check.sh
```

The first build downloads public speech files and Android libraries. The repository excludes private model weights and training data. Some workflows depend on optional assets.

To install the debug build on a connected test device with USB debugging enabled, run this from `live/`.

```sh
adb install -r PocketHarness.apk
```

The APK retains its original filename. The Android package is `com.pocketharness.live`. Updating an existing installation requires the same signing key.

| Developer resource | Purpose |
| --- | --- |
| [AndroidWorld](live/offline/world/README.md) | Measure typed task completion on a disposable emulator. |
| [Speech latency](live/offline/device/latency/README.md) | Measure recognition startup and decoding time. |
| [Release status](live/README.md#release-status) | Review the remaining checks before distribution. |
| [Project logo](design/live/identity/app-icon.svg) | View the scalable Pocket Live icon. |

Pocket Live grew out of [Pocket Harness](LEGACY.md). The root Android project and [HTTP examples](API-CURL.md) belong to that earlier app. See the [MIT license declaration](package.json) and [third-party notices](live/README.md#third-party-files).
