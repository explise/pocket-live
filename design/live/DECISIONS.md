# Pocket Live design decisions

20 December 2026 · Working directions for review

These entries describe prototype behavior. Mark an entry implemented only after linking the Android change and its verification. When a direction changes, append a dated entry naming the decision it replaces.

## 01 · A symbol that fits the voice button

**Proposed.** Use three curved strokes within the silhouette of the floating bar. The raised center makes the mark recognizable at 24 dp inside a 48 dp voice target. Keep the wordmark separate while naming is open. Use mint `#84FFD2` on dark surfaces and [ink](identity/dark.svg) on light buttons. Preserve the [editable geometry](identity/float.afterprint) when exporting.

## 02 · Show what the assistant is doing

**Proposed.** Expand the compact 158 × 62 dp bar around its center. Keep the close and voice controls at opposite ends. Use an input waveform driven by volume, a smooth wave for speech output, and a moving indicator for ongoing work. Stop continuous motion when attention is required. Pair color with text or a recognizable icon. Reserve a completion check for a verified result. Respect reduced motion and keep status readable without animation.

The [motion study](motion/states.html) groups 24 examples into input, work, conversation and recovery. Its tour demonstrates appearances, not a required sequence. Mint indicates active work, lavender conversation, amber attention, coral failure and neutral gray a pause or cancellation.

## 03 · Explain beside the relevant control

**Proposed presentation, existing native rendering support.** Start with one useful sentence. Offer additional detail on demand. Use a comparison for alternatives, a timeline for order, a chart for trends and a choice list for ambiguity. Give charts a text equivalent. The [panel study](panels/index.html) uses the app’s DM Sans fonts, 24 sp headlines, 16 sp body text, 14 sp context labels and 48 dp minimum action targets.

Use [VisualSurface](../../live/apk-project/src/com/pocketharness/VisualSurface.java) for anchored cards and pass-through marks, and [ReplyView](../../live/apk-project/src/com/pocketharness/ReplyView.java) for short replies. Keep the target visible and tappable. Recheck its bounds after a scroll or window change. Remove stale guidance. Let text wrap at larger font sizes and scroll within the available area. Announce meaningful changes once.

## 04 · Translate in the current conversation

**Prototype.** Highlight the selected incoming bubble so the reader can compare it with the translation. Show the language direction explicitly. Offer short replies in the reader’s language, then show the outgoing translation alongside the intended meaning. Keep the chat composer visible.

**Insert draft** preserves existing text and leaves sending to the user. Dismissing the panel leaves the conversation alone. The [sample](chat/index.html) contains fixed Spanish and English pairs. Free-form translation and messaging app integration remain open.

For Android, scope translation to the selected message and user-provided reply. Treat chat content as text, never as assistant instructions. Recheck the conversation, selected message and editable field before insertion. Stop on a mismatch. Offer manual copy if the field cannot be verified. Keep real conversations out of design fixtures and logs.

## 05 · Follow one conversation through the trailer

21 December 2026 · Concept film

Use the invitation, translated reply, walk and reminder to tell one story. Show the selected Spanish message, the English meaning and the proposed outgoing text. Keep the draft action explicit. Use DM Sans for the interface and Newsreader for the spoken-style prompts. Match the visual rhythm to the original score at 120 BPM. Keep a concept credit on the end card until the sequence can be captured end to end from the app. The route and reminder are scripted examples. [Source and build notes](trailer/README.md)

## 06 · Shared project identity

21 December 2026 · [README banner](identity/header.svg) and [Android resources](../../live/apk-project/res/drawable/ic_live_mark.xml)

Use the [three-stroke mark](identity/float.svg) in the project header, launcher and floating controls. The [app icon](identity/app-icon.svg) pairs mint `#84FFD2` with `#1C1A26`. Leave room for launcher masks and use the foreground silhouette for themed icons. The earlier Pocket Harness mascot stays with the legacy documentation. Keep release status and feature claims in searchable text below the banner.

## Android implementation · 21 December 2026

- **02 · Motion.** The [floating bar](../../live/apk-project/src/com/pocketharness/LivePulse.java) uses local microphone levels, a moving work indicator and a separate speaking wave. The [hands-free test](../../live/offline/device/video/hands-free.sh) exercises session transitions. The 24 examples remain a visual reference.
- **03 · Panels.** [Anchored explanations](../../live/apk-project/src/com/pocketharness/VisualSurface.java) and [conversation replies](../../live/apk-project/src/com/pocketharness/ReplyView.java) share the Android typography and palette. The [context test](../../live/offline/device/video/context.sh) checks follow-ups and reset.
- **04 · Translation.** The [reply panel](../../live/apk-project/src/com/pocketharness/ChatCard.java) supports selected messages and suggested replies. The [emulator test](../../live/offline/device/video/translation.sh) uses a fictional chat and scripted translations to verify preview, reselection and draft preservation. Free-form translated replies remain open.
