package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
import java.text.SimpleDateFormat;

/** Keep only timing and a one-use reference. No place names, coordinates or paths. */
final class Arrival {
    private static Arrival current;
    final long arrival,observed,until;
    final String id=UUID.randomUUID().toString();
    private final String zone;
    Arrival(long observed,long at,long elapsed,String zone){
        this.observed=observed;arrival=at;until=elapsed+120000;this.zone=zone;
    }
    static String recipient(String text){
        Matcher m=Pattern.compile("(?i)^(?:let|tell) ([\\p{L}0-9+ .'-]{1,55}?) (?:know )?when I(?:['’]ll| will) arrive[.!]?$").matcher(text);
        if(!m.matches())return null;
        String to=m.group(1);
        if(AssistantRequest.number(to))return to;
        return to.matches("(?i)(?:him|her|them|someone|everyone|us|me)|.*\\b(?:or|and|then)\\b.*")?"":to;
    }
    boolean valid(long now,long elapsed,TimeZone tz){
        return zone.equals(tz.getID()) && now<arrival && now>=observed-5000 && now-observed<120000 && elapsed<until;
    }
    String message(long now,TimeZone tz){
        SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
        date.setTimeZone(tz);
        boolean same=date.format(new Date(now)).equals(date.format(new Date(arrival)));
        SimpleDateFormat format=new SimpleDateFormat(same?"h:mm a":"EEE, MMM d 'at' h:mm a",Locale.US);
        format.setTimeZone(tz);
        return "I expect to arrive "+(same?"at ":"on ")+format.format(new Date(arrival))+".";
    }
    static synchronized void clear(){current=null;}
    static synchronized void select(Arrival a){current=a;}
    static synchronized Arrival fresh(long now,long elapsed){
        if(current!=null && !current.valid(now,elapsed,TimeZone.getDefault()))current=null;
        return current;
    }
    static synchronized boolean consume(String id,long now,long elapsed){
        Arrival a=fresh(now,elapsed);
        if(a==null || !a.id.equals(id))return false;
        clear();return true;
    }
}
