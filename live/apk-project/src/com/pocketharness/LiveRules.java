package com.pocketharness.live;

import java.util.Locale;

/** Validate automatic actions and invalidate pending callbacks on cancellation. */
final class LiveRules {
    private volatile int generation;
    int reset() { return ++generation; }
    boolean current(int token) { return generation == token; }

    static boolean cancelled(String text) {
        String s=text.trim().toLowerCase(Locale.ROOT).replace('’','\'');
        return s.isEmpty() || s.matches("(?s).*\\b(do not|don't|dont|don t|never|not|no|instead|actually|wait|cancel|stop|unless|if|without|except|what happens|should i|would it|how do i|how can i)\\b.*")
            || s.matches("(?s).*[;\\r\\n].*");
    }

    static boolean finalSpeech(String text) {
        return text!=null && !text.trim().isEmpty();
    }

    static boolean systemPrompt(String target) {
        return target.startsWith("com.android.permissioncontroller / ") ||
            target.startsWith("com.google.android.permissioncontroller / ") ||
            target.startsWith("com.android.packageinstaller / ") ||
            target.startsWith("com.google.android.packageinstaller / ");
    }

    static boolean manual(String label) {
        return label.trim().toLowerCase(Locale.ROOT).matches(
            "(?s)(send|pay|buy|purchase|transfer|place order|delete|erase|remove account|allow|grant|install|uninstall|subscribe|confirm payment|factory reset|checkout|post|publish|accept|authorize|approve|submit|call|share|sign in|log in|sign out)\\b.*");
    }

    static boolean listControls(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.?!]+$","")
            .matches("what can i tap( here)?|what (buttons|options|controls) (are there|are visible|do i have)|(?:show|list|name) (?:the |my |visible )?(buttons|options|controls)");
    }
    static boolean endTalk(String text) {
        return text.trim().toLowerCase(Locale.ROOT).matches("(stop|cancel|stop listening|that's all|that’s all)[.!]?");
    }

    static String pointLabel(String text) {
        String s=text.trim().replaceFirst("[?!.]+$","").trim();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "(?i)^(?:where is|where’s|where's|point to|highlight) +(.+)$|^show me where +(.+) +is$").matcher(s);
        if (!m.matches()) return "";
        return (m.group(1)!=null?m.group(1):m.group(2)).trim().replaceFirst("(?i)^(?:the +)?(.+) +(button|option|tab)$","$1");
    }

    static boolean referent(String label) {
        return label.toLowerCase(Locale.ROOT).matches("it|that|that one|the same one|the other one|the other");
    }

    static String requestedLabel(String text) {
        String s=text.trim().replaceFirst("(?i)^please +","").replaceFirst("[.!]$","").replaceFirst("(?i) +please$","");
        String label=s.replaceFirst("(?i)^(?:tap|click|select|press|choose) +(?:on +)?","");
        if (label.equals(s)) return s.matches("(?i)open (it|that|that one|the other one)") ? s.substring(5) : "";
        return label.trim().replaceFirst("(?i)^(?:the +)?(.+) +(button|option|tab|theme)$","$1");
    }

    static String local(String text) {
        String s = text.trim().toLowerCase(Locale.US)
                .replaceFirst("[.!?]+$", "").trim()
                .replaceFirst("^please +", "").replaceFirst(" +please$", "")
                .replaceFirst("^(launch|start) +", "open ");
        if (s.equals("go home")) return "home";
        if (s.equals("go back")) return "back";
        if (s.equals("scroll up")) return "swipe down";
        if (s.equals("scroll down")) return "swipe up";
        if (s.matches("home|back|swipe (up|down)")) return s;
        if (s.matches("open (it|that|that one|the other one)")) return "";
        if (s.matches("open [\\p{L}0-9 ._-]{1,45}") &&
            !s.matches(".*\\b(and|then|to|with|for)\\b.*")) return s;
        return "";
    }

    static boolean allowed(String s, int nodes) {
        if (s.matches("click #[1-9][0-9]?"))
            return Integer.parseInt(s.substring(7)) <= nodes;
        return s.matches("home|back|swipe (up|down)|open [\\p{L}0-9 ._-]{1,45}|type [^\\p{C}]{1,120}");
    }
}
