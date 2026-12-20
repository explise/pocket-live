package com.pocketharness.live;

import java.util.List;
import java.util.Locale;

/** Restrict speech to installed English packs. No network language fallback. */
final class EnglishLocale {
    private EnglishLocale() {}
    static String choose(String preferred,List<String> installed){
        if(installed==null)return null;
        String want=preferred==null?"":preferred.replace('_','-');
        String first=null;
        for(String value:installed){
            if(value==null || !value.matches("(?i)en(?:[-_][a-z]{2})?"))continue;
            String tag=Locale.forLanguageTag(value.replace('_','-')).toLanguageTag();
            if(tag.equalsIgnoreCase(want))return tag;
            if(first==null || tag.equals("en-US"))first=tag;
        }
        return first;
    }
}
