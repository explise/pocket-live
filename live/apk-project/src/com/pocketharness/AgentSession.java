package com.pocketharness.live;

/** One in-memory task per bar. Only validated text enters this owner. */
final class AgentSession {
    interface Clock { long now(); }
    enum State {
        IDLE, RUNNING, ASKING, REVIEW, COMPLETED, FAILED, CANCELLED, EXPIRED, LOCKED,
        PROVIDER_CHANGED, CLOSED
    }

    static final class Ticket {
        final long taskId, revision;
        private Ticket(long taskId, long revision) {
            this.taskId = taskId;
            this.revision = revision;
        }
    }

    private static final long LIMIT_MS = 90_000L;
    private final Clock clock;
    private long nextId, last, deadline, remaining, hardStop;
    private Ticket active;
    private State state = State.IDLE;
    private String goal = "", constraints = "", question = "";

    AgentSession(Clock clock) { this.clock = clock; }

    synchronized Ticket begin(String originalGoal, boolean handoff) {
        if (blank(originalGoal)) throw new IllegalArgumentException("missing goal");
        last = clock.now();
        deadline = last + LIMIT_MS;
        hardStop = handoff ? deadline : Long.MAX_VALUE;
        goal = originalGoal;
        constraints = question = "";
        state = State.RUNNING;
        return active = new Ticket(++nextId, 1);
    }

    synchronized boolean current(Ticket ticket) {
        // Identity also rejects tickets from another panel with the same counters.
        if (ticket == null || ticket != active) return false;
        long now = clock.now();
        if (now < last || now >= deadline || now >= hardStop) {
            clear(State.EXPIRED);
            return false;
        }
        last = now;
        return true;
    }

    synchronized Ticket ask(Ticket ticket, String text) {
        if (!current(ticket) || state != State.RUNNING || blank(text)) return null;
        question = text;
        remaining = deadline - last;
        deadline = last + LIMIT_MS;
        return advance(State.ASKING);
    }

    synchronized long waitMillis(Ticket ticket) {
        if (!current(ticket) || state != State.ASKING) return 0;
        return Math.min(deadline, hardStop) - last;
    }

    synchronized Ticket answer(Ticket ticket, String text) {
        if (!current(ticket) || state != State.ASKING || blank(text)) return null;
        constraints += (constraints.isEmpty() ? "" : "\n") + text.trim();
        return resume();
    }

    synchronized Ticket correct(Ticket ticket, String replacement) {
        if (!current(ticket) || blank(replacement)) return null;
        constraints = replacement.trim();
        return resume();
    }

    private Ticket resume() {
        if (state == State.ASKING) deadline = last + remaining;
        question = "";
        return advance(State.RUNNING);
    }

    synchronized Ticket review(Ticket ticket) {
        if (!current(ticket) || state != State.RUNNING) return null;
        return advance(State.REVIEW);
    }

    private Ticket advance(State next) {
        state = next;
        return active = new Ticket(active.taskId, active.revision + 1);
    }

    synchronized boolean end(Ticket ticket, State reason) {
        if (reason == null || reason == State.IDLE || reason == State.RUNNING ||
                reason == State.ASKING || reason == State.REVIEW) return false;
        if (!current(ticket)) return false;
        clear(reason);
        return true;
    }

    private void clear(State reason) {
        active = null;
        state = reason;
        goal = constraints = question = "";
    }

    synchronized Ticket ticket() { current(active); return active; }
    synchronized State state() { current(active); return state; }
    synchronized String goal() { current(active); return goal; }
    synchronized String constraints() { current(active); return constraints; }
    synchronized String question() { current(active); return question; }
    private static boolean blank(String text) { return text == null || text.trim().isEmpty(); }
}
