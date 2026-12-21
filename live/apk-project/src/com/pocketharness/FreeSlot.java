package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

/** Pure local free-slot parsing and interval math. No Android types, no provider access, no writes. */
final class FreeSlot {
    static final class Request {
        final String day;          // today, tomorrow, or dow:N (Calendar.SUNDAY=1)
        final int from,to,minutes; // minutes after local midnight; to may be 1440
        Request(String day,int from,int to,int minutes){this.day=day;this.from=from;this.to=to;this.minutes=minutes;}
    }
    static final class Slot {
        final long start,end;
        Slot(long start,long end){this.start=start;this.end=end;}
    }
    private static final class Read { boolean slot; Request request; String ask; }
    private static final String[] WORDS={"one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve"};
    private static final String[] WEEK={"sunday","monday","tuesday","wednesday","thursday","friday","saturday"};
    private static final String CLOCK="(?:[0-9]{1,2}(?::[0-9]{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?|(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|noon|midnight)(?:\\s*(?:a\\.?m\\.?|p\\.?m\\.?))?)";
    private static final String NUMBER="(?:\\d{1,3}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|half(?:\\s+an?)?|an?)";
    private static final Pattern WINDOW=Pattern.compile("\\b(?:between|from)\\s+("+CLOCK+")\\s*(?:and|to|until|-)\\s*("+CLOCK+")(?![a-z0-9])");
    private static final Pattern DURATION=Pattern.compile("(?<![\\w.])("+NUMBER+")\\s*-?\\s*(hours?|hrs?|h|minutes?|mins?|min|m)\\b");
    private static final Pattern DAY=Pattern.compile("\\b(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final String TRY=" Try asking for a slot. Find 45 minutes tomorrow between 2 PM and 5 PM.";

    static Request parse(String raw){return read(raw).request;}
    static String guidance(String raw){Read r=read(raw);return r.slot?r.ask:null;}

    private static Read read(String raw){
        Read out=new Read();
        if(raw==null || raw.length()>240)return out;
        String s=raw.toLowerCase(Locale.US).replace('\u2013','-').replace('\u2014','-').replaceAll("\\s+"," ").trim();
        if(s.matches("^(?:cancel|stop|never ?mind|no thanks)\\b.*"))return out;
        boolean lead=s.contains("find") || s.contains("free slot") || s.contains("free time");
        Matcher w=WINDOW.matcher(s);
        boolean windowGiven=w.find();
        int minutes=0;
        Matcher dur=DURATION.matcher(s);
        while(dur.find())minutes+=amount(dur.group(1),dur.group(2));
        boolean tooLong=minutes>1440;
        if(tooLong)minutes=0;
        if(!lead || !(windowGiven || minutes>0 || s.contains("free slot") || s.contains("free time")
                || s.matches(".*\\bfit (?:my|the|our) calendar\\b.*")))return out;
        out.slot=true;
        String day=null; boolean days=false;
        Matcher d=DAY.matcher(s);
        while(d.find()){
            if(day!=null && !day.equals(d.group(1))){days=true;break;}
            day=d.group(1);
        }
        int[] bounds=windowGiven?pair(times(w.group(1),false),times(w.group(2),true)):null;
        if(windowGiven && w.find()){out.ask="Use one time window."+TRY;return out;}
        if(days){out.ask="Use one day."+TRY;return out;}
        List<String> missing=new ArrayList<>();
        if(day==null)missing.add("a day");
        if(bounds==null)missing.add(windowGiven?"a valid time window":"a time window");
        if(minutes<=0)missing.add(tooLong?"a duration under 24 hours":"a duration");
        if(!missing.isEmpty()){
            out.ask=missing.size()==3?"Say a day, a time window and a duration."+TRY
                :"Add "+missing.get(0)+(missing.size()==2?" and "+missing.get(1):"")+"."+TRY;
            return out;
        }
        if(!day.equals("today") && !day.equals("tomorrow"))day="dow:"+(Arrays.asList(WEEK).indexOf(day)+1);
        out.request=new Request(day,bounds[0],bounds[1],minutes);
        return out;
    }
    private static int amount(String value,String unit){
        boolean hour=unit.startsWith("h");
        if(value.startsWith("half"))return hour?30:1;
        int n=value.equals("a")||value.equals("an")?1:Arrays.asList(WORDS).indexOf(value)+1;
        if(n==0)n=Integer.parseInt(value);
        return hour?n*60:n;
    }
    private static int[] pair(int[] from,int[] to){
        for(int a:from){
            int end=-1;
            for(int b:to)if(b>a && (end<0 || b<end))end=b;
            if(end>=0)return new int[]{a,end};
        }
        return null;
    }
    // Bare hours read as meeting times first (1-6 PM, 7-11 AM, 12 noon), then the other half of the day.
    private static int[] times(String raw,boolean end){
        String t=raw.replace(".","").replace(" ","");
        int mer=-1;
        if(t.endsWith("pm")){mer=1;t=t.substring(0,t.length()-2);}
        else if(t.endsWith("am")){mer=0;t=t.substring(0,t.length()-2);}
        if(t.equals("noon"))return new int[]{720};
        if(t.equals("midnight"))return new int[]{end?1440:0};
        int colon=t.indexOf(':'),h,m;
        String hs=colon<0?t:t.substring(0,colon);
        int word=Arrays.asList(WORDS).indexOf(hs);
        try{
            h=word>=0?word+1:Integer.parseInt(hs);
            m=colon<0?0:Integer.parseInt(t.substring(colon+1));
        }catch(NumberFormatException bad){return new int[0];}
        if(h<0 || h>23 || m<0 || m>59)return new int[0];
        if(mer>=0){
            if(h<1 || h>12)return new int[0];
            h=mer==0?(h==12?0:h):(h==12?12:h+12);
            return new int[]{h*60+m};
        }
        if(h==0 || h>=13)return new int[]{h*60+m};
        if(h==12)return new int[]{720+m,m};
        if(h<=6)return new int[]{(h+12)*60+m,h*60+m};
        return new int[]{h*60+m,(h+12)*60+m};
    }
    /** Local start/end epoch ms for the requested day, using real zone rules. */
    static long[] window(TimeZone zone,long now,Request r){
        Calendar c=Calendar.getInstance(zone);
        c.setTimeInMillis(now);
        if("tomorrow".equals(r.day))c.add(Calendar.DATE,1);
        else if(r.day!=null && r.day.startsWith("dow:")){
            int target=Integer.parseInt(r.day.substring(4));
            c.add(Calendar.DATE,(target-c.get(Calendar.DAY_OF_WEEK)+7)%7);
        }
        return new long[]{at(c,r.from),at(c,r.to)};
    }
    /** Window still available now; start rounds up to a whole future minute. Null once elapsed. */
    static long[] bounds(TimeZone zone,long now,Request r){
        long[] w=window(zone,now,r);
        long from=Math.max(w[0],((now+59999L)/60000L)*60000L);
        return from<w[1]?new long[]{from,w[1]}:null;
    }
    private static long at(Calendar day,int minutes){
        Calendar c=(Calendar)day.clone();
        c.set(Calendar.HOUR_OF_DAY,minutes/60);
        c.set(Calendar.MINUTE,minutes%60);
        c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        return c.getTimeInMillis();
    }
    /** Earliest [start,start+minutes) in [start,end) avoiding all busy intervals; null if none. */
    static Slot find(long start,long end,int minutes,long[][] busy){
        long duration=minutes*60000L;
        if(minutes<=0 || end-start<duration)return null;
        if(busy==null)throw new IllegalStateException("Calendar unavailable");
        long[][] spans=new long[busy.length][];
        int n=0;
        if(busy!=null)for(long[] b:busy){
            if(b==null || b.length<2)continue;
            long s=Math.max(b[0],start),e=Math.min(b[1],end);
            if(e>s)spans[n++]=new long[]{s,e};
        }
        long[][] list=Arrays.copyOf(spans,n);
        Arrays.sort(list,(x,y)->Long.compare(x[0],y[0]));
        long cursor=start;
        for(long[] span:list){
            if(span[0]-cursor>=duration)return new Slot(cursor,cursor+duration);
            if(span[1]>cursor)cursor=span[1];
        }
        return end-cursor>=duration?new Slot(cursor,cursor+duration):null;
    }
    /** Instances gives all-day rows as UTC dates; map them to whole local days (DST-aware). */
    static long[] allDay(TimeZone zone,long beginUtc,long endUtc){
        Calendar u=Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.setTimeInMillis(beginUtc);
        Calendar l=Calendar.getInstance(zone);
        l.clear();l.set(u.get(Calendar.YEAR),u.get(Calendar.MONTH),u.get(Calendar.DAY_OF_MONTH));
        long start=l.getTimeInMillis();
        u.setTimeInMillis(endUtc>beginUtc?endUtc:beginUtc+86400000L);
        l.clear();l.set(u.get(Calendar.YEAR),u.get(Calendar.MONTH),u.get(Calendar.DAY_OF_MONTH));
        return new long[]{start,Math.max(start,l.getTimeInMillis())};
    }
}
