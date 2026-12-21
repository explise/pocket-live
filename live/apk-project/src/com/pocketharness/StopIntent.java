package com.pocketharness.live;

import java.util.regex.Pattern;

/** Pure-Java exact stop phrases safe to act on before normal routing. */
final class StopIntent {
    private static final Pattern STOP=Pattern.compile(
        "(?i)^(?:stop|stop it|stop that|halt|cancel|cancel that|abort|forget it|never ?mind|nevermind)(?: please)?[.!]?$");
    private static final Pattern LISTEN=Pattern.compile(
        "(?i)^(?:stop|cancel) (?:listening|talking|speaking)[.!]?$");

    static boolean matches(String text) {
        if(text==null)return false;
        String t=text.trim().replaceAll("\\s+"," ");
        return !t.isEmpty() && t.length()<=48
            && (STOP.matcher(t).matches() || LISTEN.matcher(t).matches());
    }
}
