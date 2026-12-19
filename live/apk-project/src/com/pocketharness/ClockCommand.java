package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Standalone clock requests. No guessing missing units or AM/PM. */
final class ClockCommand {
    final int hour, minute, seconds;
    final boolean weekdays;
    final String message;
    private ClockCommand(int h,int m,int s,boolean repeat,String label){
        hour=h; minute=m; seconds=s; weekdays=repeat; message=label;
    }
    private static ClockCommand error(String label){
        return new ClockCommand(-1,0,0,false,label);
    }
    private static final List<String> SMALL=Arrays.asList(
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" "));
    private static final List<String> TENS=Arrays.asList("twenty thirty forty fifty sixty seventy eighty ninety".split(" "));
    static int number(String s){
        if(s.matches("[0-9]{1,5}")) return Integer.parseInt(s);
        int n=SMALL.indexOf(s);
        if(n>=0) return n;
        String[] words=s.split(" ");
        int tens=TENS.indexOf(words[0]);
        if(tens<0 || words.length>2) return -1;
        int units=words.length==1?0:SMALL.indexOf(words[1]);
        return units<0 || units>9 || (words.length==2 && units==0)?-1:10*(tens+2)+units;
    }
    private static final String ALARM="(?:(?:set|create|add) (?:me )?(?:an? |the )?(?:weekday )?alarm|alarm|wake me up)";
    static ClockCommand parse(String raw, Calendar now){
        if(raw.length()>480 || LiveRules.cancelled(raw)) return null;
        String s=raw.trim().toLowerCase(Locale.US).replaceAll("\\s+"," ")
            .replaceFirst("^(?:please |can you |could you )+","").replaceFirst("[.!?]$","")
            .replaceFirst(" please$","").replaceAll("\\b([ap])\\.? ?m\\.?$","$1m")
            .replaceAll("(?<=[a-z])-(?=[a-z])"," ");
        boolean timer=s.matches("(?:(?:set|start|create) (?:a |the )?)?timer\\b.*") ||
            s.matches("(?:set|start|create) (?:a )?.+ timer");
        boolean alarm=s.matches(ALARM+"\\b.*");
        if(!alarm && !timer) return null;
        if(timer || s.startsWith("wake me up in ") || s.matches(ALARM+" in .*")){
            Matcher d=Pattern.compile("(?:(?:set|start|create) (?:a |the )?)?timer (?:for )?(.+?) (seconds?|minutes?|hours?)|(?:set|start|create) (?:a )?(.+?) (seconds?|minutes?|hours?) timer").matcher(s);
            boolean relative=alarm && !timer;
            if(relative) d=Pattern.compile("(?:wake me up|(?:set )?(?:an )?alarm) in (.+?) (seconds?|minutes?|hours?)").matcher(s);
            if(!d.matches()) return error("Try “Start a 20 minute timer”");
            int i=d.group(1)!=null?1:3;
            String unit=d.group(i+1);
            int n=number(d.group(i)), sec=n*(unit.startsWith("hour")?3600:unit.startsWith("minute")?60:1);
            if(sec<=0 || sec>86400) return error("Use 1 second to 24 hours");
            return new ClockCommand(-1,0,sec,false,"Timer · "+n+" "+unit);
        }
        boolean repeat=s.contains(" weekday alarm") || s.endsWith(" on weekdays") || s.endsWith(" every weekday");
        String time=s.replaceFirst("^"+ALARM+" ","").replaceFirst(" (?:on weekdays|every weekday)$","");
        boolean tomorrow=time.matches(".*\\btomorrow\\b.*");
        boolean today=time.matches(".*\\btoday\\b.*");
        time=time.replaceFirst("^(?:for |at )?","").replaceFirst("^(?:today|tomorrow) (?:at )?| (?:today|tomorrow)$","")
            .replaceFirst("([ap])\\.? ?m\\.?$","$1m");
        if((repeat && (today || tomorrow)) || (today && tomorrow)) return error("Use one date or weekdays");
        if(time.equals("noon")) time="12pm";
        if(time.equals("midnight")) time="12am";
        Matcher t=Pattern.compile("([a-z]+|[0-9]{1,2})(?::([0-9]{2})| ((?:oh |zero )?[a-z]+(?: [a-z]+)?|[0-9]{2}))? ?(am|pm)").matcher(time);
        int h,m;
        if(t.matches()){
            h=number(t.group(1));
            String minutes=t.group(2)!=null?t.group(2):t.group(3);
            m=minutes==null?0:number(minutes.replaceFirst("^(oh|zero) ",""));
            if(h<1 || h>12 || m<0 || m>59) return error("Try “Set an alarm for 7:30 AM”");
            h=h%12+(t.group(4).equals("pm")?12:0);
        } else if(time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")){
            h=Integer.parseInt(time.substring(0,2)); m=Integer.parseInt(time.substring(3));
        } else return error("Include AM or PM, like 7 AM");
        // Android SET_ALARM has no one-off date. Only dispatch the next occurrence.
        int delta=h*60+m-now.get(Calendar.HOUR_OF_DAY)*60-now.get(Calendar.MINUTE);
        if(tomorrow && delta>=0) return error("Clock would ring today. Choose the date in Clock.");
        if(today && delta<=0) return error("That time has passed");
        if(delta==0 && !repeat) return error("Choose a different minute");
        return new ClockCommand(h,m,0,repeat,String.format(Locale.US,"%s · %d:%02d %s",
            repeat?"Weekdays":delta<0?"Tomorrow":"Today",h%12==0?12:h%12,m,h>=12?"PM":"AM"));
    }
}
