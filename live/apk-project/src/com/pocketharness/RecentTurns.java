package com.pocketharness.live;

import java.util.*;

/** Panel-owned, in-memory conversation. Never keep frames, tool calls or drafts here. */
final class RecentTurns {
    static final long TTL=180000;
    private static final class Exchange {
        final long at;
        final String digest;
        final Map<String,String> pair;
        Exchange(long now,String request,String answer,String digest){
            at=now;
            this.digest=digest;
            Map<String,String> map=new LinkedHashMap<>();
            map.put("request",clip(request,300));
            map.put("answer",clip(answer,500));
            pair=Collections.unmodifiableMap(map);
        }
    }
    private final Deque<Exchange> turns=new ArrayDeque<>();
    private String scope="";

    static boolean clearCommand(String text){
        return text.trim().matches("(?i)(?:please )?(?:clear (?:the |our )?(?:chat|conversation|context|chat history)|forget (?:this|our) conversation|new chat)[.!?]?");
    }
    static boolean followUp(String text){
        return text.trim().matches("(?i)^(?:(?:and|but|why|how about|what about|tell me more|go on|elaborate|explain further|make (?:it|that)|shorter|longer|more detail|which one|the (?:first|second|third|last) one)\\b.*|.*\\b(?:that one|those|them|your answer|you said|previous answer)\\b.*|(?:explain|expand|repeat|rewrite|simplify|translate|summari[sz]e) (?:it|that|this)\\b.*)$");
    }
    private static String clip(String value,int max){
        String text=value.trim().replaceAll("\\s+"," ");
        return text.codePointCount(0,text.length())<=max?text:text.substring(0,text.offsetByCodePoints(0,max))+"…";
    }
    private static boolean privateText(String text){
        return text==null || text.trim().isEmpty() || text.matches("(?is).*(?:@|https?://|www\\.|\\b(?:passwords?|passcodes?|otp|pin|tokens?|secrets?|cvv|verification|security code|api key|bank|account number|credit card|recovery|private key|credentials?)\\b|\\d(?:[ .()-]*\\d){5,}|\\p{Cf}).*");
    }
    void clear(){turns.clear();scope="";}
    void expire(long now){prune(scope,now);}
    private void prune(String source,long now){
        if(!scope.equals(source))clear();
        scope=source;
        while(!turns.isEmpty() && now-turns.getFirst().at>=TTL)turns.removeFirst();
    }
    void add(String source,String request,String answer,String digest,long now){
        prune(source,now);
        if(source.isEmpty() || privateText(request) || privateText(answer)){clear();return;}
        if(turns.size()==3)turns.removeFirst();
        turns.addLast(new Exchange(now,request,answer,digest));
    }
    boolean visual(String source,long now){
        prune(source,now);
        return !turns.isEmpty() && !turns.getLast().digest.isEmpty();
    }
    List<Map<String,String>> read(String source,String digest,long now){
        prune(source,now);
        List<Map<String,String>> result=new ArrayList<>();
        for(Exchange turn:turns)
            if(turn.digest.isEmpty() || turn.digest.equals(digest))result.add(turn.pair);
        return result;
    }
}
