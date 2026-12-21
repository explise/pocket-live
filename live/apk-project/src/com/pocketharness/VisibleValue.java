package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

/** One field, one visible row. Never concatenate neighbouring results. */
final class VisibleValue {
    static final String FIELDS="gate|platform|room|seat|track|terminal|time|counter|stand|bay|floor";
    static final class Query {
        final String field,subject;
        Query(String field,String subject){this.field=field.toLowerCase(Locale.US);this.subject=subject;}
        static Query parse(String raw){
            Matcher m=Pattern.compile("(?i)^(?:what(?:'s| is)?|show me|read|which|find) (?:the )?("+FIELDS+")(?: number)?(?: is)?(?: listed| shown)? (?:for|of|on) (?:(?:the|my) )?([\\p{L}0-9 .'-]{1,65})[?.!]?$").matcher(raw.trim());
            return m.matches()?new Query(m.group(1),m.group(2)):null;
        }
    }
    final String subject,field,value,evidence;
    final int index;
    private VisibleValue(Query q,String value,String row,int i){
        field=q.field;subject=q.subject;this.value=value;evidence=row;index=i;
    }
    String answer(){
        if(index==-2)return "Which "+subject+" do you mean? Include a distinguishing detail.";
        if(index<0)return "I can’t see one clear "+field+" for "+subject+".";
        return Character.toUpperCase(field.charAt(0))+field.substring(1)+" "+value+" · "+subject;
    }
    static VisibleValue find(Query q,List<String> rows){
        int found=-1;
        String value="",source="";
        String format=q.field.equals("time")?"(?:[01]?\\d|2[0-3]):[0-5]\\d(?:\\s?[ap]m)?":"[a-z]{0,3}[- ]?\\d{1,5}[a-z]?|[a-z]";
        Pattern label=Pattern.compile("(?i)\\b"+q.field+"(?: number)?\\b\\s*[:#–-]?\\s*("+format+")(?=$|[\\s,;•|.])");
        for(int i=0;i<rows.size();i++){
            String row=rows.get(i);
            if(RowQuery.score(q.subject,row,"")==0)continue;
            if(found>=0)return new VisibleValue(q,"","",-2);
            found=i;source=row;
            Matcher field=label.matcher(row);
            if(field.find()){
                value=field.group(1);
                if(field.find() || Pattern.compile("(?i)\\b"+q.field+"\\b.*\\b"+q.field+"\\b").matcher(row).find())value="";
            }
        }
        return new VisibleValue(q,value,source,value.isEmpty()?-1:found);
    }
    boolean same(VisibleValue prior){
        return index>=0 && prior!=null && prior.index>=0 && field.equals(prior.field) &&
            evidence.equals(prior.evidence) && value.equals(prior.value) && subject.equals(prior.subject);
    }
}
