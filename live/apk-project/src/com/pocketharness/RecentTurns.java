package com.pocketharness.live;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Panel-owned, in-memory conversation. Never keep frames, tool calls or drafts here. */
final class RecentTurns {
    static final long TTL=180000;
    private static final Pattern LEAD=Pattern.compile(
        "(?i)^(?:(?:no|nope|actually|i meant|instead|wait|sorry)(?:[, ]+|$))+");
    private static final Pattern COMMAND=Pattern.compile(
        "(?i)^(?:please )?(?:open|launch|start|tap|click|press|scroll|swipe|type|search|play|pause|resume|"
        +"next|previous|set|call|text|send|delete|remove|add|create|enable|disable|toggle|navigate|take me|"
        +"go to|remember|forget|draft|compose|write|clear|stop|cancel|offline|read this screen)\\b.*");
    private static final Pattern PICTURE=Pattern.compile(
        "^(?:the )?(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|last|"
        +"1st|2nd|3rd|4th|5th|6th|7th|8th|9th|10th|[1-9][0-9]?)(?: (?:one|image|picture|photo|thumbnail|pic))?$");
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
    private long lastNow=Long.MIN_VALUE;

    static boolean clearCommand(String text){
        return text.trim().matches("(?i)(?:please )?(?:clear (?:the |our )?(?:chat|conversation|context|chat history)|forget (?:this|our) conversation|new chat)[.!?]?");
    }
    private static String stripLead(String text){
        String value=text.trim().replaceAll("\\s+"," ");
        String previous;
        do{
            previous=value;
            value=LEAD.matcher(value).replaceFirst("").trim();
        }while(!value.equals(previous));
        return value;
    }
    private static boolean commandLike(String text){
        return COMMAND.matcher(stripLead(text)).matches();
    }
    static boolean correction(String text){
        if(text==null || text.length()>300 || privateText(text))return false;
        String t=text.trim().replaceAll("\\s+"," ");
        if(!t.matches("(?i)^(?:no|nope|actually|i meant|instead|wait|sorry|how (?:do|can) i|what if|why not)(?:[, ]+|$).+")
            || commandLike(t)) return false;
        return !t.matches("(?is).*\\b(?:stop|cancel|forget|never mind|offline|don't|do not)\\b.*|.*[;\\r\\n].*");
    }
    static String pictureReference(String text){
        if(text==null)return "";
        String s=text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.!?]+$","").replaceAll("\\s+"," ");
        if(s.isEmpty() || privateText(s))return "";
        if(s.matches(".*\\b(?:do not|don't|never|stop|cancel|ignore|not)\\b.*"))return "";
        String previous;
        do{
            previous=s;
            s=s.replaceFirst("^(?:(?:no|nope|actually|i meant|instead|wait|sorry|please)(?:[, ]+|$))+","").trim();
        }while(!s.equals(previous));
        s=s.replaceFirst("^(?:click|tap|open|select|pick|choose)(?: on)? ","");
        s=s.replaceFirst(" instead$","").trim();
        Matcher match=PICTURE.matcher(s);
        return match.matches()?"tap the "+match.group(1)+" picture":"";
    }
    static boolean followUp(String text){
        if(text==null || privateText(text))return false;
        if(correction(text))return true;
        String t=text.trim().replaceAll("\\s+"," ");
        if(commandLike(t))return false;
        if(t.matches("(?i)(?:what did you (?:find|open)|what is it|what does that mean|"
                +"compare (?:it|this|that) (?:to|with) the (?:first|second|third|other|last) (?:one|option|result)|"
                +"how (?:does (?:it|that)|do they) compare|tell me (?:more )?about (?:it|that)|when does it (?:open|close))[.!?]?"))return true;
        return t.matches("(?i)^(?:(?:and|but|why|how about|what about|tell me more|go on|elaborate|explain further|"
                +"make (?:it|that)|shorter|longer|more detail|more details|which one|what do you mean|can you clarify|"
                +"which do you mean|the (?:first|second|third|fourth|fifth|last|other) (?:one|option|choice|picture|image|photo)|"
                +"(?:first|second|third|fourth|fifth|last|other) (?:one|option|choice|picture|image|photo))\\b.*"
                +"|.*\\b(?:that one|this one|those|them|your answer|you said|previous answer)\\b.*"
                +"|(?:explain|expand|repeat|rewrite|simplify|translate|summari[sz]e|clarify) (?:it|that|this)[.!]?$)");
    }
    private static String clip(String value,int max){
        String text=value.trim().replaceAll("\\s+"," ");
        return text.codePointCount(0,text.length())<=max?text:text.substring(0,text.offsetByCodePoints(0,max))+"…";
    }
    private static boolean privateText(String text){
        return text==null || text.trim().isEmpty() || text.matches("(?is).*(?:@|https?://|www\\.|\\b(?:passwords?|passcodes?|otp|pin|tokens?|secrets?|cvv|verification|security code|api key|bank|account number|credit card|recovery|private key|credentials?)\\b|\\d(?:[ .()-]*\\d){5,}|\\p{Cf}).*");
    }
    synchronized void transfer(String from,String to,long now){
        if(from.isEmpty() || to.isEmpty()){clear();return;}
        if(!prune(from,now)){clear();return;}
        // Only prior cloud chat can follow a user-requested launch.
        turns.removeIf(turn->!turn.digest.isEmpty());
        scope=to;
    }
    synchronized void clear(){turns.clear();scope="";lastNow=Long.MIN_VALUE;}
    synchronized void expire(long now){if(!prune(scope,now))return;}
    private boolean prune(String source,long now){
        if(!scope.equals(source)){
            clear();
            scope=source;
        }
        if(now<lastNow){
            // Clock rollback: fail closed and keep rejecting until the clock catches up.
            turns.clear();
            return false;
        }
        lastNow=now;
        while(!turns.isEmpty() && now-turns.getFirst().at>=TTL)turns.removeFirst();
        return true;
    }
    synchronized void add(String source,String request,String answer,String digest,long now){
        if(!prune(source,now))return;
        if(source.isEmpty() || privateText(request) || privateText(answer)){clear();return;}
        if(turns.size()==3)turns.removeFirst();
        turns.addLast(new Exchange(now,request,answer,digest));
    }
    synchronized boolean visual(String source,long now){
        if(!prune(source,now))return false;
        return !turns.isEmpty() && !turns.getLast().digest.isEmpty();
    }
    synchronized List<Map<String,String>> read(String source,String digest,long now){
        if(!prune(source,now))return new ArrayList<>();
        List<Map<String,String>> result=new ArrayList<>();
        for(Exchange turn:turns)
            if(turn.digest.isEmpty() || turn.digest.equals(digest))result.add(turn.pair);
        return result;
    }
}
