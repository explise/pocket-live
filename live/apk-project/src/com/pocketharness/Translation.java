package com.pocketharness.live;

import java.util.*;

/** Data only. No model-controlled actions, targets, or recipients. */
final class Translation {
    final String language, english;
    final List<String> meanings=new ArrayList<>(), drafts=new ArrayList<>();
    static boolean requested(String text){
        return text.trim().matches("(?i)(?:please )?translate (?:this|the selected|that)(?: message| text)?(?: (?:in)?to english)?[.!?]?");
    }
    static boolean privateText(String text){
        return text==null || text.trim().isEmpty() || text.length()>500 ||
            text.matches("(?is).*(?:@|https?://|www\\.|\\p{Cf}|\\d(?:[ .()-]*\\d){5,}|\\b(?:otp|pin|password|token|verification|passcode|secret|api key|bank|card number)\\b).*");
    }
    private static String field(Object value,int limit){
        if(!(value instanceof String))throw new IllegalArgumentException();
        String text=((String)value).trim();
        if(privateText(text) || text.length()>limit || text.matches("(?s).*\\p{C}.*"))throw new IllegalArgumentException();
        return text;
    }
    Translation(String json)throws VisualJson.Error{
        Object raw=VisualJson.parse(json,8192,5);
        if(!(raw instanceof Map))throw new IllegalArgumentException();
        Map<?,?> result=(Map<?,?>)raw;
        language=field(result.get("language"),28);
        if(!language.matches("[A-Za-z -]+"))throw new IllegalArgumentException();
        english=field(result.get("english"),500);
        if(result.size()!=3 || !(result.get("replies") instanceof List))throw new IllegalArgumentException();
        List<?> options=(List<?>)result.get("replies");
        if(options.isEmpty() || options.size()>3)throw new IllegalArgumentException();
        for(Object option:options){
            if(!(option instanceof Map))throw new IllegalArgumentException();
            Map<?,?> pair=(Map<?,?>)option;
            if(pair.size()!=2)throw new IllegalArgumentException();
            meanings.add(field(pair.get("meaning"),130));
            drafts.add(field(pair.get("draft"),200));
        }
    }
}
