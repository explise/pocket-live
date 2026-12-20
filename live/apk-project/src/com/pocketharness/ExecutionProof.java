package com.pocketharness.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Per-goal actions and read-only evidence. Never include packages or digests in model text. */
final class ExecutionProof {
    private final Set<String> attempted = new HashSet<>();
    private boolean correctionUsed;

    boolean reserve(String tool, String pkg, String term) {
        String key = term.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return attempted.add(tool + ":" + pkg + ":" + key);
    }

    boolean allowCorrection() {
        if (correctionUsed) return false;
        correctionUsed = true;
        return true;
    }

    void reset() {
        attempted.clear();
        correctionUsed = false;
    }

    static boolean sameSource(ScreenFrame prior, ScreenFrame fresh) {
        return prior != null && fresh != null
            && prior.provider.equals(fresh.provider) && prior.consentRevision == fresh.consentRevision
            && prior.window.equals(fresh.window);
    }

    static boolean stable(ScreenFrame prior, ScreenFrame fresh) {
        return sameSource(prior, fresh) && prior.digest.equals(fresh.digest);
    }

    static List<String> matches(ScreenFrame frame, String query) {
        String needle = query.toLowerCase(Locale.ROOT);
        List<String> evidence = new ArrayList<>();
        for (ScreenFrame.Item item : frame.items) {
            if (item.label.toLowerCase(Locale.ROOT).contains(needle))
                evidence.add(item.id + "=" + item.label);
        }
        return evidence;
    }

    static String opened(String app, String page, ScreenFrame fresh) {
        // A launcher intent proves only that the app opened. A page label could be a tab.
        return "opened " + app + " (" + page + ")" +
            (matches(fresh, page).isEmpty() ? " · requested page not visible" : " · matching label visible");
    }
}
