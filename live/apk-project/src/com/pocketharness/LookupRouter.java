package com.pocketharness.live;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only an explicit service suffix chooses a connection. Query content is never routing data. */
final class LookupRouter {
    enum Slot { PRIMARY, SECONDARY, ASK }
    private static final Pattern LOOKUP=Pattern.compile(
        "(?i)^look up (.{1,512}?) (?:with|using) (?:my )?(primary|secondary|connected) service[.?!]?$");
    private static final Pattern MANAGE=Pattern.compile(
        "(?i)^(?:connect|manage|disconnect) (?:a |my )?(?:(primary|secondary|public|connected|mcp) )?service[.?!]?$");
    final Slot slot;
    final String query;
    private LookupRouter(Slot slot,String query){this.slot=slot;this.query=query;}

    static LookupRouter parse(String text,boolean primary,boolean secondary){
        if(text==null || text.length()>600)return null;
        Matcher request=LOOKUP.matcher(text.trim()),manage=MANAGE.matcher(text.trim());
        String name,query="";
        if(request.matches()){
            query=request.group(1);
            name=request.group(2);
            if(LOOKUP.matcher("look up "+query).matches())return new LookupRouter(Slot.ASK,"");
        }else if(manage.matches())name=manage.group(1);
        else return null;
        Slot slot="secondary".equalsIgnoreCase(name)?Slot.SECONDARY:
            "primary".equalsIgnoreCase(name)?Slot.PRIMARY:
            primary && secondary?Slot.ASK:secondary?Slot.SECONDARY:Slot.PRIMARY;
        return new LookupRouter(slot,query);
    }
}
