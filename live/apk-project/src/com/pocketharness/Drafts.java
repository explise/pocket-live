package com.pocketharness.live;

import java.util.*;

/** Convert a single proposal into a user-editable command. Never dispatch here. */
final class Drafts {
    static boolean eligible(String raw){
        return raw.length()<=220 && !LiveRules.cancelled(raw)
            && !raw.matches("(?is).*[\\p{Cc}\\p{Cf}\"“”].*")
            && !raw.matches("(?i).*\\b(?:says?|said|wrote|explain|quote|pretend|ignore|practicing|saying|forget it|scratch that|never mind|nevermind|then|tap|highlight|swipe|scroll|type|send|post|call|delete|purchase|pay|email|message|password|passcode|otp|pin code)\\b.*");
    }
    private static String literal(String text,Object slot){
        if(!(slot instanceof String))return null;
        String value=((String)slot).trim();
        int at=text.toLowerCase(Locale.ROOT).indexOf(value.toLowerCase(Locale.ROOT));
        return value.length()>0 && at>=0 && at+value.length()<=text.length()
            && text.regionMatches(true,at,value,0,value.length())?text.substring(at,at+value.length()):null;
    }
    static LiveReply suggest(String raw,Decoder.Call call){
        if(!eligible(raw))return null;
        String text=raw.trim().replaceFirst("[.!?]$","");
        String draft=null, hint="Edit this command before running it.";
        Map<String,Object> args=call.args;
        switch(call.name){
            case "web_search":
            case "get_weather":
                // Keep locations, dates and qualifiers even when slot extraction misses them.
                draft="Search for "+text;
                hint="Run to share this question with your search app.";
                break;
            case "play_music":
                String query=literal(text,args.get("query"));
                if(!text.matches("(?i).*\\b(?:play|listen|hear|music|song|songs|album|playlist|tunes|track|tracks|artist|band|radio|rock|jazz|rap|pop|classical)\\b.*"))return null;
                if(query==null){
                    if(args.containsKey("query") || !text.matches("(?i)(?:please |can you |could you )*(?:play|resume|start)(?: me)?(?: some| the| a| my)?(?: music| songs?| tunes| tracks?)(?: please| now)?"))return null;
                    draft="Play music";
                }else{
                    draft="Play music for "+query;
                    hint="Run to send this search to your media player.";
                }
                break;
            case "navigate_to":
                String destination=literal(text,args.get("destination"));
                if(destination==null || args.size()!=1 || destination.equalsIgnoreCase(text)
                    || !text.matches("(?i).*\\b(?:directions?|route|drive|navigate|take me|how (?:do|can) i get|maps?)\\b.*"))return null;
                draft="Directions to "+destination;
                hint="Run to open directions in Maps.";
                break;
            case "toggle_wifi":draft="Open Wi-Fi settings";break;
            case "toggle_bluetooth":draft="Open Bluetooth settings";break;
            case "set_brightness":draft="Open display settings";break;
            case "set_volume":
                if(text.matches("(?i).*\\b(?:mic|microphone|calls?|ringer|ringtone|notifications?|alarms?|vibrate|voice|speak|talk|talking|until|after|minutes?|hours?|seconds?)\\b.*"))return null;
                String action=String.valueOf(args.get("action"));
                if(action.equals("mute") && text.matches("(?i).*\\bmute\\b.*"))draft="Mute media";
                else if(action.matches("up|down"))draft="Volume "+action;
                else draft="Open sound settings";
                break;
            case "media_control":
                String control=String.valueOf(args.get("action"));
                if(!text.matches("(?i).*\\b(?:music|playback|media|audio|songs?|tracks?|tunes?)\\b.*")
                    || text.matches("(?i).*\\b(?:queue|add|playlist|library|after|before)\\b.*"))return null;
                if(control.matches("next|previous") && text.matches("(?i).*\\b"+control+"\\b.*"))draft=control+" song";
                else if(control.matches("pause|resume") && text.matches("(?i).*\\b"+control+"\\b.*"))draft=control+" music";
                break;
            case "open_app":
                String app=literal(text,args.get("app_name"));
                if(app!=null)draft="Open "+app;
                break;
            case "set_alarm":
                // Avoid silently losing dates, labels or an unspecified AM/PM.
                return new LiveReply("Alarm","What time should I use?","Include AM or PM, or open Clock for a specific date.",-1,"Show my alarms");
            case "set_timer":
                return new LiveReply("Timer","How long should it run?","Try “Start a timer for five minutes and thirty seconds”.",-1);
            default:return null;
        }
        if(draft==null)return null;
        PhoneCommand parsed=PhoneCommand.parse(draft,Calendar.getInstance());
        if(parsed==null || parsed.kind.matches("error|clock"))return null;
        if(call.name.equals("open_app") && !parsed.kind.matches("calendar|calculator|browser|camera|email|settings|dialer|wifi|bluetooth|alarms"))return null;
        String title=draft;
        if(parsed.kind.equals("web"))title=raw.trim();
        if(parsed.kind.equals("musicsearch"))title=parsed.value;
        return new LiveReply("Suggestion",title,hint,-1,draft);
    }
}
