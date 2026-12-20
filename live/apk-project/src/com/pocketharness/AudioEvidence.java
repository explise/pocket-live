package com.pocketharness.live;

import java.util.Calendar;
import java.util.regex.Pattern;

/** Keep dictated content and all timed, numerical and multi-step requests on the open decoder. */
final class AudioEvidence {
    private static final Pattern TOPIC=Pattern.compile("\\b(volume|speakers?|speakerphone|sound|audio|music)\\b");
    private static final Pattern EXCLUDE=Pattern.compile("\\b(?:and|then|or|after|before|until|for|when|later|every|in|minutes?|hours?|seconds?|to mute|by|percent|settings?|time|alarms?|mic|microphone|ringer|vibrate|calls?|phone call|notifications?|open|play|search|type|write|tell|send|read|say|text|tap|click|what|why|how|who|where|which|unmute|un mute|quiet|silently|zero|one|two|three|four|five|six|seven|eight|nine|ten)\\b|[0-9]");
    static boolean needsCheck(String text){
        if(text.length()>85 || LiveRules.cancelled(text) || EXCLUDE.matcher(text).find())return false;
        if(!TOPIC.matcher(text).find())return false;
        PhoneCommand direct=PhoneCommand.parse(text,Calendar.getInstance());
        return direct==null || direct.kind.matches("up|down|mute");
    }
    private static boolean has(String words,String choices){
        return words.matches(".*\\b(?:"+choices+")\\b.*");
    }
    static String resolve(String raw,String candidate,double confidence){
        if(!needsCheck(raw) || confidence<.70 || !Double.isFinite(confidence) ||
            candidate.contains("[unk]") || LiveRules.cancelled(candidate) || !TOPIC.matcher(candidate).find())return raw;
        Calendar now=Calendar.getInstance();
        PhoneCommand check=PhoneCommand.parse(candidate,now);
        if(check==null || !check.kind.matches("up|down|mute"))return raw;
        PhoneCommand direct=PhoneCommand.parse(raw,now);
        if(direct!=null){
            if(!check.kind.equals(direct.kind) && confidence>=.85)return "";
            return raw;
        }
        if(!raw.matches("(?:(?:please|can you|could you|plus) )?(?:turn|shut|raise|raised|increase|increased|reduce|reduced|lower|lowered|decrease|decreased|slow|silence|mute|speaker|volume|sound|audio) .+"))return raw;
        boolean up=has(raw,"up|raise|raised|increase|increased|louder");
        boolean down=has(raw,"down|lower|lowered|reduce|reduced|decrease|decreased|softer|quieter");
        boolean mute=has(raw,"mute|silence|off|shut down");
        if(check.kind.equals("mute"))return mute && !up && confidence>=.85?candidate:raw;
        if(mute || (up && down))return raw;
        boolean increase=check.kind.equals("up");
        if(increase?down:up)return raw;
        // A recovered direction needs independent evidence in the first transcript.
        if((increase?up:down) && has(raw,"volume|audio|sound|speakers?|speakerphone|music"))return candidate;
        return raw;
    }
}
