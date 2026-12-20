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
    static boolean correction(String text){
        return text!=null && text.length()<=300 && !privateText(text) &&
            text.trim().matches("(?i)(?:no[, ]+|actually[, ]+|i meant |instead[, ]+|how (?:do|can) i |what if |why not ).{2,}") &&
            !text.matches("(?is).*\\b(?:stop|cancel|forget|never mind|offline|don't|do not)\\b.*|.*[;\\r\\n].*");
    }
    static String pictureReference(String text){
        String s=text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.!?]+$","")
            .replaceFirst("^(?:no|actually|i meant)[, ]+","")
            .replaceFirst("^(?:please )?(?:click|tap|open|select)(?: on)? ","")
            .replaceFirst(" instead$","");
        if(!s.matches("(?:the )?(?:first|second|third|fourth|fifth|last|[1-9](?:st|nd|rd|th)?) one"))return "";
        return "tap "+s.replaceFirst(" one$"," picture");
    }
    static boolean followUp(String text){
        if(correction(text))return true;
        return text.trim().matches("(?i)^(?:(?:and|but|why|how about|what about|tell me more|go on|elaborate|explain further|make (?:it|that)|shorter|longer|more detail|which one|the (?:first|second|third|last) one)\\b.*|.*\\b(?:that one|those|them|your answer|you said|previous answer)\\b.*|(?:explain|expand|repeat|rewrite|simplify|translate|summari[sz]e) (?:it|that|this)\\b.*)$");
    }
    private static String clip(String value,int max){
        String text=value.trim().replaceAll("\\s+"," ");
        return text.codePointCount(0,text.length())<=max?text:text.substring(0,text.offsetByCodePoints(0,max))+"…";
    }
    private static boolean privateText(String text){
        return text==null || text.trim().isEmpty() || text.matches("(?is).*(?:@|https?://|www\\.|\\b(?:passwords?|passcodes?|otp|pin|tokens?|secrets?|cvv|verification|security code|api key|bank|account number|credit card|recovery|private key|credentials?)\\b|\\d(?:[ .()-]*\\d){5,}|\\p{Cf}).*");
    }
    void transfer(String from,String to,long now){
        prune(from,now);
        if(from.isEmpty() || to.isEmpty()){clear();return;}
        // Only prior cloud chat can follow a user-requested launch.
        turns.removeIf(turn->!turn.digest.isEmpty());
        scope=to;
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
