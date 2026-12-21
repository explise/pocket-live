package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

/** Two selected messages. No implicit choice of a winning date. */
final class DeadlinePair {
    private static final Pattern DATE=Pattern.compile("(?i)\\b(?:\\d{4}-\\d\\d-\\d\\d|[a-z]{3,9} \\d{1,2}, \\d{4}|\\d{1,2}/\\d{1,2}/\\d{4})\\b");
    private static final Pattern COMMAND=Pattern.compile("(?i)^(?:compare|remember|capture|check) (?:the )?(?:deadline|due date)s?(?: for (.{1,50}?))?[?.!]?$");
    static final String ASK="Insufficient evidence. Select one named deliverable and its explicit due date.";
    static String request(String text){
        Matcher m=COMMAND.matcher(text);
        if(m.matches())return m.group(1)==null?"":m.group(1);
        return text.matches("(?i)^does .* agree with the (?:date|deadline) in .*")?"":null;
    }
    static final class Update {
        final String pkg,name,item,date,excerpt;
        Update(String pkg,String name,String item,String date,String excerpt){
            this.pkg=pkg;this.name=name;this.item=item;this.date=date;this.excerpt=excerpt;
        }
        String show(){return name+" · "+date+"\n“"+excerpt+"”";}
    }
    static Update parse(String pkg,String name,String text,String expected){
        if(text==null || text.length()>350)return null;
        Matcher date=DATE.matcher(text);
        if(!date.find())return null;
        String normalized=CalendarDraft.normalizedDay(date.group());
        int end=date.end(),start=date.start();
        if(normalized==null || date.find())return null;
        String prefix=text.substring(0,start).trim();
        Matcher m=Pattern.compile("(?i)^(?:the )?([\\p{L}0-9 .'-]{1,60}?)\\s+(?:is )?(?:due|deadline)(?: is| on| by)?[: ]*$").matcher(prefix);
        if(!m.matches() || m.group(1).matches("(?i).*\\b(and|or|due|deadline)\\b.*") ||
            !text.substring(end).trim().matches("[.!]?"))return null;
        String item=m.group(1).trim();
        if(!expected.isEmpty() && !expected.equalsIgnoreCase(item))return null;
        return new Update(pkg,name,item,normalized,text.substring(0,end));
    }
    private Update first;
    private long until;
    void clear(){first=null;until=0;}
    boolean active(long now){
        if(now>=until)clear();
        return first!=null;
    }
    String accept(Update update,long now){
        if(update==null)return ASK;
        if(!active(now)){
            first=update;until=now+120000;
            return update.show()+"\nSelect the "+update.item+" update in another app and say “Compare deadlines”.";
        }
        if(first.pkg.equals(update.pkg))return "Select the other update in a different app.";
        if(!first.item.equalsIgnoreCase(update.item))return ASK+" Check "+first.item+".";
        String result=first.date.equals(update.date)?"Dates agree":"Conflicting dates";
        result+=" · "+first.item+"\n"+first.show()+"\n"+update.show();
        clear();return result;
    }
}
