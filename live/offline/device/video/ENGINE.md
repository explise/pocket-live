# Model-driven Android tasks

## Design choices

[Browser Use](https://github.com/browser-use/browser-use) runs a persistent browser environment and returns execution output to the model. Its [agent parameters](https://docs.browser-use.com/open-source/customize/agent/all-parameters) include context compaction and limits for steps and wall time. Pocket Live keeps state in the Android process and exposes a typed, single-step protocol. Generated code never runs on the phone.

[AndroidWorld M3A](https://github.com/google-research/android_world/blob/main/android_world/agents/m3a.py) grounds actions in the current numbered observation and a history of results. [DroidRun](https://github.com/droidrun/droidrun) combines accessibility data, device tools and optional visual context. Pocket Live binds transient IDs to the current Android window. Each new snapshot invalidates old targets. When image sharing is enabled, a changed screen can supply a numbered app-window image. Protected windows and local safety checks can suppress images.

## Runtime

1. AppGoal extracts the explicitly named app and objective. Fast local commands still work without a provider. The general route requires screen sharing with the configured provider.
2. AppAgent launches the requested app and observes its visible controls. ScreenCapture keeps editable contents out of the serialized tree. Empty search fields get a constant label. Scroll directions come from accessible actions.
3. The model receives the goal, current items, supported tools and up to six recent outcomes. AgentStep accepts one strict JSON object. Android determines whether the proposed operation is available. A search term must come from the request, with a neutral default for open-ended video playback.
4. Before dispatch the runner checks provider settings, lock state, app, window, screen contents and geometry. Taps require a unique live target. Blocked controls, switches and guessed coordinates cannot be used for a generic tap.
5. AgentTrace stores results for this task only. It suppresses repeated actions on an unchanged screen and permits backtracking only after observed navigation. A stop on a read-only dead end can return to the previous section. Cancellation, three consecutive failures, 16 decisions or 90 seconds terminate the task.
6. The runner can display a matching, noninteractive result label. A label is evidence of visible content, not proof that the model understood every constraint. YouTube playback uses separate player checks.

## Reviewed result transfer

A compound draft request starts a TaskRun. AppAgent verifies the selected text against a fresh observation. The review card and acceptance checks require one matching noninteractive source. LivePanel checks the task generation, source window, consent, result identity and deadline again before consuming the title once. Only the title becomes the local draft body. The user supplies the recipient and separately chooses whether to open a composer. The planner cannot choose a recipient or send mail.

## Remaining limits

The controller is scoped to browsing a named app. It does not coordinate several apps, enter arbitrary forms, run shell commands, execute model code, send messages or approve transactions. Generic searching sets text in a recognized empty search field. Some apps require a separate search action or expose no accessible field. Safety classification relies partly on English labels. New apps and languages need additional evaluation. Always use the disposable emulator for the test builds.
