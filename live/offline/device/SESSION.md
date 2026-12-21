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
Run `bash offline/device/video/session.sh` on the disposable PocketLiveQA emulator after the video replay. This exercises the actual bar inside the isolated harness. The Android instrumentation runner would force-stop the service under test.
