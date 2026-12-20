package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Extract a visible span and its evidence. No action can be produced here. */
final class ScreenAnswer {
    private static final int I=Pattern.CASE_INSENSITIVE;
    private static final Pattern TIME=Pattern.compile("(?<![\\d:.])(?:noon|midnight|(?:1[0-2]|0?[1-9])(?::[0-5]\\d)? *(?:am|pm)|(?:[01]?\\d|2[0-3]):[0-5]\\d)\\b",I);
    private static final Pattern DAY=Pattern.compile("\\b(?:(?:mon|tues|wednes|thurs|fri|satur|sun)day|today|tomorrow)\\b",I);
    private static final Pattern PLACE=Pattern.compile("\\b(platform|gate|room|terminal|track) *(?:number |#|: *)?([a-z]?\\d{1,4}[a-z]?|[a-z])\\b",I);
    private static final Pattern PRIVATE=Pattern.compile("\\b(?:passcode|pin|otp|password|verification|security code|access code|secret|token|recovery|one.time|cvv)\\b",I);
    private static final Pattern UNCERTAIN=Pattern.compile("\\b(?:not|never|cancelled|canceled|instead|ignore|tentative|maybe|possibly|changed|previously|formerly|rescheduled|delayed|was|originally|before|after|around|approximately|until)\\b",I);
    private final Pattern pattern,relation;
    private final String place;
    final String topic;
    private ScreenAnswer(String name,Pattern p,Pattern r,String place){
        topic=name;pattern=p;relation=r;this.place=place;
    }
    static ScreenAnswer parse(String question){
        String q=ScreenGoal.clean(question);
        if(q.length()>95 || PRIVATE.matcher(q).find() ||
            q.matches(".*\\b(and|then|or|send|call|tap|delete|open|buy|pay|share|post|click|type)\\b.*"))return null;
        Matcher location=Pattern.compile("^(?:(?:which|what) )?(?:the )?(platform|gate|room|terminal|track)(?: number)?(?: .*)?$").matcher(q);
        if(location.matches())return new ScreenAnswer("Location",PLACE,null,location.group(1));
        if(q.matches("(?:(what|which) |the )?(?:day|weekday)( .*)?"))return new ScreenAnswer("Day",DAY,null,null);
        if(!q.matches("(?:(?:what|which|the) )?(?:(?:departure|arrival|start|end) )?time(?: .*)?"))return null;
        String rel=null;
        if(q.matches(".*\\b(?:leave|leaves|depart|departs|departure)\\b.*"))rel="leave|leaves|depart|departs|departure";
        else if(q.matches(".*\\b(?:arrive|arrives|arrival|land|lands)\\b.*"))rel="arrive|arrives|arrival|land|lands";
        else if(q.matches(".*\\b(?:start|starts|begin|begins)\\b.*"))rel="start|starts|begin|begins";
        else if(q.matches(".*\\b(?:end|ends|finish|finishes)\\b.*"))rel="end|ends|finish|finishes";
        return new ScreenAnswer("Time",TIME,rel==null?null:Pattern.compile("\\b(?:"+rel+")\\b",I),null);
    }
    static final class Answer {
        final String value,evidence;
        Answer(String value,String evidence){this.value=value;this.evidence=evidence;}
    }
    Answer extract(Collection<String> lines,String heading){
        Answer best=null;
        for(String line:lines){
            if(line.equals(heading) || line.length()>500 || PRIVATE.matcher(line).find() ||
                line.matches("(?s).*\\p{Cf}.*"))continue;
            for(String sentence:line.split("(?<=[.!?])\\s+|[\\r\\n]+")){
                if(sentence.length()>180 || sentence.endsWith("?") || UNCERTAIN.matcher(sentence).find())continue;
                if(relation!=null && !relation.matcher(sentence).find())continue;
                Matcher span=pattern.matcher(sentence);
                while(span.find()){
                    if(place!=null && !span.group(1).equalsIgnoreCase(place))continue;
                    String value=span.group();
                    if(best!=null && !value.equalsIgnoreCase(best.value))return null;
                    best=new Answer(value,sentence.trim());
                }
            }
        }
        return best;
    }
}
