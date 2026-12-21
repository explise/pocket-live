package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class TimeCondition {
    enum Outcome { MATCH, NO, UNKNOWN }
    final VisibleValue.Query query;
    final int limit;
    final boolean after;
    final String recipient,body;
    private TimeCondition(Matcher m){
        query=new VisibleValue.Query("time",m.group(1));after=m.group(2).equalsIgnoreCase("after");
        limit=minutes(m.group(3));recipient=m.group(4)==null?"":m.group(4);body=m.group(5);
    }
    static int minutes(String text){
        String s=text.trim().toLowerCase(Locale.US)
            .replaceFirst(" (?:this |in the )?morning$"," am")
            .replaceFirst(" (?:this |in the )?(?:evening|afternoon)$"," pm");
        Matcher m=Pattern.compile("(\\d{1,2}|[a-z]+)(?::([0-5]\\d))?\\s*([ap]m)?").matcher(s);
        if(!m.matches())return -1;
        int h=ClockCommand.number(m.group(1));
        if(h<0 || h>23)return -1;
        if(m.group(3)!=null){
            if(h==0 || h>12)return -1;
            h=h%12+(m.group(3).equals("pm")?12:0);
        }else if(m.group(2)==null || h>=1 && h<=12)return -1;
        return h*60+(m.group(2)==null?0:Integer.parseInt(m.group(2)));
    }
    static TimeCondition parse(String s){
        Matcher m=Pattern.compile("(?i)^if (?:the |my )?([\\p{L}0-9 '-]{1,48}) time is (after|before) ([a-z0-9: ]{1,35}?),? (?:then )?(?:draft|prepare) (?:a )?(?:text|sms|message)(?: to ([\\p{L}0-9+ .'-]{1,48}?))? saying (.{1,300})$").matcher(s);
        return m.matches()?new TimeCondition(m):null;
    }
    Outcome evaluate(VisibleValue value){
        if(limit<0 || value==null || value.index<0 || !value.field.equals("time") ||
            !query.subject.equals(value.subject) || !value.evidence.matches("(?i).*\\btoday\\b.*") ||
            value.evidence.matches("(?i).*\\b(tomorrow|yesterday|utc|gmt|[ecmp][sd]t|ist)\\b.*"))return Outcome.UNKNOWN;
        Matcher clocks=Pattern.compile("\\b\\d{1,2}:[0-5]\\d").matcher(value.evidence);
        if(!clocks.find() || clocks.find())return Outcome.UNKNOWN;
        int actual=minutes(value.value);
        if(actual<0)return Outcome.UNKNOWN;
        return (after?actual>limit:actual<limit)?Outcome.MATCH:Outcome.NO;
    }
}
