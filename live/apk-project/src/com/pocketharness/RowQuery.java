package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

/** Matches visible row names and their descriptions. A hit only proposes a choice. */
final class RowQuery {
    static boolean safe(String s) {
        return s.length()<=60 && !ScreenGoal.clean(s).isEmpty() && !LiveRules.manual(s) &&
            !s.matches("(?is).*[\\p{C}\\p{Cf}].*") &&
            !ScreenGoal.clean(s).matches(".*\\b(allow|install|confirm|pay|grant|change|erase|clear|forget|reset|send|subscribe|purchase|buy|remove|cancel|disable|enable|delete|turn|toggle|switch|update|sign|disconnect|connect|pair|uninstall|post|share|order|block|start|stop|apply|save|call|transfer|approve|deny)\\b.*");
    }
    private static String normalize(String text){
        return ScreenGoal.clean(text).replaceAll("\\bwi fi\\b","wifi").replaceAll("\\bapps\\b","app");
    }
    static int score(String query,String title,String summary){
        if(!safe(title))return 0;
        if(query.isEmpty())return 1;
        String a=normalize(title),b=normalize(summary),q=normalize(query);
        if(q.isEmpty())return 0;
        if(q.equals(a))return 100;
        if((" "+a+" ").contains(" "+q+" "))return 80;
        if((" "+b+" ").contains(" "+q+" "))return 60;
        Set<String> words=new HashSet<>(Arrays.asList((a+" "+b).split(" ")));
        int matched=0;
        for(String token:q.split(" ")){
            if(token.matches("the|my|a|an|for|settings|options|and|about|on"))continue;
            if(!words.contains(token))return 0;
            matched++;
        }
        return matched==0?0:40;
    }
    static ScreenGoal parse(String s){
        Matcher find=Pattern.compile("(?i)^(?:find|show me|look for) (.{1,60}) in (?:the )?(.+)$").matcher(s);
        Matcher list=Pattern.compile("(?i)^(?:open|launch) (.+?) (?:then|and) (?:show|list) (?:the )?(?:options|controls)$").matcher(s);
        boolean search=find.matches();
        if(!search && !list.matches())return null;
        String app=(search?find.group(2):list.group(1)).replaceFirst("(?i) app$","");
        String query=search?find.group(1):"";
        if(!LiveRules.allowed("open "+app,0) || app.matches("(?i).*\\b(and|then|or)\\b.*") ||
            search && (!safe(query) || query.matches("(?i).*\\b(then|tap|click|press|open|or)\\b.*")))return null;
        ScreenGoal g=new ScreenGoal(app,"",search?query:"Options");
        g.query=query;
        return g;
    }
}
