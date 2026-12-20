package com.pocketharness.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Typed outcome of one catalog tool invocation: observable outcome, evidence
 * references, independent verification status, failure reason and whether a
 * retry is safe. Tools never report success without a passing verifier.
 */
final class ToolResult {
    enum Status { OK, INVALID, DENIED, FAILED, UNVERIFIED, TIMED_OUT, CANCELLED }

    final String tool;
    final Status status;
    final Object outcome;
    final List<String> evidence;
    final boolean verified;
    final String failureReason;
    final boolean retrySafe;
    final long elapsedMs;

    private ToolResult(String tool, Status status, Object outcome, List<String> evidence, boolean verified,
                       String failureReason, boolean retrySafe, long elapsedMs) {
        this.tool = tool == null ? "" : tool;
        this.status = status;
        this.outcome = outcome;
        this.evidence = Collections.unmodifiableList(new ArrayList<>(evidence));
        this.verified = verified;
        this.failureReason = failureReason;
        this.retrySafe = retrySafe;
        this.elapsedMs = elapsedMs;
    }

    boolean ok() { return status == Status.OK && verified; }

    static ToolResult success(String tool, Object outcome, List<String> evidence, long elapsedMs) {
        return new ToolResult(tool, Status.OK, outcome, evidence, true, null, false, elapsedMs);
    }

    static ToolResult failure(String tool, Status status, String reason, boolean retrySafe,
                              Object outcome, long elapsedMs) {
        return new ToolResult(tool, status, outcome, Collections.emptyList(), false,
            reason == null ? "failed" : reason, retrySafe, elapsedMs);
    }

    static ToolResult unverified(String tool, Object outcome, List<String> evidence, String reason, long elapsedMs) {
        return new ToolResult(tool, Status.UNVERIFIED, outcome, evidence, false,
            reason == null ? "unverified" : reason, false, elapsedMs);
    }

    static ToolResult failed(String tool, String reason, Object outcome, long elapsedMs) {
        return new ToolResult(tool, Status.FAILED, outcome, Collections.emptyList(), false,
            reason == null ? "failed" : reason, false, elapsedMs);
    }
}
