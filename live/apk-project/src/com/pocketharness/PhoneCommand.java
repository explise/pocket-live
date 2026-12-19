package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

final class PhoneCommand {
    final String kind, value;
    final ClockCommand clock;
    private PhoneCommand(String k,String v,ClockCommand c){kind=k; value=v; clock=c;}
    private static PhoneCommand of(String k,String v){return new PhoneCommand(k,v,null);}
    private static final String[][] ROUTES={
        {"battery","(?:what(?:'s| is) (?:my |the )?|show (?:my |the )?|check (?:my |the )?)?battery(?: level| percentage| status)?|how much battery(?: do i have| is left)?"},
        {"alarms","(?:show|open|check) (?:my |the )?alarms?"},
        {"wifi","(?:open |show |go to )?wi[ -]?fi(?: settings)?"},
        {"bluetooth","(?:open |show |go to )?blue ?tooth(?: settings)?"},
        {"display","(?:open |show )?(?:display|brightness) settings"},
        {"sound","(?:open |show )?(?:sound|volume) settings"},
        {"storage","(?:open |show |check )?(?:my )?storage(?: settings)?"},
        {"settings","(?:open |show )?(?:phone )?settings"},
        {"calendar","(?:open |show )(?:my |the )?calendar"},
        {"calculator","(?:open |launch )(?:the )?calculator"},
        {"browser","(?:open |launch )(?:the |my )?(?:web )?browser"},
        {"email","(?:open |show )(?:my )?(?:email|mail|inbox)"},
        {"dialer","(?:open |show )(?:the )?(?:dialer|dial pad|phone)"},
        {"camera","(?:open |launch )?(?:the )?camera"},
        {"pause","pause(?: the| my)?(?: music| song| playback| media)?"},
        {"play","(?:resume|play)(?: the| my)? (?:music|song|playback|media)|resume"},
        {"next","(?:next|skip)(?: the)? (?:song|track)"},
        {"previous","(?:previous|last) (?:song|track)"},
        {"up","(?:turn (?:the )?(?:media )?volume up|turn up (?:the )?volume|(?:media )?volume up|louder)"},
        {"down","(?:turn (?:the )?(?:media )?volume down|turn down (?:the )?volume|(?:media )?volume down|quieter)"},
        {"volume","(?:set |change )?(?:the )?(?:media )?volume (?:to )?(.+?)(?: ?%| percent)?"},
        {"directions","(?:navigate to|get directions to|directions to|take me to) (.+)"},
        {"maps","(?:find|show|search for|search) (.+) (?:in|on) (?:google )?maps|(?:search (?:google )?maps for|show me on maps) (.+)"},
        {"maps","(?:find|show me) (.+ (?:near me|nearby))"},
        {"youtube","(?:search|find|look up|play) (?:for )?(.+) on you ?tube|(?:search )?you ?tube (?:for )?(.+)"},
        {"web","(?:search (?:the web |google )?for|google|look up) (.+)"}
    };
    private static final Pattern[] PATTERNS=new Pattern[ROUTES.length];
    static {
        for(int i=0;i<ROUTES.length;i++)PATTERNS[i]=Pattern.compile(ROUTES[i][1],Pattern.CASE_INSENSITIVE);
    }
    static PhoneCommand parse(String raw,Calendar now){
        if(raw.length()>480 || LiveRules.cancelled(raw)) return null;
        String text=raw.trim().replace("’","'").replaceAll("\\s+"," ").replaceFirst("(?i)^(?:please |can you |could you )+","")
            .replaceFirst("[.!?]$","").replaceFirst("(?i) please$","");
        if(text.matches("(?i).*\\bthen\\b.*|.*\\band (?:tap|open|type|send|call|delete|set|start|play|turn|search|go|press)\\b.*"))return null;
        if(text.matches("(?i)(?:search )?you ?tube for|directions to|navigate to|search for"))
            return of("error","Add a destination or search term.");
        ClockCommand c=ClockCommand.parse(text,now);
        if(c!=null) return new PhoneCommand("clock","",c);
        for(int j=0;j<ROUTES.length;j++){
            String[] route=ROUTES[j];
            Matcher m=PATTERNS[j].matcher(text);
            if(!m.matches())continue;
            String arg="";
            for(int i=1;i<=m.groupCount();i++)if(m.group(i)!=null)arg=m.group(i);
            if(route[0].equals("volume")){
                int n=arg.equalsIgnoreCase("one hundred")?100:ClockCommand.number(arg.toLowerCase(Locale.US));
                if(n<0 || n>100)return of("error","Use a media volume from 0 to 100%");
                arg=String.valueOf(n);
            }
            return of(route[0],arg);
        }
        return null;
    }
}
