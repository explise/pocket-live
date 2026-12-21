# Turn timing

From the live directory, run the host suite and summarize synthetic traces.

```sh
bash offline/check.sh
java -ea -cp build/tests com.pocketharness.live.TurnTimingTest --json | python3 -B offline/visual/eval/turn_summary.py
```

All samples from that command use a fake clock, including those exercising the LIVE category. The timing overhead printed on stderr is a host microbenchmark.

The standard app has no active trace sink. In the disposable harness, enable the timing hook with the enabled boolean and extract only the trace object from each timing event as NDJSON for turn_summary.py. The harness labels simulated provider turns SCRIPTED.

Typed turns start at submission. Voice START measures transcript submission. SPEECH_END is reserved for a measured speech boundary. A verified source label alone leaves a draft handoff UNVERIFIED until the destination can be checked. Unknown measurements stay absent.
