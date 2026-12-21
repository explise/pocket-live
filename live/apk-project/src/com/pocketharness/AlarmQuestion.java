package com.pocketharness.live;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One short-lived clarification. Only a time can change across turns. */
final class AlarmQuestion {
    private static final Pattern LABEL=Pattern.compile("(?i) (?:called|named|labelled|labeled) ([\\p{L}0-9 '-]{1,48})$");
    private static final Pattern DAYS=Pattern.compile(" (on weekdays|every weekday|on weekends|every weekend|daily|every day)$");
    private static final Pattern PREFIX=Pattern.compile("^(?:(?:(?:set|create|add) (?:me )?(?:an? |the )?(?:(?:weekday|weekend|daily) )?alarm|alarm|wake me(?: up)?) (?:for |at )?)");
    private String prefix,time,days,label;
    private long until;
    boolean pending(){return time!=null;}
    void clear(){prefix=time=days=label=null;until=0;}

    boolean offer(String text,Calendar now,long at){
        clear();
        if(text==null || text.length()>180 || LiveRules.cancelled(text))return false;
        String clean=text.trim().replaceFirst("[.!?]$","").replaceAll(" +"," ");
        Matcher name=LABEL.matcher(clean);
        String tag="";
        if(name.find()){tag=name.group(1);clean=clean.substring(0,name.start());}
        clean=clean.toLowerCase(Locale.US).replaceFirst("^(?:please |can you |could you )+","");
        Matcher pre=PREFIX.matcher(clean);
        if(!pre.find())return false;
        ClockCommand parsed=ClockCommand.parse(clean,now);
        if(parsed==null || parsed.hour>=0 || parsed.seconds>0)return false;
        String clock=clean.substring(pre.end());
        Matcher repeat=DAYS.matcher(clock);
        String suffix="";
        if(repeat.find()){suffix=repeat.group();clock=clock.substring(0,repeat.start());}
        String value=clock.replaceFirst(" (?:in the )?(?:morning|evening|afternoon)$","")
            .replaceFirst(" ?[ap]\\.? ?m\\.?$","").trim();
        if(clock.equals(value) && !parsed.message.startsWith("Include AM"))return false;
        if(!value.matches("[a-z0-9 :'-]{1,35}") || value.matches(".*\\b(in|today|tomorrow|and|then|noon|midnight)\\b.*"))return false;
        ClockCommand am=ClockCommand.parse(pre.group()+value+" am"+suffix,now);
        ClockCommand pm=ClockCommand.parse(pre.group()+value+" pm"+suffix,now);
        if(am==null || pm==null || am.hour<0 && pm.hour<0)return false;
        prefix=pre.group();time=value;days=suffix;label=tag;until=at+60000;
        return true;
    }
    String prompt(){return "Did you mean "+time+" AM or PM?";}
    ClockCommand take(String raw,Calendar now,long at){
        if(!pending())return null;
        String stamp=time,request=prefix,schedule=days,tag=label;
        boolean expired=at>=until;
        clear();
        if(expired || raw==null)return null;
        String s=raw.toLowerCase(Locale.US).trim().replaceFirst("[.!?]$","")
            .replaceFirst("^(?:no,? )?(?:actually |make it |i meant )","")
            .replaceFirst("^(?:in the )?morning$","am")
            .replaceFirst("^(?:in the )?(evening|afternoon)$","pm")
            .replaceFirst("^([ap])\\.? ?m$","$1m");
        if(LiveRules.cancelled(s))return null;
        if(s.equals("am") || s.equals("pm"))s=stamp+" "+s;
        if(!s.matches("[a-z0-9 :'-]{1,40}") || s.matches(".*\\b(in|daily|today|tomorrow|weekdays?|weekends?|every)\\b.*"))return null;
        ClockCommand result=ClockCommand.parse(request+s+schedule,now);
        return result!=null && result.hour>=0?result.named(tag):null;
    }
}
