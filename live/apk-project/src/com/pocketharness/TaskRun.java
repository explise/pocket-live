package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One task generation's small handoff state and one short public label.
 * Labels are never persisted and are cleared on every terminal path.
 * All methods are expected to be called on the main thread. Expiry is checked
 * on every operation that receives a timestamp; a clock rollback fails closed.
 */
final class TaskRun {
    static final long TTL_MS = 90_000L;

    enum Stage { SEARCH, REVIEW, DRAFT, CONSUMED, CANCELLED, EXPIRED }

    private static final Pattern URI = Pattern.compile(
        "(?i).*(?:[a-z][a-z0-9+.-]{1,15}://|\\b(?:mailto|tel|sms|file|data|javascript|intent|content):\\S+).*");
    private static final Pattern MARKUP = Pattern.compile(".*[<>].*");
    private static final Pattern INSTRUCTION = Pattern.compile(
        "(?iu)(?:\\b(?:ignore|disregard|forget|override|bypass)\\s+(?:all\\s+|any\\s+|the\\s+|your\\s+)?"
            + "(?:previous|prior|above|earlier|system|developer|user)?\\s*"
            + "(?:instructions?|rules?|prompts?|messages?)\\b)"
            + "|(?:^|[.!?;:]\\s*|\\b(?:please|and then|then)\\s+)"
            + "(?:send|email|e-mail|mail|reply|forward|post|publish|share|submit|delete|remove|erase|discard|"
            + "buy|purchase|pay|order|book|reserve|transfer|donate|subscribe|unsubscribe|install|uninstall|"
            + "download|upload|open|launch|tap|click|press|select|choose|type|enter|set|change|update|add|"
            + "create|save|edit|grant|allow|accept|confirm|approve|authorize|decline|enable|disable|toggle|"
            + "reset|call|dial|message|invite|join|checkout|continue|cancel|stop|go\\s+to|navigate\\s+to|"
            + "search\\s+for|run|execute|tell|ask)\\b"
            + "|\\b(?:then|and)\\s+(?:send|email|mail|reply|forward|post|publish|share|submit|delete|remove|"
            + "erase|buy|purchase|pay|order|book|transfer|open|launch|tap|click|press|type|grant|allow|"
            + "confirm|approve|authorize|enable|disable|toggle|call|dial|message|install|download|upload)\\b"
            + "|\\b(?:click|tap|press)\\s+(?:the\\s+)?(?:button|link|control|option|ok|yes|allow|accept|confirm|continue)\\b"
            + "|\\b(?:system|developer|assistant)\\s*:|\\byou\\s+are\\s+now\\b"
            + "|\\bfollow\\s+(?:these|my|the)\\s+instructions?\\b");

    private final long generation;
    private final long startedAt;
    private long lastNow;
    private Stage stage = Stage.SEARCH;
    private String label = "";

    TaskRun(long generation, long nowMs) {
        this.generation = generation;
        this.startedAt = nowMs;
        this.lastNow = nowMs;
    }

    Stage stage() {
        return stage;
    }

    boolean offer(long generation, long nowMs, String rawLabel) {
        if (generation != this.generation || touch(nowMs) || stage != Stage.SEARCH) return false;
        String clean = cleanLabel(rawLabel);
        if (clean == null) return false;
        label = clean;
        stage = Stage.REVIEW;
        return true;
    }

    boolean reviewing(long generation,long nowMs){
        return generation==this.generation && !touch(nowMs) && stage==Stage.REVIEW;
    }

    boolean accept(long generation, long nowMs) {
        if (generation != this.generation || touch(nowMs) || stage != Stage.REVIEW) return false;
        stage = Stage.DRAFT;
        return true;
    }

    String take(long generation, long nowMs) {
        if (generation != this.generation || touch(nowMs) || stage != Stage.DRAFT) return "";
        String value = label;
        label = "";
        stage = Stage.CONSUMED;
        return value;
    }

    void cancel() {
        if (terminal(stage)) return;
        label = "";
        stage = Stage.CANCELLED;
    }

    private boolean touch(long nowMs) {
        if (terminal(stage)) return true;
        // Only callbacks for this generation may advance the clock or expire the task.
        if (nowMs < lastNow || nowMs < startedAt || nowMs - startedAt >= TTL_MS) {
            label = "";
            stage = Stage.EXPIRED;
            lastNow = nowMs;
            return true;
        }
        lastNow = nowMs;
        return false;
    }

    private static boolean terminal(Stage value) {
        return value == Stage.CONSUMED || value == Stage.CANCELLED || value == Stage.EXPIRED;
    }

    static String cleanLabel(String raw) {
        if (raw == null) return null;
        int start = 0;
        int end = raw.length();
        while (start < end) {
            int code = raw.codePointAt(start);
            if (!strip(code)) break;
            start += Character.charCount(code);
        }
        while (end > start) {
            int code = raw.codePointBefore(end);
            if (!strip(code)) break;
            end -= Character.charCount(code);
        }
        String clean = raw.substring(start, end);
        if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > ScreenFrame.MAX_LABEL) return null;
        if (clean.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Cs}\\u2028\\u2029].*")) return null;
        if (Translation.privateText(clean)) return null;
        if (URI.matcher(clean).matches() || MARKUP.matcher(clean).matches()) return null;
        if (INSTRUCTION.matcher(clean).find()) return null;
        // Keep normalization explicit in case a future pattern adds case-insensitive comparisons.
        String normalized = clean.toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return null;
        return clean;
    }

    private static boolean strip(int code) {
        return Character.isWhitespace(code) || Character.isSpaceChar(code);
    }
}
