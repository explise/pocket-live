package com.pocketharness.live;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only constant public labels may leave an editor. Never pass its text or content description. */
final class FieldLabel {
    private static final String[] NAMES={"Search","Subject","Message","Email","Phone","First name","Last name","Name","Title","Address","Notes","Location"};
    private static final String[] TERMS={"search|query|find","subject","message|body|compose","email|e mail","phone|mobile","first name|given name","last name|family name","name","title","address","note|notes|description","location|destination"};
    private static final Pattern[] MATCH=new Pattern[TERMS.length];
    static {for(int i=0;i<MATCH.length;i++)MATCH[i]=Pattern.compile("\\b(?:"+TERMS[i]+")\\b");}
    private static String clean(CharSequence s){
        if(s==null)return "";
        return s.subSequence(0,Math.min(128,s.length())).toString().replaceAll("([a-z])([A-Z])","$1 $2")
            .toLowerCase(Locale.ROOT).replaceAll("[^a-z]+"," ");
    }
    static boolean strongSearch(CharSequence hint,String resource){
        String name=clean(hint).trim();
        String id=clean(resource==null?"":resource.substring(resource.lastIndexOf('/')+1)).trim();
        return name.matches("search( .*)?") || id.matches("(.* )?search( (src text|box|field|input|query|edit text|text|view))?");
    }
    static String get(CharSequence hint,String resource){
        String key=clean(hint)+" "+clean(resource==null?"":resource.substring(resource.lastIndexOf('/')+1));
        if(key.matches(".*\\b(password|pin|passcode|otp|secret|verification|cvv|card|token|passphrase)\\b.*"))return null;
        for(int i=0;i<MATCH.length;i++)if(MATCH[i].matcher(key).find())return NAMES[i];
        return "Text field";
    }
}
