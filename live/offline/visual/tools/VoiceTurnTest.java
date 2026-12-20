package com.pocketharness.live;

/** Deterministic lifecycle checks for speech output/listening callback identity. */
public final class VoiceTurnTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        VoiceTurn turns = new VoiceTurn();
        check(!turns.current(0), "zero is never current");
        check(!turns.finish(0), "zero never finishes");
        check(!turns.current(-4), "negative ticket never current");
        check(!turns.finish(-4), "negative ticket never finishes");

        long first = turns.begin();
        check(first != 0, "begin returns nonzero ticket");
        check(turns.current(first), "active ticket is current");
        check(!turns.finish(first - 1), "unknown ticket cannot finish active turn");
        check(turns.current(first), "unknown finish leaves active ticket current");
        check(turns.finish(first), "active ticket finishes once");
        check(!turns.finish(first), "finish twice rejected");
        check(!turns.current(first), "finished ticket is no longer current");

        long stopped = turns.begin();
        turns.cancel();
        turns.cancel();
        check(!turns.current(stopped), "stop invalidates active ticket");
        check(!turns.finish(stopped), "stale completion after stop rejected");
        long afterStop = turns.begin();
        check(afterStop != stopped && afterStop != 0, "begin after stop gets fresh ticket");
        check(turns.current(afterStop), "fresh ticket after stop active");
        check(!turns.finish(stopped), "old stop callback cannot finish new turn");
        check(turns.finish(afterStop), "new turn finishes once");

        long output = turns.begin();
        long newer = turns.begin();
        check(newer != output, "new utterance during output invalidates old turn");
        check(!turns.current(output), "old output ticket stale after new begin");
        check(!turns.finish(output), "old output cannot finish during new turn");
        check(turns.current(newer), "new utterance ticket remains active");
        check(turns.finish(newer), "new utterance finishes once");
        check(!turns.finish(newer), "new utterance finish once only");

        long silence = turns.begin();
        check(turns.finish(silence), "silence restart finishes prior turn");
        long restarted = turns.begin();
        check(restarted != silence, "silence restart issues a new ticket");
        check(!turns.current(silence) && !turns.finish(silence), "stale silence callback rejected");
        check(turns.current(restarted) && turns.finish(restarted), "restarted turn controllable");

        long taskOne = turns.begin();
        turns.cancel();
        long taskTwo = turns.begin();
        check(!turns.current(taskOne), "delayed callback from first task stale");
        check(!turns.finish(taskOne), "delayed finish from first task rejected");
        check(turns.current(taskTwo), "second task unaffected by first callback");
        check(!turns.finish(taskOne), "repeated old callback still rejected");
        check(turns.finish(taskTwo), "second task finishes once");
        check(!turns.current(taskOne) && !turns.current(taskTwo), "both old tasks closed");

        // Every begin yields a distinct nonzero ticket in normal operation.
        long previous = turns.begin();
        for (int i = 0; i < 100; i++) {
            long next = turns.begin();
            check(next != 0 && next != previous, "tickets remain distinct and nonzero");
            previous = next;
        }
        System.out.println("VoiceTurn callback identity, stop, restart and stale-completion checks passed");
    }
}
