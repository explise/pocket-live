# AndroidWorld offline evaluation

Run this **last** on an empty, disposable API 33 Google APIs emulator. The selected tasks use AndroidWorld's own prompts, initializers, validators and teardown. No live provider or test-only Pocket Live receiver is needed. The driver finds the editable Pocket Live field in the accessibility tree, types each synthetic goal through ADB in 24-character chunks with 300 ms pauses to reduce dropped keystrokes and checks the input method package and foreground window before Enter. It does not confirm the exact text buffer. It never completes the goal for the agent.

## Requirements

- A Pixel 6 profile with AndroidWorld's Android 13 image, English UI, a working ADB root-capable emulator and an explicitly configured local gRPC port. Launch with `-grpc 8566 -grpc-use-token` and the normal SDK discovery file in `$XDG_RUNTIME_DIR/avd/running`. The runner supplies the SDK credential only to the matching loopback emulator channel in memory. Start one empty emulator with a name prefixed by `PocketLiveQA` or `AndroidWorldAvd`. The ADB server must have just that device connected.
- The normal Pocket Live APK installed using ADB. Use the benchmark emulator exclusively. Never run this on a personal device, a signed-in AVD or a shared emulator.
- Python 3.11 with AndroidWorld 0.1.0 and AndroidEnv 1.2.3, the local accessibility forwarder bundled with AndroidEnv, ADB on PATH, and the system Clock, Contacts, Settings, Camera and Dialer apps. No third-party benchmark app downloads. Use the existing project AndroidWorld environment if available.
- The runner clears Pocket Live data, accepts the app’s accessibility disclosure through Pocket Live’s own UI on that disposable fixture and resets Clock fixtures. It stops the app before each goal to remove stale panel state. AndroidWorld can restart ADB as root, install its forwarder, change the device time, close apps and change radios. The script restores accessibility and brightness preferences on exit. Discard the emulator after the run. Do not use this benchmark alongside another emulator client.

## Run

From the active app source, set the serial, AVD and gRPC port to match the disposable test instance. Pick a new output directory for each run. Replace `python` with the interpreter in the AndroidWorld environment.

```sh
serial=emulator-5586
python offline/world/run.py --disposable --serial "$serial" --avd PocketLiveQA \
  --boot-id "$(adb -s "$serial" shell cat /proc/sys/kernel/random/boot_id)" \
  --grpc 8566 --suite smoke --out build/world-smoke
```

Use `--suite full` for the complete 31-case slice or `--only timer-78,contact-78` to investigate specific fixtures. Keep the default nine-second wait for comparisons with earlier runs. The process exit status indicates infrastructure health. Task failures are recorded in `report.json` and scored separately. Each scored trial writes a screenshot before validation. A validated score is saved before teardown and checkpointed again afterward. A pending teardown means the session was interrupted and the fixture must be checked before reuse.

| Scope | Action | Verification | Launch | Composite | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Smoke | 6 | 0 | 1 | 1 | 8 |
| Full | 13 | 7 | 5 | 6 | 31 |

The smoke slice tests a running stopwatch, timer entry without starting, an unsaved contact form, brightness maximum and minimum, Wi-Fi off, opening Settings and switching Wi-Fi on before opening Contacts. The full slice retains the earlier 14 Clock, contact and radio trials and six composite cases. It adds four brightness cases, five standalone launches and two new seed-78 inputs. Previous Markor experiments require a separate app and are outside this slice.

The runner verifies radio and brightness starting conditions and checks that a contact draft leaves the raw contact table unchanged. Already-satisfied checks, app launches and partial composite scores have separate summaries. An invalid fixture gets a null score. Two consecutive infrastructure exceptions stop the run with the partial report intact. AndroidWorld may warn when app snapshots are absent. First-use prompts can affect results, and system app state can carry across cases. Launch scoring checks the foreground package only. These results describe a selected typed development slice, not an overall AndroidWorld score, microphone performance or a comparison against another agent.
