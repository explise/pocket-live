package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.Pattern;

/** One verified label per Live session. No files, clipboard, nodes, app actions or remote context. */
final class RecallSlot {
    static final long CONFIRM_MS = 30_000L, SAVED_MS = 120_000L;
    enum Command { NONE, SAVE, SHOW, DRAFT, FORGET, UNSUPPORTED }

    private static final String SAVED = "(?:(?:the|my|that) )?(?:saved|remembered) (?:selection|choice|item)";
    private static final Pattern SAVE = Pattern.compile(
        "(?:remember|save) (?:(?:my |the |this |that )?(?:selection|choice|selected item)|what i (?:picked|selected|chose))");
    private static final Pattern FORGET = Pattern.compile(
        "(?:forget|clear|discard) (?:" + SAVED + "|(?:this |my |the )?(?:choice|selection|memory)|what i (?:picked|selected|chose))");
    private static final Pattern SHOW = Pattern.compile("(?:show(?: me)?|recall|what(?:'s| is)) " + SAVED);
    private static final Pattern DRAFT = Pattern.compile(
        "(?:draft|compose|write) (?:an? )?(?:e-?mail|mail) (?:from|using|with) " + SAVED);
    private static final Pattern RESERVED = Pattern.compile(
        "\\b(?:(?:saved|remembered) (?:choice|selection|item)|(?:remember|forget|clear|save) (?:my |this |the |that )?(?:selection|choice|selected item))\\b");
    private static final Pattern PRIVATE = Pattern.compile(
        "(?i)@|https?://|[\\p{Cc}\\p{Cf}]|(?:\\d[ ()+.-]*){7,}|\\b(?:otp|passcode|password|token|pin|cvv|secret|recovery code|verification code)\\b");

    static Command command(String raw) {
        if (raw == null) return Command.NONE;
        String text = raw.trim().toLowerCase(Locale.ROOT).replace('’','\'')
            .replaceFirst("[.?!]+$", "").replaceAll(" +", " ")
            .replaceFirst("^(?:please,? |can you |could you )", "");
        if (FORGET.matcher(text).matches()) return Command.FORGET;
        if (SAVE.matcher(text).matches()) return Command.SAVE;
        if (SHOW.matcher(text).matches()) return Command.SHOW;
        if (DRAFT.matcher(text).matches()) return Command.DRAFT;
        return RESERVED.matcher(text).find() ? Command.UNSUPPORTED : Command.NONE;
    }

    private String pending, window, saved;
    private long pendingUntil, savedUntil;

    void confirmed(String label, String sourceWindow, long now) {
        forgetPending();
        if (sourceWindow == null || sourceWindow.isEmpty() || label == null || label.trim().isEmpty()
                || label.length() > 200 || PRIVATE.matcher(label).find()) return;
        pending = label.trim();
        window = sourceWindow;
        pendingUntil = now + CONFIRM_MS;
    }

    boolean save(String sourceWindow, long now) {
        expire(now);
        boolean valid = pending != null && window.equals(sourceWindow);
        // A failed replacement must not silently leave the previous choice ready for a draft.
        saved = valid ? pending : null;
        savedUntil = valid ? now + SAVED_MS : 0;
        forgetPending();
        return valid;
    }

    String read(long now) { expire(now); return saved; }

    long nextExpiry(long now) {
        expire(now);
        if (pending == null) return savedUntil;
        return saved == null ? pendingUntil : Math.min(pendingUntil, savedUntil);
    }

    private void expire(long now) {
        if (now >= pendingUntil) forgetPending();
        if (now >= savedUntil) { saved = null; savedUntil = 0; }
    }

    void forgetPending() { pending = window = null; pendingUntil = 0; }
    void clear() { forgetPending(); saved = null; savedUntil = 0; }
}
