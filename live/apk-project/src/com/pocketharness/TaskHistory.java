package com.pocketharness.live;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** One task, in event order. Only public facts and local observations belong here. */
final class TaskHistory {
    static final int LIMIT=4096;
    enum Kind { FACT, CORRECTION, QUESTION, FAILED, OUTCOME, DECISION }
    enum Source { USER, OBSERVATION, LOCAL }
    enum Status { READY, CLARIFY, OVERFLOW }
    static final class Result {
        final Status status;
        final String json;
        Result(Status status,String json){this.status=status;this.json=json;}
    }
    static final class Event {
        final Kind kind;
        final Source source;
        final String key,value;
        final long expires;
        Event(Kind kind,String key,String value,Source source,long expires){
            this.kind=kind;this.key=key;this.value=value;this.source=source;this.expires=expires;
        }
        Map<String,Object> row(){
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("kind",kind.name());row.put("key",key);row.put("value",value);
            row.put("source",source.name());row.put("expires",expires);
            return row;
        }
    }

    private final List<Event> events=new ArrayList<>();
    private int attempts,answers;
    private final Map<String,String> latest=new HashMap<>();

    void answer(String slot,String text,boolean correction,long now){
        String key=correction?latest.get(slot):null;
        if(key==null)key=slot+"_"+(++answers);
        latest.put(slot,key);
        add(correction?Kind.CORRECTION:Kind.FACT,key,text,Source.USER,now+180000);
    }

    void attempt(String tool,String result,boolean failed,long now){
        String key="attempt"+(++attempts);
        add(Kind.OUTCOME,key,tool+" "+result,Source.OBSERVATION,now+180000);
        if(failed)add(Kind.FAILED,key,tool+" "+result,Source.OBSERVATION,now+180000);
    }

    // Keep identity separate from the displayed value (two people can share a name).
    void add(Kind kind,String key,String value,Source source,long expires){
        events.add(new Event(kind,key,value,source,expires));
    }

    private static boolean unsafe(String text){
        return text==null || text.trim().isEmpty() || !StandardCharsets.UTF_8.newEncoder().canEncode(text)
            || text.matches("(?is).*(?:@|https?://|[\\r\\n]|\\p{Cf}|\\b(?:passwords?|passcodes?|otp|pin|tokens?|secrets?|cvv|verification|api[ _-]?key|credentials?|permission[s]?|approv(?:e|al|ed)|allow|authorize|node[ _-]?id|target[ _-]?id|reasoning|screenshot|bearer)\\b).*")
            || text.matches("(?i)\\s*(?:yes|ok(?:ay)?|confirm|go ahead|[0-9]{6,})[.! ]*");
    }

    Result reduce(long now){
        Map<String,Event> facts=new LinkedHashMap<>(),questions=new LinkedHashMap<>();
        List<Event> failures=new ArrayList<>(),decisions=new ArrayList<>();
        Deque<Event> outcomes=new ArrayDeque<>();
        for(Event e:events){
            if(e.kind==null || e.source==null || e.key==null || !e.key.matches("[a-z][a-z0-9_]{0,47}")
                    || unsafe(e.key.replace('_',' ')) || unsafe(e.value))
                return new Result(Status.CLARIFY,"[]");
            switch(e.kind){
                case FACT:
                case CORRECTION:
                    Event old=facts.get(e.key);
                    if(e.kind==Kind.FACT && old!=null && old.expires>now && e.expires>now
                            && !old.value.equals(e.value))return new Result(Status.CLARIFY,"[]");
                    if(e.kind==Kind.CORRECTION || (old!=null && !old.value.equals(e.value))){
                        // No dependency graph from the planner. Invalidate all derived choices.
                        decisions.clear();
                    }
                    facts.put(e.key,e);
                    questions.remove(e.key);
                    break;
                case QUESTION:questions.put(e.key,e);break;
                case FAILED:failures.add(e);break;
                case DECISION:decisions.add(e);break;
                case OUTCOME:
                    if(outcomes.size()==4)outcomes.removeFirst();
                    outcomes.addLast(e);break;
            }
        }
        // Expire after replacement so an expired correction never revives the old value.
        List<Map<String,Object>> rows=new ArrayList<>();
        for(Event e:facts.values()){
            if(e.expires<=now)decisions.clear();
            else rows.add(e.row());
        }
        for(Collection<Event> group:Arrays.asList(questions.values(),failures,decisions,outcomes))
            for(Event e:group)if(e.expires>now)rows.add(e.row());
        String json=VisualJson.write(rows);
        // Android's JSONObject may escape slashes when it reserializes these rows.
        if(json.replace("/","\\/").getBytes(StandardCharsets.UTF_8).length>LIMIT)
            return new Result(Status.OVERFLOW,"[]");
        return new Result(Status.READY,json);
    }

    static String slot(String question,String answer,int sequence){
        String text=(answer.isEmpty()?question:answer).toLowerCase(Locale.ROOT);
        if(text.matches("(?s).*\\b(?:before|after|time|hour|am|pm)\\b.*"))return "time";
        if(text.matches("(?s).*\\b(?:location|city|where|place)\\b.*"))return "location";
        if(text.matches("(?s).*\\b(?:date|day)\\b.*"))return "date";
        if(!answer.isEmpty())return slot(question,"",sequence);
        return "answer"+sequence;
    }
}
