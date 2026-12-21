package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

final class PhoneCommand {
    final String kind, value;
    final ClockCommand clock;
    private PhoneCommand(String k,String v,ClockCommand c){kind=k; value=v; clock=c;}
    static PhoneCommand clock(ClockCommand alarm){return new PhoneCommand("clock","",alarm);}
    static PhoneCommand web(String query){return of("web",query);}
    private static PhoneCommand of(String k,String v){return new PhoneCommand(k,v,null);}
    private static final String SPEAKER="(?:(?:the|my) )?speakers?";
    private static final String AUDIO="(?:(?:the|my) )?(?:(?:music|media|audio|sound|speaker)(?: volume)?|speakers|volume"+
        "(?: (?:on|of) "+SPEAKER+"| of (?:the )?(?:current )?music)?)";
    private static final String SMALL="(?: a little| a bit| slightly| one step)?";
    private static final String UP="(?:(?:raise|increase|turn up) "+AUDIO+"|(?:turn )?"+AUDIO+" (?:up|increase)|(?:make (?:it|"+AUDIO+") )?louder)";
    private static final String DOWN="(?:(?:lower|decrease|reduce|turn down|slow down|cut down) "+AUDIO+"|(?:turn )?"+AUDIO+" (?:down|decrease)|(?:make (?:it|"+AUDIO+") )?(?:quieter|softer))";
    private static final String[][] ROUTES={
        {"battery","(?:what(?:'s| is) (?:my |the )?|show (?:my |the )?|check (?:my |the )?)?battery(?: level| percentage| status)?|how much battery(?: do i have| is left)?"},
        {"alarms","(?:show|open|check) (?:my |the )?alarms?"},
        {"wifi","(?:open |show |go to )?wi[ -]?fi(?: settings)?"},
        {"bluetooth","(?:open |show |go to )?blue ?tooth(?: settings)?"},
        {"display","(?:open |show )?(?:display|brightness) settings"},
        {"sound","(?:open |show )?(?:sound|volume) settings"},
        {"storage","(?:open |show |check )?(?:my )?storage(?: settings)?"},
        {"settings","(?:(?:open|launch|show|go to|start) )?(?:the |my )?(?:(?:phone|system|android|device) )?settings(?: app)?"},
        {"calendar","(?:open |show )(?:my |the )?calendar"},
        {"calculator","(?:open |launch )(?:the )?calculator"},
        {"browser","(?:open |launch )(?:the |my )?(?:web )?browser"},
        {"email","(?:open |show )(?:my )?(?:email|mail|inbox)"},
        {"dialer","(?:open |show )(?:the )?(?:dialer|dial pad|phone)"},
        {"camera","(?:open |launch )?(?:the )?camera"},
        {"musicsearch","play music for (.+)"},
        {"pause","pause(?: the| my)?(?: music| song| playback| media)?"},
        {"play","(?:resume|play)(?: the| my)? (?:music|song|playback|media)|resume"},
        {"next","(?:next|skip)(?: the)? (?:song|track)"},
        {"previous","(?:previous|last) (?:song|track)"},
        {"mute","mute(?: "+AUDIO+")?|silence "+AUDIO+"|(?:set|change) "+AUDIO+" to mute|(?:turn off|shut off|shut down) (?:the |my )?(?:sounds?|audio|media sound)|sound off"},
        {"unmute","(?:unmute|un mute)(?: "+AUDIO+")?"},
        {"level","(?:what(?:'s| is) |check |show )(?:(?:my|the) )?(?:(?:media|music|audio) )?volume(?: level)?|how loud is "+AUDIO},
        {"up",UP+SMALL},{"down",DOWN+SMALL},
        {"increase",UP+" by (.+?)(?: ?%| percent)"},
        {"decrease",DOWN+" by (.+?)(?: ?%| percent)"},
        {"volume","(?:(?:"+UP+"|"+DOWN+") to |(?:(?:set|change|adjust|turn) )?(?:(?:the|my) )?(?:(?:media|audio|music|sound) )?volume (?:to )?)(.+?)(?: ?%| percent)?"},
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
    private static final Pattern BRIGHTNESS=Pattern.compile(
        "(?i)^(?:(?:set|change|adjust|turn|raise|lower|increase|decrease|reduce) )?"+
        "(?:the |my )?(?:(?:display|screen|phone) )?brightness(?: level)? (?:up |down )?(?:to |at )?(?:the )?"+
        "(max(?:imum)?|min(?:imum)?|full|highest|lowest|brightest|dimmest|[0-9]{1,3}(?: ?%| percent)?|[a-z -]+ percent)(?: value| level)?$");
    private static final Pattern EXTREME=Pattern.compile(
        "(?i)^(?:set |use |turn on )?(max(?:imum)?|min(?:imum)?|full|highest|lowest) (?:screen |display )?brightness$");
    private static final Pattern LAUNCH=Pattern.compile(
        "(?i)^(?:open|launch|start|show|go to) (?:the |my )?([\\p{L}0-9][\\p{L}0-9 &_'’-]{0,44}?)( app)?(?:[.!] (.+))?$");
    // A separate permission instruction never authorizes any action on a system prompt.
    // Dispatch only the unambiguous launcher portion and return control to the user.
    private static PhoneCommand launch(String text){
        Matcher m=LAUNCH.matcher(text);
        if(!m.matches() || (m.group(2)==null && m.group(3)==null))return null;
        String app=m.group(1).trim();
        if(app.matches("(?i).*\\b(?:then|or|and|tap|press|type|click|grant|allow|delete|send|buy|call|install|confirm|permission|permissions)\\b.*"))return null;
        String extras=m.group(3);
        if(extras!=null && (!extras.matches("(?i)(?:grant|allow|clear|handle|review|accept|approve|dismiss) [a-z -]*\\bpermissions?\\b[a-z -]*")
            || extras.matches("(?i).*\\b(?:and|or|then|delete|send|open|pay|buy|install|call)\\b.*")))return null;
        if(app.matches("(?i)(?:(?:phone|system|android|device) )?settings"))return of("settings","");
        return of("app",app);
    }

    private static PhoneCommand brightness(String text){
        Matcher m=BRIGHTNESS.matcher(text);
        if(!m.matches()){
            m=EXTREME.matcher(text);
            if(!m.matches())return null;
        }
        String n=m.group(1).toLowerCase(Locale.US).replaceFirst("(?: ?%| percent)$","").replace('-',' ');
        if(n.matches("max(?:imum)?|full|highest|brightest"))return of("brightness","100");
        if(n.matches("min(?:imum)?|lowest|dimmest"))return of("brightness","0");
        int percent=n.trim().isEmpty()?-1:n.equals("one hundred")?100:ClockCommand.number(n);
        return percent<0 || percent>100?of("error","Use a screen brightness from 0 to 100%."):
            of("brightness",String.valueOf(percent));
    }

    private static final String YOUTUBE="(?:the )?you ?tube(?: app)?";
    private static final String TRANSPORT="(?:(?:tap|press|click|hit)(?: on)? (?:the )?)?(play|resume|pause)"
        +"(?: (?:the |this |my |current )?(?:video|playback|button|icon|it))?";
    private static final Pattern PLAYER=Pattern.compile("(?i)^(?:"
        +"(?:(?:(?:open|launch|go to) "+YOUTUBE+"[, ]+(?:and |then |and then )?|(?:in |on )?"+YOUTUBE+"[, ]+))"
        +TRANSPORT+"|"+TRANSPORT+"(?: (?:on |in |inside )?"+YOUTUBE+")?)$");
    static PhoneCommand playback(String raw){
        if(raw==null || raw.length()>180 || LiveRules.cancelled(raw))return null;
        String text=raw.trim().replaceAll("\\s+"," ").replaceFirst("[.!?]$","")
            .replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?) +)+","")
            .replaceFirst("(?i) please$","");
        Matcher m=PLAYER.matcher(text);
        if(!m.matches())return null;
        String verb=m.group(1)!=null?m.group(1):m.group(2);
        String kind=verb.equalsIgnoreCase("pause")?"pause":"play";
        return of(text.toLowerCase(Locale.ROOT).replace(" ","").contains("youtube")?"youtube"+kind:kind,"");
    }

    static PhoneCommand parse(String raw,Calendar now){
        PhoneCommand playback=playback(raw);
        if(playback!=null)return playback;
        if(raw.length()>480 || LiveRules.cancelled(raw)) return null;
        String text=raw.trim().replace("’","'").replaceAll("\\s+"," ").replaceFirst("(?i)^(?:please |can you |could you )+","")
            .replaceFirst("[.!?]$","").replaceFirst("(?i) please$","");
        if(text.matches("(?i).*\\bthen\\b.*|.*\\band (?:tap|open|type|send|call|delete|set|start|play|turn|search|go|press)\\b.*"))return null;
        if(text.matches("(?i)(?:search )?you ?tube for|directions to|navigate to|search for"))
            return of("error","Add a destination or search term.");
        if(text.matches("(?i)(?:mute|unmute|silence)(?: "+AUDIO+")? (?:for|until|after|in) .+"))
            return of("error","Timed mute isn’t available. Media volume is unchanged.");
        PhoneCommand light=brightness(text);
        if(light!=null)return light;
        PhoneCommand app=launch(text);
        if(app!=null)return app;
        ClockCommand c=ClockCommand.parse(text,now);
        if(c!=null) return new PhoneCommand("clock","",c);
        for(int j=0;j<ROUTES.length;j++){
            String[] route=ROUTES[j];
            Matcher m=PATTERNS[j].matcher(text);
            if(!m.matches())continue;
            String arg="";
            for(int i=1;i<=m.groupCount();i++)if(m.group(i)!=null)arg=m.group(i);
            if(route[0].equals("volume")||route[0].equals("increase")||route[0].equals("decrease")){
                arg=arg.replaceAll("(?i)(?<=[a-z])-(?=[a-z])"," ");
                int n=arg.equalsIgnoreCase("one hundred")?100:ClockCommand.number(arg.toLowerCase(Locale.US));
                if(n<0 || n>100)return of("error","Use a media volume from 0 to 100%");
                arg=String.valueOf(n);
            }
            return of(route[0],arg);
        }
        return null;
    }
}
