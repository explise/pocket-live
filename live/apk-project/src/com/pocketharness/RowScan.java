package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class RowScan {
    static final int MAX_SCROLLS=2;
    private final Pattern status;
    private final String when;
    final Map<String,Integer> results=new LinkedHashMap<>();
    private final Set<List<String>> views=new HashSet<>();
    private boolean partial;
    private RowScan(String name,String when){
        status=Pattern.compile("(?i)\\b"+name+"\\b");this.when=when.toLowerCase(Locale.US);
    }
    static RowScan parse(String raw){
        Matcher m=Pattern.compile("(?i)^(?:list|show|collect) (?:me )?(?:the )?(unread|read|starred|flagged) (?:updates|messages|items|emails)(?: from)? (today|yesterday|this morning)[.!]?$").matcher(raw);
        return m.matches()?new RowScan(m.group(1),m.group(2)):null;
    }
    boolean collect(List<String> rows,boolean forward){
        if(!views.add(new ArrayList<>(rows))){partial=true;return false;}
        for(String row:rows){
            if(!status.matcher(row).find())continue;
            String s=row.toLowerCase(Locale.US);
            boolean today=s.matches(".*\\btoday\\b.*"),yesterday=s.matches(".*\\byesterday\\b.*");
            if(today==yesterday){partial=true;continue;}
            if(when.equals("yesterday")!=yesterday)continue;
            if(when.equals("this morning")){
                Matcher clock=Pattern.compile("\\b(\\d{1,2}:[0-5]\\d(?:\\s?[ap]m)?)\\b").matcher(s);
                int t=clock.find()?TimeCondition.minutes(clock.group(1)):-1;
                if(t<0 || clock.find()){partial=true;continue;}
                if(t>=720)continue;
            }
            if(!results.containsKey(row)){
                if(results.size()>=20){partial=true;return false;}
                results.put(row,views.size());
            }
        }
        if(forward && views.size()>MAX_SCROLLS)partial=true;
        return forward && views.size()<=MAX_SCROLLS;
    }
    String report(boolean truncated){
        StringBuilder out=new StringBuilder(truncated || partial?"Partial list":"Visible list");
        out.append(" · ").append(results.size()).append(" matches");
        for(Map.Entry<String,Integer> r:results.entrySet())out.append("\n").append(r.getValue()).append(" · ").append(r.getKey());
        return out.toString();
    }
}
