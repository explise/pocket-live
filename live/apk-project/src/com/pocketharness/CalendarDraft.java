package com.pocketharness.live;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/** Pure invitation preview/handoff model. No provider, permission, or network calls. */
final class CalendarDraft {
    static final String EXTRA_TITLE="draft.title", EXTRA_DATE="draft.date", EXTRA_START="draft.start",
        EXTRA_END="draft.end", EXTRA_LOCATION="draft.location";
    static final String ACTION_INSERT="android.intent.action.INSERT";
    static final String EVENTS_URI="content://com.android.calendar/events";
    static final String TITLE="title", DATE="date", START="start", END="end", LOCATION="location";
    private static final Pattern REQUEST=Pattern.compile("(?:please\\s+)?(?:put|add)\\s+(?:this|the selected)\\s+(?:invitation|event)\\s+(?:on|to|onto)\\s+my\\s+calendar[.!]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHEN=Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/-]\\d{1,2}[/-]\\d{4}|[A-Za-z]{3,9} \\d{1,2}, \\d{4})(?:\\s+at\\s+|\\s+)(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE=Pattern.compile("^([0-9]{1,2}:[0-9]{2}(?:\\s*[AaPp]\\.?[Mm]\\.?)?)(?:\\s*(?:-|–|—|to|until)\\s*([0-9]{1,2}:[0-9]{2}(?:\\s*[AaPp]\\.?[Mm]\\.?)?))?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOCATION_LINE=Pattern.compile("(?i)^(?:location|where|venue)\\s*:\\s*(.+)$");
    private static final Pattern WHEN_PREFIX=Pattern.compile("(?i)^(?:when|date|time)\\s*:\\s*");
    private static final Pattern ISO_DAY=Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
    private static final Pattern NUM_DAY=Pattern.compile("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$");
    private static final Pattern CLOCK=Pattern.compile("^([0-9]{1,2}):([0-9]{2})(?: ?([AP]M))?$");
    private static final TimeZone UTC=TimeZone.getTimeZone("UTC");
    final String title,date,start,end,location;
    private CalendarDraft(String t,String d,String s,String e,String l){title=t;date=d;start=s;end=e;location=l;}
    static CalendarDraft of(String t,String d,String s,String e,String l){return new CalendarDraft(clean(t),clean(d),clean(s),clean(e),clean(l));}
    static boolean requested(String command){return command!=null && REQUEST.matcher(clean(command)).matches();}
    static CalendarDraft fromMessage(String raw){
        if(raw==null || raw.length()>4000)return null;
        String title=null,location="",date=null,start=null,end="";
        for(String line:raw.split("\\r?\\n")){
            String s=clean(line);
            if(s.isEmpty())continue;
            if(title==null){title=s;continue;}
            Matcher loc=LOCATION_LINE.matcher(s);
            if(loc.matches() && location.isEmpty()){location=loc.group(1);continue;}
            Matcher m=WHEN.matcher(WHEN_PREFIX.matcher(s).replaceFirst(""));
            if(!m.matches())continue;
            Matcher r=RANGE.matcher(m.group(2).trim());
            if(!r.matches())continue;
            if(date!=null)return null;
            date=m.group(1);start=r.group(1);end=r.group(2)==null?"":r.group(2);
        }
        return title==null || date==null || start==null?null:of(title,date,start,end,location);
    }
    static final class Resolved {
        final String problem,focus,title,date,start,end,location,timezone;
        final long beginMillis,endMillis;
        Resolved(String problem,String focus,String title,String date,String start,String end,String location,String timezone,long beginMillis,long endMillis){
            this.problem=problem;this.focus=focus;this.title=title;this.date=date;this.start=start;this.end=end;
            this.location=location;this.timezone=timezone;this.beginMillis=beginMillis;this.endMillis=endMillis;
        }
        boolean ok(){return problem.isEmpty();}
        String summary(TimeZone z){
            if(!ok())return problem;
            SimpleDateFormat d=new SimpleDateFormat("EEE, MMM d, yyyy",Locale.US),t=new SimpleDateFormat("h:mm a",Locale.US);
            d.setTimeZone(z);t.setTimeZone(z);
            String s=title+"\n"+d.format(new Date(beginMillis))+" · "+t.format(new Date(beginMillis))+"–"+t.format(new Date(endMillis));
            return location.isEmpty()?s:s+"\n"+location;
        }
    }
    static final class Insert {
        final String action=ACTION_INSERT,uri=EVENTS_URI,title,location,timezone;
        final long beginMillis,endMillis;
        Insert(String title,String location,String timezone,long beginMillis,long endMillis){
            this.title=title;this.location=location;this.timezone=timezone;this.beginMillis=beginMillis;this.endMillis=endMillis;
        }
    }
    static final class Gate {
        private boolean taken,cancelled;
        Insert take(CalendarDraft d,TimeZone z){if(taken||cancelled)return null;Insert i=d.insert(z);if(i!=null)taken=true;return i;}
        void failed(){if(!cancelled)taken=false;}
        void cancel(){cancelled=true;}
    }
    Insert insert(TimeZone zone){Resolved r=resolve(zone);return r.ok()?new Insert(r.title,r.location,r.timezone,r.beginMillis,r.endMillis):null;}
    Resolved resolve(TimeZone z){
        String t=clean(title),l=clean(location);
        if(t.isEmpty())return bad(TITLE,"Add a title.");
        if(t.length()>200)return bad(TITLE,"Title is too long.");
        if(l.length()>300)return bad(LOCATION,"Location is too long.");
        Day d=day(date);
        if(d.problem!=null)return bad(DATE,d.problem);
        int s=clock(start);
        if(s<0)return bad(START,"Check the start time (HH:mm).");
        if(clean(end).isEmpty())return bad(END,"Add an end time.");
        int e=clock(end);
        if(e<0)return bad(END,"Check the end time (HH:mm).");
        if(e<=s)return bad(END,"End time must be after start.");
        long from=local(d,s,z),to=local(d,e,z);
        if(from==Long.MIN_VALUE)return bad(START,"That local time is ambiguous or does not exist.");
        if(to==Long.MIN_VALUE)return bad(END,"That local time is ambiguous or does not exist.");
        return new Resolved("","",t,String.format(Locale.US,"%04d-%02d-%02d",d.y,d.m,d.d),hhmm(s),hhmm(e),l,z.getID(),from,to);
    }
    private static Resolved bad(String focus,String problem){return new Resolved(problem,focus,"","","","","","",0,0);}
    private static final class Day {
        final int y,m,d;final String problem;
        Day(int y,int m,int d,String problem){this.y=y;this.m=m;this.d=d;this.problem=problem;}
    }
    static String normalizedDay(String text){
        Day d=day(text);
        return d.problem==null?String.format(Locale.US,"%04d-%02d-%02d",d.y,d.m,d.d):null;
    }
    private static Day day(String raw){
        String s=clean(raw);Matcher m=ISO_DAY.matcher(s);
        if(m.matches())return valid(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)));
        m=NUM_DAY.matcher(s);
        if(m.matches()){
            int a=Integer.parseInt(m.group(1)),b=Integer.parseInt(m.group(2)),y=Integer.parseInt(m.group(3));
            if(a<=12 && b<=12 && a!=b)return new Day(0,0,0,"Date is ambiguous. Use yyyy-MM-dd.");
            if(a>12 && b>12)return new Day(0,0,0,"Check the date (yyyy-MM-dd).");
            return a>12?valid(y,b,a):valid(y,a,b);
        }
        for(String p:new String[]{"MMM d, yyyy","MMMM d, yyyy"}){
            SimpleDateFormat f=new SimpleDateFormat(p,Locale.US);f.setLenient(false);f.setTimeZone(UTC);
            ParsePosition at=new ParsePosition(0);Date v=f.parse(s,at);
            if(v!=null && at.getIndex()==s.length()){
                Calendar c=Calendar.getInstance(UTC,Locale.US);c.setTime(v);
                return valid(c.get(Calendar.YEAR),c.get(Calendar.MONTH)+1,c.get(Calendar.DAY_OF_MONTH));
            }
        }
        return new Day(0,0,0,"Check the date (yyyy-MM-dd).");
    }
    private static Day valid(int y,int m,int d){
        try{Calendar c=Calendar.getInstance(UTC,Locale.US);c.clear();c.setLenient(false);c.set(y,m-1,d);c.getTimeInMillis();return new Day(y,m,d,null);}
        catch(RuntimeException bad){return new Day(0,0,0,"Check the date (yyyy-MM-dd).");}
    }
    private static int clock(String raw){
        Matcher m=CLOCK.matcher(clean(raw).toUpperCase(Locale.US).replace(".",""));
        if(!m.matches())return -1;
        int h=Integer.parseInt(m.group(1)),n=Integer.parseInt(m.group(2));String ap=m.group(3);
        if(n>59)return -1;
        if(ap==null)return h<=23?h*60+n:-1;
        if(h<1 || h>12)return -1;
        return (h%12+(ap.equals("PM")?12:0))*60+n;
    }
    private static String hhmm(int m){return String.format(Locale.US,"%02d:%02d",m/60,m%60);}
    private static String clean(String s){return s==null?"":s.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();}
    private static long local(Day d,int minute,TimeZone z){
        Calendar c=Calendar.getInstance(z,Locale.US);c.clear();c.setLenient(false);long t;
        try{c.set(d.y,d.m-1,d.d,minute/60,minute%60,0);t=c.getTimeInMillis();}catch(RuntimeException bad){return Long.MIN_VALUE;}
        Calendar back=Calendar.getInstance(z,Locale.US);back.setTimeInMillis(t);
        if(!same(back,d,minute))return Long.MIN_VALUE;
        int before=z.getOffset(t-21600000L),after=z.getOffset(t+21600000L);
        if(before!=after){
            int delta=Math.abs(before-after);
            for(long alt:new long[]{t-delta,t+delta}){
                if(alt==t)continue;
                Calendar o=Calendar.getInstance(z,Locale.US);o.setTimeInMillis(alt);
                if(same(o,d,minute))return Long.MIN_VALUE;
            }
        }
        return t;
    }
    private static boolean same(Calendar c,Day d,int m){
        return c.get(Calendar.YEAR)==d.y && c.get(Calendar.MONTH)==d.m-1 && c.get(Calendar.DAY_OF_MONTH)==d.d
            && c.get(Calendar.HOUR_OF_DAY)==m/60 && c.get(Calendar.MINUTE)==m%60;
    }
}
