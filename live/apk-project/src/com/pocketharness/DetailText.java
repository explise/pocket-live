package com.pocketharness.live;
import java.util.regex.*;
final class DetailText {
    final String field,to;
    private DetailText(String field,String to){this.field=field;this.to=to;}
    static DetailText parse(String text){
        Matcher m=Pattern.compile("(?i)^(?:please )?(?:text|message|send) (?:that|this|the) (value|number|"+VisibleValue.FIELDS+")(?: number)? to ([\\p{L}0-9+(). '-]{1,65})[!?]?$").matcher(text);
        if(!m.matches())return null;
        String target=m.group(2).trim().replaceFirst("\\.$","");
        return new DetailText(m.group(1),target);
    }
    boolean matches(VisibleValue a){
        return a!=null && a.index>=0 && (field.matches("(?i)value|number") || field.equalsIgnoreCase(a.field))
            && (AssistantRequest.number(to) || to.matches("[\\p{L}][\\p{L} .'-]{0,48}") &&
                !to.matches("(?i).*\\b(and|or|then|everyone|them|all)\\b.*"));
    }
    static boolean current(String expected,String active,long until,long now){
        return expected!=null && !expected.isEmpty() && expected.equals(active) && now<until;
    }
}
