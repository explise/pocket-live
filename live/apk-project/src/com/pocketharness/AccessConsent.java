package com.pocketharness.live;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.TextView;

/** Versioned agreement to use Accessibility. An Android service binding alone is insufficient. */
final class AccessConsent {
    private static final String VERSION = "accessibility_disclosure_version";
    private static final int CURRENT = 1;

    private AccessConsent() {}

    static boolean granted(Context context) {
        return Hybrid.prefs(context).getInt(VERSION, 0) == CURRENT;
    }

    static boolean accept(Context context) {
        SharedPreferences prefs = Hybrid.prefs(context);
        if (prefs.edit().putInt(VERSION, CURRENT).commit()) return true;
        // A failed disk write may still have changed the in-process preference.
        prefs.edit().remove(VERSION).apply();
        return false;
    }

    static boolean withdraw(Context context) {
        SharedPreferences prefs = Hybrid.prefs(context);
        boolean saved = prefs.edit().remove(VERSION)
            .putBoolean(Hybrid.imageKey(false),false).putBoolean(Hybrid.imageKey(true),false)
            .putBoolean(Hybrid.visualKey(false),false)
            .putBoolean(Hybrid.visualKey(true), false)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        HarnessService.disableAccess();
        return saved;
    }

    static void disclose(Activity activity, TextView status, Runnable proceed) {
        String next = HarnessService.connected()
            ? "If you agree, the floating bar will open."
            : "If you agree, turn on Pocket Live in Android Accessibility settings. Then return and tap Float over apps.";
        AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle("Allow access to other apps?")
            .setMessage("Pocket Live uses Android Accessibility to read the active app, visible text, controls and their positions. This can include private messages.\n\n"
                + "While the floating bar or a requested task is active, it follows screen changes to mark choices, compare items, tap, scroll and enter text for you.\n\n"
                + "With screen sharing enabled, visible text and optionally an image of the active app can go to DeepSeek or OpenCode Go for screen questions. Otherwise screen analysis stays on this device.\n\n"
                + "You can decline and still use basic commands here. Turn access off anytime under Privacy & access.\n\n" + next)
            .setPositiveButton("I agree", (d, i) -> {
                if (accept(activity)) proceed.run();
                else status.setText("Couldn’t save your choice. Access stays off.");
            })
            .setNegativeButton("Not now", null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setAllCaps(false);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setAllCaps(false);
    }
}
