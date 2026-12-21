# Floating bar session lifecycle

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> RUNNING: begin
    RUNNING --> ASKING: ask
    ASKING --> RUNNING: answer or correct
    RUNNING --> RUNNING: correct
    RUNNING --> REVIEW: verified result
    REVIEW --> RUNNING: correct
    RUNNING --> Terminal: end or expire
    ASKING --> Terminal: end or expire
    REVIEW --> Terminal: end or expire
    Terminal --> RUNNING: begin
```

Beginning a new request in any active state replaces the previous ticket and clears its text. Every accepted change issues a new revision. Terminal states are COMPLETED, FAILED, CANCELLED, EXPIRED, LOCKED, PROVIDER_CHANGED and CLOSED. The owner checks elapsed time on access. Waiting pauses the normal running budget and gets a separate 90 seconds. Reviewed handoffs still expire 90 seconds from the start of the task. TaskRun independently gates the verified label.

## Verification

From live, run `bash offline/check.sh` for the Java lifecycle cases.
On the PocketLiveQA emulator with Fixture Video, offline mode, accessibility enabled and the test APK installed, run

```sh
adb -s emulator-5586 shell am instrument -w -e pace barSession com.pocketharness.offlinecheck/com.pocketharness.live.OfflineCheck
```
