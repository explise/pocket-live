package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
import java.text.SimpleDateFormat;

/** Resolve one event occurrence and one local alarm. Never turn a date into a repeating alarm. */
final class EventPlan {
    final String topic,day;
    final int minutes;
    private EventPlan(String topic,String day,int minutes){this.topic=topic;this.day=day;this.minutes=minutes;}
    private static final Pattern REQUEST=Pattern.compile(
        "^(?:(?:please|can you|could you) )?(?:wake me(?: up)?|(?:set|create|add) (?:me )?(?:an? )?alarm(?: for)?) "+
        "(.+?) before (?:(?:my|the|our) )?(?:next )?([a-z0-9][a-z0-9 '-]{0,45}?)(?: (today|tomorrow))?$");
    static EventPlan parse(String raw){
        if(raw==null || raw.length()>180 || LiveRules.cancelled(raw))return null;
        String s=raw.toLowerCase(Locale.US).trim().replaceAll("\\s+"," ").replaceFirst("[.?!]$","");
        Matcher m=REQUEST.matcher(s);
        if(!m.matches())return null;
        int seconds=ClockCommand.duration(m.group(1));
        if(seconds<60 || seconds>86400 || seconds%60!=0)return null;
        String topic=m.group(2).trim();
        if(topic.matches(".*\\b(and|or|then|after|before|tomorrow|today|yesterday|send|delete|cancel|every|daily|on|at|this|later|unless|instead|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b.*"))return null;
        return new EventPlan(topic,m.group(3),seconds/60);
    }
    static final class Occurrence {
        final long id,start;
        final String title;
        Occurrence(long id,long start,String name){
            this.id=id;this.start=start;
            title=name.replaceAll("[\\p{C}]+"," ").replaceAll("\\s+"," ").trim();
        }
        boolean same(Occurrence o){return id==o.id && start==o.start && title.equals(o.title);}
    }
    boolean matches(Occurrence event,long now,TimeZone zone){
        if(event.start<=now || event.title.isEmpty())return false;
        if(day!=null){
            Calendar c=Calendar.getInstance(zone);c.setTimeInMillis(now);
            if(day.equals("tomorrow"))c.add(Calendar.DATE,1);
            if(!format(c.getTimeInMillis(),zone,"yyyyMMdd").equals(format(event.start,zone,"yyyyMMdd")))return false;
        }
        String normalized=" "+ScreenGoal.clean(event.title)+" ";
        if(topic.equals("event"))return true;
        for(String word:ScreenGoal.clean(topic).split(" ")){
            if(word.equals("flight") && normalized.matches(".*\\b(flight|flights|fly|departure)\\b.*"))continue;
            if(!normalized.contains(" "+word+" "))return false;
        }
        return true;
    }
    static String format(long at,TimeZone zone,String pattern){
        SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);
        f.setTimeZone(zone);return f.format(new Date(at));
    }
    long wake(Occurrence e){return e.start-e.start%60000L-minutes*60000L;}
    static String limit(long at,long now,TimeZone zone){
        if(at<=now+60000L)return "That wake-up time is too close or has passed.";
        // ACTION_SET_ALARM takes only hour and minute. Check its next local occurrence.
        Calendar target=Calendar.getInstance(zone);target.setTimeInMillis(at);
        Calendar next=Calendar.getInstance(zone);next.setTimeInMillis(now);
        next.set(Calendar.HOUR_OF_DAY,target.get(Calendar.HOUR_OF_DAY));
        next.set(Calendar.MINUTE,target.get(Calendar.MINUTE));
        next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0);
        if(next.getTimeInMillis()<=now)next.add(Calendar.DATE,1);
        if(next.getTimeInMillis()!=at || at-now>=86400000L)
            return "Clock would ring on the wrong day. Ask again within 24 hours of the alarm.";
        if(zone.getOffset(at-7200000L)!=zone.getOffset(at+7200000L))
            return "The clocks change near this time. Check the time in Clock.";
        return "";
    }
}
