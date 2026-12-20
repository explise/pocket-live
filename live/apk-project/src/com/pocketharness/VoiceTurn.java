package com.pocketharness.live;

/**
 * UI-thread callback identity for one task-level speech boundary.
 *
 * The integrator calls {@link #begin()} before speaking or listening, guards
 * delayed callbacks with {@link #current(long)}, calls {@link #finish(long)}
 * exactly once for the active turn, and calls {@link #cancel()} on stop, lock,
 * timeout, window/source change or consent change. A newer begin invalidates
 * the previous turn. This class never starts an audio recorder and does not
 * change recorder ownership: Speech, BoardMic, GoalActivity, SpeechStream and
 * MicAvailability remain the authoritative microphone owners.
 */
final class VoiceTurn {
    private long nextTicket;
    private long active;

    /** Starts a new turn and returns its nonzero ticket; older tickets become stale. */
    synchronized long begin() {
        long ticket = nextTicket + 1;
        if (ticket == 0) ticket = 1;
        nextTicket = ticket;
        active = ticket;
        return ticket;
    }

    /** True only while the nonzero ticket is the current active turn. */
    synchronized boolean current(long ticket) {
        return ticket != 0 && ticket == active;
    }

    /** Finishes the active nonzero ticket exactly once; stale or repeated calls return false. */
    synchronized boolean finish(long ticket) {
        if (ticket == 0 || ticket != active) return false;
        active = 0;
        return true;
    }

    /** Invalidates the active turn. Safe to call more than once. */
    synchronized void cancel() {
        active = 0;
    }
}
