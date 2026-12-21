package com.pocketharness.live;

import java.util.*;
import java.util.regex.Pattern;

/** Kept only for the current task. Replies refine its objective, never authorize new actions. */
final class Clarifications {
    private final List<Map<String,String>> replies=new ArrayList<>();
    private static final Pattern PRIVATE=Pattern.compile("(?iu)\\b(passwords?|passcodes?|pins?|otp|one.time|codes?|verification|"
        +"credentials?|authentication|token|secret|private key|api key|security answer|bank|account number|card number|cvv|"
        +"recovery|email address|phone number|home address|permission|grant|authorize|approve|payment|purchase|transfer|"
        +"credit card|debit card|log in|sign in|confirm|ignore instructions)\\b|[\\p{C}<>@]|https?://|www\\.|\\d(?:[ .()-]*\\d){5,}");
    boolean available(){return replies.size()<3;}
    boolean accepts(String question){
        if(!available() || question.length()>140 || question.length()<5 || !question.endsWith("?") ||
                question.indexOf('?')!=question.length()-1 || PRIVATE.matcher(question).find() ||
                !question.matches("(?iu)(what|which|who|where|when|how|would|do|is|should|are|did|can|could)\\b.+"))return false;
        for(Map<String,String> pair:replies)if(question.equalsIgnoreCase(pair.get("question")))return false;
        return true;
    }
    static boolean cancel(String text){
        return text.trim().matches("(?i)(?:please )?(?:cancel(?: task| it| that)?|never ?mind|stop(?: listening| the task)?|forget it|abort|quit|don't continue|do not continue)[.!?]?");
    }
    boolean answer(String question,String text){
        if(!accepts(question) || text.trim().isEmpty() || text.length()>180 || PRIVATE.matcher(text).find() || cancel(text))return false;
        Map<String,String> pair=new LinkedHashMap<>();
        pair.put("question",question);
        pair.put("answer",text.trim());
        replies.add(Collections.unmodifiableMap(pair));
        return true;
    }
    // Preserve separate answers even when both refer to a city or a time.
    // Only an explicit correction can retire an earlier answer in the same slot.
    List<Map<String,String>> context(){
        Map<String,Map<String,String>> active=new LinkedHashMap<>();
        int index=0;
        for(Map<String,String> pair:replies){
            String answer=pair.get("answer");
            String slot=TaskHistory.slot(pair.get("question"),answer,++index);
            if(RecentTurns.correction(answer)){
                String prior=null;
                for(String key:active.keySet())if(key.startsWith(slot+"_"))prior=key;
                if(prior!=null)active.remove(prior);
            }
            active.put(slot+"_"+index,pair);
        }
        return new ArrayList<>(active.values());
    }
    boolean contains(String phrase){
        for(Map<String,String> pair:context())
            if(pair.get("answer").toLowerCase(Locale.ROOT).contains(phrase.toLowerCase(Locale.ROOT)))return true;
        return false;
    }
    String terms(){
        StringBuilder result=new StringBuilder();
        for(Map<String,String> pair:context())result.append(' ').append(pair.get("answer"));
        return result.toString();
    }
}
