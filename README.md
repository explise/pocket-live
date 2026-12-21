<h1 align="center"><img src="design/live/identity/header.svg" width="100%" alt="Pocket Live"></h1>

<p align="center"><strong>A voice and text agent for Android that works across your apps.</strong></p>
<p align="center">
  <a href="#what-you-can-do">Capabilities</a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="live/README.md">Android guide</a> ·
  <a href="#privacy-and-control">Privacy</a> ·
  <a href="#build-and-test">Build and test</a> ·
  <a href="live/README.md#release-status">Release status</a>
</p>

**0.80 · Developer preview · Android 7+ · English**

Ask Pocket Live which gate your train leaves from, say **“Show source”** to highlight the row, then **“Text that gate number to Sam.”** Review the number and message before opening Messages. You decide when to send.

You can type or speak. Basic phone commands work without an API key. The floating bar uses Android Accessibility to work in other apps. Cloud assistance and external lookups are optional.

## Quick start

1. [Build and install the preview](#build-and-test). Open Pocket Live and type **“What’s my battery level?”** No API key or Accessibility access is needed for this command.
2. Tap the microphone and say **“Start a timer for 15 minutes.”** Check Clock to confirm the timer started.
3. For cross-app control, tap **Float over apps**, review the requested access, and enable Pocket Live in Android Accessibility. Return to Pocket Live and tap **Float over apps** again.
4. Open Settings and ask **“What can I tap?”** If Display is listed, say **“Highlight Display”** and then **“Tap it.”**

## What you can do

### On your phone

| Try saying | What happens |
| --- | --- |
| “Wake me at eight on weekends” | The floating bar can ask for AM or PM and keep the weekend schedule. Check the result in Clock. |
| “Search YouTube for jazz” or “Find coffee near me” | Opens results in a compatible app. The destination may need internet access. |
| “Pause music” or “Set volume to 40 percent” | Controls the active media player or adjusts media volume. |
| “Remember that my project is Atlas” | Saves a local fact you can recall, edit or delete in **Memory**. |
| “Find 45 minutes tomorrow between 2 PM and 5 PM” | Checks visible calendars after you review the time window and allow calendar access. It creates no event. |

### With the floating bar

Tap the floating mic once for follow-ups. Wait for **Listening** before speaking. Say **“Stop listening”** to finish. The session ends after 90 seconds without a completed utterance. You can also type.

Say **“Remember this selection”** after confirming a visual choice, then **“Draft an email from my saved selection”** within two minutes. [Conversation history and saved facts](live/README.md#memory-and-follow-ups) have separate lifetimes.

| Task | Try saying | What to expect |
| --- | --- | --- |
| Navigate | “Open Clock then tap Timer” or “Scroll down until you find Sound” | Uses controls the current app exposes. A search can highlight a match without pressing it. |
| Clarify a choice | “The second one” | Rechecks the item you heard, even if rows move. If the match disappears or becomes ambiguous, Pocket Live can ask again. |
| Resume a task | “Turn on Wi-Fi, then open Clock” | Shows progress for each step. **Resume** rechecks the setting before continuing. Some Android versions hide these controls. |
| Read and reuse a value | “What gate is listed for my evening train?” → “Show source” | Finds a named row and highlights the evidence. You have one minute to request a text draft with that value. |
| Check a condition | “If the pickup time is after six this evening, draft a text saying I’ll be late” | Checks an explicit time for today before preparing a draft. |
| Scan a list | “List the unread updates from this morning” | Reads labeled rows across up to three views and counts identical rows once. |
| Total a selection | “How much are the two selected items together?” | Shows the line amounts and total for selected rows in one currency. |
| Compare deadlines | “Remember deadline for Release” → “Compare deadlines” | Select one dated update in each of two apps within two minutes. See both excerpts and whether the dates agree. |
| Make a checklist | “Make a checklist from the action items in these messages” | Select up to five messages. Review each source, correct or remove items by voice or text, then save a new checklist. |
| Draft an event | “Put this invitation on my calendar” | Reads a selected invitation and opens an editable calendar entry. You save it in the calendar app. |

### With files you choose

- **“What is the balance due on this statement?”** checks the first ten pages of an unlocked text PDF up to 25 MB on Android 15+. Results include the page number and flag conflicting amounts.
- **“Rename files”** previews names for up to ten writable files in one folder. Choose date or selection order and approve the changes. Stopping leaves completed renames in place.
- **“Share photos”** opens the Android picker for two to five pictures. Review the numbered thumbnails, try **“Remove photo two”**, then choose a destination in the share sheet.
- **Attach document** in an email review lets you inspect, replace or remove one file before granting the chosen mail app temporary read access.

### With an optional provider or connected service

| Capability | Setup and limits |
| --- | --- |
| Guided app navigation | With a provider and screen text enabled, Pocket Live can plan the next action, check the updated screen and ask for clarification. Try [finding a result and preparing a draft](live/README.md#draft-an-email-about-a-search-result). |
| Translate a message or compare prices | Share selected text or visible information with the provider. Review suggested replies before inserting them. [Translation setup](live/README.md#translate-a-selected-message) |
| Read a selected photo | On Android 14+, review the access disclosure, enable screen text and image sharing, then approve the resized photo. Review the estimated location of the value and correct it if needed. |
| Look up public information | [Connect one read-only MCP tool](live/EVERYDAY.md#connect-a-public-service) over HTTPS. Review the public query before sending it. The result appears as text. |
| Compare two routes and draft an ETA | A [compatible directions service](live/EVERYDAY.md#compare-two-routes-and-review-an-arrival-text) compares two destinations from a starting place you enter. Choose a route to draft an arrival time without including the route or requesting GPS. |

See [Everyday tasks](live/EVERYDAY.md) for supported wording, selection requirements and examples.

### From a spoken idea to an email

> **You**   Start a new whiteboard called Movie Night.<br>
> **You**   Pick a movie by Friday.<br>
> **You**   Change the last note to meet at seven.<br>
> **You**   Save the board.<br>
> **You**   Draft an email from note one.

Review the corrected draft, choose a mail app, and add a recipient. You decide when to send it.

## Preview status

The [23 capability tickets](https://github.com/explise/pocket-live/issues?q=is%3Aissue+is%3Aclosed) are closed. The host suite passed, and the release build passed a signing rehearsal with a disposable key. Emulator checks reached receiving apps for SMS and email drafts, calendar entries and photo sharing. These checks used synthetic data and mostly typed commands.

**Before wider use**, we still need physical-device speech and interruption tests, live photo reading and directions checks, and broader app compatibility testing. Settings automation worked on Android 13 but paused on the API 37 emulator when Android hid the controls. A handoff only confirms that the destination opened or received a draft. Check the destination for the final outcome.

Explore the [design studies](design/README.md) and [café concept film](design/live/trailer/concept.mp4). The film illustrates planned interactions, including a scripted walk and reminder.

## Privacy and control

- **Microphone** is optional. On Android 13+, Pocket Live checks for an installed on-device English recognizer. Bundled Vosk provides local fallback. You can always type.
- **Accessibility** lets Pocket Live read exposed text and controls, tap, scroll, and enter text. Check the focused field before dictating. Avoid sensitive screens. Some apps expose too little information for reliable control.
- **Cloud assistance** sends requests to the provider you configure, DeepSeek or OpenCode Go. Commands can include transcribed speech. Enable screen text in settings only when you want to share accessible screen content.
- **Memory** stores saved facts locally. Version 0.80 protects saved facts with an Android Keystore key. Keep secrets out of saved facts.
- **Image sharing** has a separate control. Enable it only when you want to share images with the configured provider.
- **Connected services** receive reviewed queries. Choose a service you trust. The server declares whether its tool is read-only.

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
