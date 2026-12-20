package com.pocketharness.live;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Local opt-in handoff. Only a rendered, accessibility-verified selection can be pinned. */
final class LocalRecall {
    private final RecallSlot slot = new RecallSlot();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable expiry = this::scheduleExpiry;
    private GoCredential.Binding binding;

    private void scheduleExpiry() {
        timer.removeCallbacks(expiry);
        long now = SystemClock.elapsedRealtime();
        long due = slot.nextExpiry(now);
        if (due == 0) binding = null;
        else timer.postDelayed(expiry, due - now);
    }

    void confirmed(HarnessService service, String label, long now) {
        forgetPending();
        if (!GoCredential.current(Hybrid.prefs(service), binding)) clear();
        if (label == null || Hybrid.sensitive(label) || LiveRules.manual(label)
                || !Hybrid.visualAllowed(service)) return;
        String window = ScreenCapture.activeWindow(service);
        if (ScreenCapture.unsafeWindow(service, window) != null) return;
        binding = GoCredential.binding(Hybrid.prefs(service));
        slot.confirmed(label, window, now);
        scheduleExpiry();
    }

    void forgetPending() { slot.forgetPending(); scheduleExpiry(); }
    void clear() { timer.removeCallbacks(expiry); slot.clear(); binding = null; }

    boolean matches(String text) { return RecallSlot.command(text) != RecallSlot.Command.NONE; }

    void handle(HarnessService service, LivePanel panel, String text, boolean spoken, long now) {
        RecallSlot.Command command = RecallSlot.command(text);
        if (command == RecallSlot.Command.FORGET) {
            clear();
            panel.sessionIdle("Saved selection cleared.");
            return;
        }
        if (command == RecallSlot.Command.UNSUPPORTED) {
            panel.sessionIdle("Say “Show my saved selection” or “Draft an email from my saved selection”.");
            return;
        }
        if (!GoCredential.current(Hybrid.prefs(service), binding) || !Hybrid.visualAllowed(service)) {
            clear();
            panel.sessionIdle("Select a row first, then say “Remember this selection”.");
            return;
        }
        String window = ScreenCapture.activeWindow(service);
        if (ScreenCapture.unsafeWindow(service, window) != null) {
            clear();
            panel.sessionIdle("Open an unlocked app and select the item again.");
            return;
        }
        if (command == RecallSlot.Command.SAVE) {
            boolean saved = slot.save(window, now);
            scheduleExpiry();
            panel.sessionIdle(saved ? "Saved for two minutes. Say “Draft an email from my saved selection”."
                : "Select the row again before saving it.");
            return;
        }
        String value = slot.read(now);
        if (value == null) {
            panel.sessionIdle("Select a row first, then say “Remember this selection”.");
        } else if (command == RecallSlot.Command.SHOW) {
            panel.sessionIdle("Saved selection · " + value);
        } else if (command == RecallSlot.Command.DRAFT) {
            try {
                DraftActivity.launchReview(service, "", "Saved selection", value, spoken);
                panel.sessionIdle("");
            } catch (android.content.ActivityNotFoundException | SecurityException blocked) {
                panel.sessionIdle("Couldn’t open the draft. Your selection is still saved.");
            }
        }
    }
}
