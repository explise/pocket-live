package com.pocketharness.live;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.*;

/** A single comparable snapshot. Every route must repeat the requested mode and departure. */
final class RoutePair {
    final String origin,first,second,mode;
    final long departure;
    RoutePair(String origin,String first,String second,String mode,long departure){
        this.origin=place(origin);this.first=place(first);this.second=place(second);
        if(this.first.equalsIgnoreCase(this.second) || !mode.matches("bus|walk|drive|bike|train|transit"))
            throw new IllegalArgumentException();
        this.mode=mode;this.departure=departure;
    }
    static boolean requested(String text){
        return text.matches("(?i)^(?:compare (?:travel times|routes)|which .* (?:quicker|faster) to reach).*");
    }
    static String mode(String text){
        Matcher m=Pattern.compile("(?i)\\b(bus|walk|drive|bike|train|transit)\\b").matcher(text);
        return m.find()?m.group(1).toLowerCase(Locale.US):"";
    }
    private static String place(String value){
        String text=value.trim();
        if(!text.matches("[\\p{L}0-9][\\p{L}0-9 ,.'-]{1,79}") || text.matches("(?i).*(?:\\bor\\b|\\d{6,}).*"))throw new IllegalArgumentException();
        return text;
    }
    String query(){
        Map<String,Object> m=new LinkedHashMap<>();
        m.put("origin",origin);m.put("destinations",Arrays.asList(first,second));
        m.put("mode",mode);m.put("departure",departure);
        return VisualJson.write(m);
    }
    static final class Result {
        final int a,b;
        final long observed;
        Result(int a,int b,long observed){this.a=a;this.b=b;this.observed=observed;}
        String summary(RoutePair p){
            return p.first+" · "+a+" min\n"+p.second+" · "+b+" min\n"+
                (a==b?"Same travel time":(a<b?p.first:p.second)+" is "+Math.abs(a-b)+" min faster.");
        }
    }
    Result result(String raw,long now){
        try{
            Map<?,?> root=(Map<?,?>)VisualJson.parse(raw,2000,5);
            long observed=((BigDecimal)root.get("observed")).longValueExact();
            if(root.size()!=3 || !origin.equals(root.get("origin")) || observed<now-120000 || observed>now+5000 ||
                departure<now-120000)return null;
            List<?> routes=(List<?>)root.get("routes");
            if(routes.size()!=2)return null;
            int a=0,b=0;
            for(Object item:routes){
                Map<?,?> r=(Map<?,?>)item;
                if(r.size()!=4 || !mode.equals(r.get("mode")) || ((BigDecimal)r.get("departure")).longValueExact()!=departure)return null;
                int minutes=((BigDecimal)r.get("minutes")).intValueExact();
                if(minutes<=0 || minutes>1440)return null;
                if(first.equals(r.get("destination")))a=minutes;
                else if(second.equals(r.get("destination")))b=minutes;
            }
            return a==0 || b==0?null:new Result(a,b,observed);
        }catch(Exception malformed){return null;}
    }
}
