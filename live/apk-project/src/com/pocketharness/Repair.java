package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.*;

/**
 * Resolve one explicit self-correction before parsing a proposal.
 * Empty output means abstain. This code must never invoke device actions.
 */
final class Repair {
    private static final Pattern CONTENT=Pattern.compile("(?i)^(?:(?:hey |please |can you |could you )*)(?:send (?!a reminder )|text |message |tell (?!me )|take (?:a )?note|make (?:a )?note|note |note:|write |jot |save (?:a )?note|remind |search |google |play )");
    private static final Pattern ABORT=Pattern.compile("(?i)\\b(?:forget (?:it|that)|never ?mind|cancel (?:that|this|the request)|scratch that|do nothing|ignore (?:it|that)|don't|do not|wait[, ]+stop|actually[, ]+stop|leave it alone)[.!?, ]*$");
    private static final Pattern MARK=Pattern.compile("(?i)[, ]+(?:(?:wait|no|sorry|actually)[, ]+)?(?:i mean|i meant|make (?:that|it)|change (?:that|it) to|correction|scratch that|instead|on second thought)[, ]+");
    private static final Pattern ORAL=Pattern.compile("(?i)[, ]+(?:no|sorry|actually|wait)[, ]+");
    private static final Pattern ACTION=Pattern.compile("(?i)^(?:please |can you |could you |i want |i need )?(?:set|wake|start|make|take|place|call|ring|enable|disable|switch|play|open|text|write|turn|launch|cancel|dial|give|put|remind|send|dim|show|pause|navigate|stop|search)\\b");
    private static final Pattern TIME=Pattern.compile("(?i)^(?:at |for )?((?:\\d{1,2}(?::[0-5]\\d)?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?: ?[ap]\\.?m\\.?)?(?: tomorrow)?(?: morning| afternoon| evening| tonight)?)$");
    private static final Pattern DURATION=Pattern.compile("(?i)^(?:for )?([\\w -]{1,35} ?(?:hrs?|hours?|mins?|minutes?|secs?|seconds?))$");
    private static final Pattern PERCENT=Pattern.compile("(?i)^(?:to )?([\\w -]{1,25}?)(?: ?%| percent)?$");

    static boolean containsMarker(String text){
        return MARK.matcher(text).find()||ORAL.matcher(text).find()||ABORT.matcher(text).find();
    }
    static String resolve(String raw){
        String q=raw.trim();
        if(q.length()>512||q.isEmpty())return "";
        if(CONTENT.matcher(q).find())return q;
        if(Formats.negative(q)||ABORT.matcher(q).find())return "";
        Matcher m=MARK.matcher(q);
        boolean full=m.find();
        if(!full){
            m=ORAL.matcher(q);
            if(!m.find())return q;
        }
        String before=q.substring(0,m.start()).trim(),after=q.substring(m.end()).trim().replaceFirst("[.!?]+$","");
        if(before.isEmpty()||after.isEmpty())return q;
        String cue=m.group().trim().toLowerCase(Locale.ROOT);
        if(!full && !ACTION.matcher(before).find() && !before.matches("(?i).*\\b(?:volume|brightness|timer|alarm|wifi|bluetooth)\\b.*"))return q;
        if((cue.equals("make it")||cue.equals("instead")) &&
            !ACTION.matcher(before).find() && !q.contains(","))return q;
        if(m.find())return "";
        if(Formats.negative(after)||ABORT.matcher(after).find()||after.matches("(?i).*(?:\\b(?:not|never|forget|wait|unless|without)\\b|[;\"\\n]).*"))return "";
        if(before.matches("(?i).*\\b(?:says?|said|wrote|example|pretend|explain|if|could i)\\b.*"))return "";
        if(after.toLowerCase(Locale.ROOT).startsWith("of ") && q.toLowerCase(Locale.ROOT).contains(" instead of "))return before;
        if(!full && !after.matches("(?i)(?:i meant |make (?:that|it) |(?:leave|turn|keep|switch) (?:it )?(?:on|off)|(?:[a-z]+|[0-9:]+)(?: [a-z]+){0,3})"))return q;
        if(ACTION.matcher(after).find())return after;
        String topic=before.toLowerCase(Locale.ROOT);
        if(topic.matches(".*\\b(?:timer|countdown|count down)\\b.*")){
            Matcher t=DURATION.matcher(after);
            if(t.matches()&&Values.digits(t.group(1)).matches("\\d+ *(?:h(?:ou)?rs?|m(?:in(?:ute)?)?s?|s(?:ec(?:ond)?)?s?)"))
                return "Set a timer for "+t.group(1);
        }
        if(topic.matches(".*\\b(?:alarm|wake|wakeup)\\b.*")){
            Matcher t=TIME.matcher(after);
            if(t.matches()&&Values.clock(t.group(1))!=null)return "Set an alarm for "+t.group(1);
        }
        if(topic.matches(".*\\b(?:brightness|volume)\\b.*")){
            Matcher t=PERCENT.matcher(after);
            if(t.matches()&&Values.digits(t.group(1)).trim().matches("\\d{1,3}"))
                return "Set "+(topic.contains("brightness")?"brightness":"volume")+" to "+t.group(1).trim()+" percent";
        }
        if(topic.matches(".*\\b(?:wi-?fi|bluetooth|torch|flashlight)\\b.*")&&
           after.matches("(?i)(?:(?:leave|keep|turn|switch) (?:it )?)?(?:on|off)")){
            String noun=topic.contains("bluetooth")?"bluetooth":(topic.contains("wifi")||topic.contains("wi-fi"))?"wifi":"flashlight";
            return "Turn "+noun+(after.toLowerCase(Locale.ROOT).endsWith("on")?" on":" off");
        }
        if(full&&topic.matches("^(?:please )?(?:dial|ring|call|open|launch) .+")&&
           after.matches("[\\p{L}][\\p{L} .'-]{0,40}")&&!after.matches("(?i).*\\b(?:up|down|off|on|back|now|later|instead|somebody|another|someone)\\b.*"))
            return (topic.matches(".*\\b(?:open|launch)\\b.*")?"Open ":"Call ")+after;
        // Only explicit correction markers may introduce an entirely new clause.
        return full?after:q;
    }
}
