package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Standalone clock requests. No guessing missing units or AM/PM. */
final class ClockCommand {
    final int hour, minute, seconds;
    enum Schedule { ONCE, WEEKDAYS, WEEKENDS, DAILY }
    final Schedule schedule;
    final String message, label;
    ClockCommand named(String name){return new ClockCommand(hour,minute,seconds,schedule,message,name);}
    private ClockCommand(int h,int m,int s,Schedule days,String label){
        this(h,m,s,days,label,"");
    }
    private ClockCommand(int h,int m,int s,Schedule days,String message,String name){
        hour=h; minute=m; seconds=s; schedule=days; this.message=message;label=name;
    }
    private static ClockCommand error(String label){
        return new ClockCommand(-1,0,0,Schedule.ONCE,label);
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
    private static final String ALARM="(?:(?:set|create|add) (?:me )?(?:an? |the )?(?:(?:weekday|weekend|daily) )?alarm|alarm|wake me(?: up)?)";
    private static final Pattern PART=Pattern.compile("([a-z]+(?: [a-z]+)?|[0-9]{1,5}) (hours?|minutes?|seconds?)\\b");
    static int duration(String value){
        value=value.replaceAll("(?<=\\d)-(?=hour|minute|second)"," ")
            .replaceFirst("^(?:half an hour|half hour|an? half hour)\\b","30 minutes")
            .replaceFirst("^(?:a )?quarter (?:of )?an hour\\b","15 minutes")
            .replaceFirst("^(an|one|[2-9]|two|three|four|five|six|seven|eight|nine) and a half hours?$","$1 hours 30 minutes")
            .replaceFirst("^(an? hour|one hour) and a half$","1 hour 30 minutes")
            .replaceFirst("^(a minute|one minute) and a half$","1 minute 30 seconds");
        int total=0, previous=3601;
        while(!value.isEmpty()){
            Matcher part=PART.matcher(value);
            if(!part.lookingAt())return -1;
            String amount=part.group(1), unit=part.group(2);
            int n=amount.matches("an?")?1:number(amount);
            int scale=unit.startsWith("hour")?3600:unit.startsWith("minute")?60:1;
            if(n<=0 || scale>=previous || (previous<3601 && n>=60))return -1;
            total+=n*scale;
            if(total>86400)return -1;
            previous=scale;
            value=value.substring(part.end());
            if(value.isEmpty())break;
            if(!value.startsWith(" "))return -1;
            value=value.replaceFirst("^ (?:and )?","");
            if(value.isEmpty())return -1;
        }
        return total;
    }
    private static String length(int seconds){
        StringBuilder label=new StringBuilder("Timer ·");
        if(seconds>=3600)label.append(" ").append(seconds/3600).append(" hr");
        if(seconds/60%60>0)label.append(" ").append(seconds/60%60).append(" min");
        if(seconds%60>0)label.append(" ").append(seconds%60).append(" sec");
        return label.toString();
    }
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
        if(timer || s.matches(ALARM+" in .*")){
            Matcher d=Pattern.compile("(?:(?:set|start|create) (?:a |the )?)?timer (?:for )?(.+)|(?:set|start|create) (.+) timer").matcher(s);
            if(!timer)d=Pattern.compile("(?:wake me(?: up)?|(?:set )?(?:an )?alarm) in (.+)").matcher(s);
            if(!d.matches()) return error("Try “Start a 20 minute timer”");
            int sec=duration(d.group(1)!=null?d.group(1):d.group(2).replaceFirst("^a (?!(?:minute|second|hour|half|quarter)\\b)",""));
            if(sec<=0)return error("Try “Start a timer for 5 minutes and 30 seconds”");
            return new ClockCommand(-1,0,sec,Schedule.ONCE,length(sec));
        }
        Schedule days=s.contains(" weekday alarm")?Schedule.WEEKDAYS:
            s.contains(" weekend alarm")?Schedule.WEEKENDS:s.contains(" daily alarm")?Schedule.DAILY:Schedule.ONCE;
        String time=s.replaceFirst("^"+ALARM+" ","");
        Matcher schedule=Pattern.compile(" (on weekdays|every weekday|on weekends|every weekend|daily|every day)$").matcher(time);
        if(schedule.find()){
            if(days!=Schedule.ONCE)return error("Use one repeat schedule");
            String rule=schedule.group(1);
            days=rule.contains("weekday")?Schedule.WEEKDAYS:rule.contains("weekend")?Schedule.WEEKENDS:Schedule.DAILY;
            time=time.substring(0,schedule.start());
        }
        boolean repeat=days!=Schedule.ONCE;
        boolean tomorrow=time.matches(".*\\btomorrow\\b.*");
        boolean today=time.matches(".*\\btoday\\b.*");
        time=time.replaceFirst("^(?:for |at )?","");
        if(time.matches(".*\\b(?:morning|evening|afternoon)\\b.*") && time.matches(".*\\b(?:twelve|12)\\b.*"))
            return error("Use noon or midnight for 12");
        Matcher prefix=Pattern.compile("^(?:today|tomorrow) (morning|afternoon|evening) at (.+)$").matcher(time);
        if(prefix.matches())time=prefix.group(2)+" in the "+prefix.group(1);
        else time=time.replaceFirst(" (?:today|tomorrow) (morning|afternoon|evening)$"," in the $1")
            .replaceFirst("^(?:today|tomorrow) (?:at )?| (?:today|tomorrow)$","");
        Matcher period=Pattern.compile("^(.+) in the (morning|afternoon|evening)$").matcher(time);
        if(period.matches()){
            String expected=period.group(2).equals("morning")?"am":"pm";
            time=period.group(1).replaceFirst("([ap])\\.? ?m\\.?$","$1m");
            if(!time.endsWith(expected))time+=" "+expected;
        }
        time=time.replaceFirst("([ap])\\.? ?m\\.?$","$1m")
            .replaceFirst("^([a-z]+|[0-9]{1,2}) o['’]?clock (am|pm)$","$1 $2")
            .replaceFirst("^half past ([a-z]+|[0-9]+) ?(am|pm)$","$1:30 $2")
            .replaceFirst("^(?:a )?quarter past ([a-z]+|[0-9]+) ?(am|pm)$","$1:15 $2");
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
        return new ClockCommand(h,m,0,days,String.format(Locale.US,"%s · %d:%02d %s",
            days==Schedule.WEEKDAYS?"Weekdays":days==Schedule.WEEKENDS?"Weekends":days==Schedule.DAILY?"Every day":delta<0?"Tomorrow":"Today",h%12==0?12:h%12,m,h>=12?"PM":"AM"));
    }
}
