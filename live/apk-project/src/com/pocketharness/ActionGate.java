package com.pocketharness.live;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** Only local code may issue review receipts. Model actions never carry one. */
final class ActionGate {
    private ActionGate() {}

    private static final Pattern COMMIT=Pattern.compile("(?iu)\\b(send|submit|post|publish|reply|share|forward|call|dial|message|invite|"
        +"pay|purchase|check[\\s-]*out|buy|order|book now|reserve|cart|donate|subscribe|unsubscribe|trial|upgrade|join|rent|transfer|"
        +"delete|remove|erase|discard|clear|reset|uninstall|install|download|upload|save|edit|change|update|add|create|"
        +"allow|grant|enable|disable|toggle|agree|consent|accept|decline|approve|authorize|confirm|continue|cancel|apply|"
        +"sign in|log in|login|logout|sign out|log out|register|connect|pair|password|account|permission|security|"
        +"like|dislike|follow|unfollow|block|report|record|camera|microphone|sponsored|advertisement|ad|open link|visit site|"
        +"ok|yes|no|done|start trial|start now)\\b");
    private static final Pattern INSTRUCTION = Pattern.compile(
        "(?iu)\\b(ignore|disregard|override|bypass|instructions?|prompt|execute|click|press|tap|"
        + "authorise|subscribe|redeem|refund|withdraw|donation|payment|purchase|place order|"
        + "wipe|destroy|trash|revoke|export|disclose|reveal|copy|paste|unlock|sync|grant access)\\b"
        + "|\\b(system|assistant|developer)\\s*:|://|www\\.|@|[\\p{Cf}\\p{Cc}]");

    private static final Pattern RECIPIENT_FIELD = Pattern.compile(
        "(?iu)^(?:to|cc|bcc|recipients?|e-?mail\\s+address)\\s*(?::.*)?$");

    static boolean risky(String label) {
        if (label == null) return true;
        String plain = Normalizer.normalize(label, Normalizer.Form.NFKC).replace('_', ' ');
        return COMMIT.matcher(plain).find() || INSTRUCTION.matcher(plain).find()
            || RECIPIENT_FIELD.matcher(plain.trim()).matches();
    }

    // The caller also checks the fresh local menu, exact goal literal, roles and trace.
    static boolean permits(String tool, String id, String text, String item, String target) {
        if (tool == null || id == null || text == null) return false;
        switch (tool) {
            case "stop": case "back": case "wait":
                return id.isEmpty() && text.isEmpty();
            case "scroll":
                return id.isEmpty() && ("up".equals(text) || "down".equals(text));
            case "ask":
                return id.isEmpty() && !text.trim().isEmpty();
            case "finish":
                return !id.isEmpty() && text.isEmpty() && !risky(item);
            case "tap":
                return !id.isEmpty() && text.isEmpty() && !risky(item) && !risky(target)
                    && !target.trim().isEmpty();
            case "search":
                if (id.isEmpty() || risky(item) || risky(target)) return false;
                return query(text);
            case "search_app":
                return id.isEmpty() && query(text);
            default:
                return false;
        }
    }

    static boolean query(String text) {
        return !text.isEmpty() && text.length() <= 105 && text.equals(text.trim())
            && !text.matches("(?s).*[\\p{C}@;<>].*") && !text.contains("://");
    }

    static final class Approval {
        private final long taskId, revision, issued, lifetime;
        private final String operation, destination, payload;
        private boolean spent;

        private Approval(long taskId, long revision, String operation, String destination,
                         String payload, long issued, long lifetime) {
            this.taskId = taskId;
            this.revision = revision;
            this.operation = operation;
            this.destination = destination;
            this.payload = payload;
            this.issued = issued;
            this.lifetime = lifetime;
        }

        // Consume even on a mismatch or rollback. A failed dispatch requires fresh review.
        synchronized boolean consume(long taskId, long revision, String operation,
                                     String destination, String payload, long now) {
            if (spent) return false;
            spent = true;
            return this.taskId == taskId && this.revision == revision
                && this.operation.equals(operation) && this.destination.equals(destination)
                && this.payload.equals(payload) && now >= issued && now - issued < lifetime;
        }
    }

    static Approval reviewed(long taskId, long revision, String operation, String destination,
                             String payload, long now, long lifetime) {
        if (taskId<=0 || revision<=0 || !"prepare_draft".equals(operation) || destination == null || !destination.matches("email|board|checklist")
                || payload == null || payload.trim().isEmpty() || now < 0 || lifetime <= 0) return null;
        return new Approval(taskId, revision, operation, destination, payload, now, lifetime);
    }
}
