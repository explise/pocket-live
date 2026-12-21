package com.pocketharness.live;

import java.util.Map;
import java.util.UUID;

/** One task per trace. No disk, network or log output. Only an explicit host sink enables it. */
final class TurnTiming {
    enum Input { TYPED, AUDIO }
    enum Mode { SCRIPTED, LIVE, LOCAL }
    enum Phase { SUBMIT, SPEECH_END, START, OBSERVED, REQUEST, FIRST_TOKEN, DECISION, ACTION, VERIFIED }
    enum Outcome { SUCCESS, TIMEOUT, CANCELLED, FAILED, UNVERIFIED }
    interface Clock { long nanos(); }
    interface Sink { void accept(String json); }
    private static volatile Sink optedIn;
    static void setSink(Sink sink) { optedIn = sink; }
    static final TurnTiming OFF = new TurnTiming();
    private final Clock clock;
    private final Sink sink;
    private final StringBuilder json;
    private long origin;
    private int events;
    private boolean closed;
    private boolean awaitingToken;

    private TurnTiming() {
        clock = null;
        sink = null;
        json = null;
        origin = 0;
    }

    static TurnTiming begin(Input input, Mode mode, Phase initial) {
        Sink sink = optedIn;
        return sink == null ? OFF : new TurnTiming(input, mode, initial, System::nanoTime, sink);
    }

    static TurnTiming submitted(boolean spoken, Mode mode, long nanos) {
        TurnTiming trace = begin(spoken ? Input.AUDIO : Input.TYPED, mode,
            spoken ? Phase.START : Phase.SUBMIT);
        if (trace != OFF) trace.origin = nanos;
        return trace;
    }

    TurnTiming(Input input, Mode mode, Phase initial, Clock clock, Sink sink) {
        this.clock = clock;
        this.sink = sink;
        origin = clock.nanos();
        json = new StringBuilder(512).append("{\"id\":\"").append(UUID.randomUUID())
            .append("\",\"input\":\"").append(input).append("\",\"mode\":\"").append(mode)
            .append("\",\"events\":[[\"").append(initial).append("\",0]");
    }

    private void event(Phase phase) {
        json.append(",[\"").append(phase).append("\",").append(clock.nanos() - origin);
        events++;
    }

    synchronized void mark(Phase phase) {
        if (sink == null || closed || events >= 256) return;
        if (phase == Phase.FIRST_TOKEN) {
            if (!awaitingToken) return;
            awaitingToken = false;
        }
        event(phase);
        json.append(']');
    }

    // Timestamp only accepted Android dispatches. Waiting is internal bookkeeping.
    void dispatched(String tool,boolean accepted){
        if(accepted && !"wait".equals(tool))mark(Phase.ACTION);
    }

    synchronized void request(String model) {
        if (sink == null || closed || events >= 256) return;
        awaitingToken = true;
        event(Phase.REQUEST);
        // Never echo arbitrary custom model IDs.
        if ("deepseek-v4.1-flash-fast".equals(model) || "deepseek-flash".equals(model)
                || "deepseek-v4.1-flash".equals(model) || "deepseek-chat".equals(model)
                || "deepseek-v4-flash".equals(model))
            json.append(",\"").append(model).append('"');
        json.append(']');
    }

    private void count(String name, Object value) {
        if (!(value instanceof Number)) return;
        double n = ((Number)value).doubleValue();
        if (n >= 0 && n <= Integer.MAX_VALUE && n == (int)n)
            json.append(",\"").append(name).append("\":").append((int)n);
    }

    synchronized void usage(Map<?,?> data) {
        if (sink == null || closed || events >= 256) return;
        events++;
        json.append(",[\"USAGE\",").append(clock.nanos() - origin).append(",{\"reported\":true");
        count("promptTokens", data.get("prompt_tokens"));
        count("completionTokens", data.get("completion_tokens"));
        count("totalTokens", data.get("total_tokens"));
        Object hits = data.get("prompt_cache_hit_tokens");
        Object details = data.get("prompt_tokens_details");
        if (hits == null && details instanceof Map) hits = ((Map<?,?>)details).get("cached_tokens");
        count("cacheHitTokens", hits);
        json.append("}]");
    }

    synchronized void finish(Outcome outcome) {
        if (sink == null || closed) return;
        closed = true;
        json.append("],\"outcome\":\"").append(outcome).append("\",\"elapsedNs\":")
            .append(clock.nanos() - origin).append(",\"limitReached\":").append(events >= 256).append('}');
        try { sink.accept(json.toString()); }
        catch (RuntimeException ignored) { /* Diagnostics cannot alter task behavior. */ }
    }
}
