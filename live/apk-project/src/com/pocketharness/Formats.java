package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
import com.pocketharness.live.Decoder.Call;

final class Formats {
    private static String lower(String q){return q.toLowerCase(Locale.ROOT).replace('’','\'');}
    private static boolean has(String q,String pattern){
        return Pattern.compile("\\b(?:"+pattern+")\\b",Pattern.CASE_INSENSITIVE).matcher(q).find();
    }
    static boolean negative(String q){
        String s=lower(q);
        return s.matches("^(?:(?:please|hey|actually|ok|okay)[ ,]+)*(?:don't|do not|never|no need to|stop trying to|cancel (?:that|my|the) .+ request)\\b.*")
            ||s.matches("^(?:please )?(?:send|compose|draft|write|read|check|open) (?:an? |my |the )?(?:e-?mail|inbox)\\b.*");
    }
    static Call apply(String q,Call a,int count){
        String s=lower(q);
        Map<String,Object> args=a.args;
        Matcher m;
        if(a.name.equals("cancel_alarm") && s.matches(".*\\b(?:make|have) (?:my |the |an )?alarm (?:go off|ring|sound) at .*") && args.containsKey("time")){
            return new Call("set_alarm").put("time",args.get("time"));
        }
        switch(a.name){
            case "set_brightness":case "set_volume":
                Integer level=(Integer)args.get("level");
                if(level!=null){
                    if(level<0||level>100)return null;
                    args.remove("action");
                }else if(!args.containsKey("action"))return null;
                else if(count==1){
                    if(has(s,"(?:too|very|so) (?:loud|bright)"))a.put("action","down");
                    else if(has(s,"(?:too|very|so) (?:quiet|dark|dim)"))a.put("action","up");
                    else if(a.name.equals("set_volume")&&has(s,"unmute"))a.put("action","unmute");
                }
                break;
            case "set_alarm":
                if(has(s,"weekends?|saturdays? and sundays?"))a.put("repeat","weekends");
                else if(has(s,"weekdays?|monday (?:to|through) friday"))a.put("repeat","weekdays");
                else if(has(s,"daily|every day|every morning"))a.put("repeat","daily");
                break;
            case "set_timer":
                if(count==1){
                    m=Pattern.compile("\\b(?:\\d+|one|two|three|four|five) hours? (?:and )?\\d+ (?:minutes?|mins?)\\b").matcher(s);
                    if(m.find())a.put("duration_seconds",Values.duration(m.group(),1));
                }
                if((Integer)args.get("duration_seconds")<=0)return null;
                break;
            case "play_music":
                if(count==1&&args.containsKey("query")){
                    m=Pattern.compile("(?i)(?:please )?(?:play|put on) (?:some )?(.+?)(?: please)?[.!?]*").matcher(q);
                    if(m.matches()&&!has(m.group(1),"playlist|my|music|songs?|something|anything|me|that|on|for|while|to|and|then|please"))a.put("query",m.group(1));
                    m=Pattern.compile("(?i)play (.+? and .+?)(?: please)?[.!?]*").matcher(q);
                    if(m.matches()&&!has(s,"then|turn|switch|set|also|after|music|songs?|playlist"))a.put("query",m.group(1));
                }
                break;
            case "web_search":
                m=Pattern.compile("(?i)(?:please )?(?:google|search(?: the web)?(?: for)?|look up) (.+?)(?: please)?[.!?]*").matcher(q);
                if(count==1&&m.matches())a.put("query",m.group(1));
                break;
            case "send_message":
                String recipient=(String)args.get("recipient"), message=(String)args.get("message");
                if(count==1){
                    int pos=s.indexOf(lower(message));
                    String prefix=pos<0?s:s.substring(0,pos);
                    if(has(prefix,"sms|text message"))a.put("app","sms");
                    else if(has(prefix,"whats ?app"))a.put("app","whatsapp");
                    else if(has(prefix,"telegram"))a.put("app","telegram");
                }
                m=Pattern.compile("(?i)"+Pattern.quote(recipient)+"\\s+(.+)").matcher(message);
                if(m.matches()&&s.indexOf(lower(recipient))==s.lastIndexOf(lower(recipient)))a.put("message",m.group(1));
                break;
            case "make_call":
                if(has(s,"video[ -]?call"))a.put("video",true);
                break;
        }
        return a;
    }

    static List<Call> scope(String q,List<Call> calls){
        if(calls.size()<2)return calls;
        boolean music=false,valid=true;
        for(Call a:calls){
            switch(a.name){
                case "play_music":music=true;break;
                case "toggle_flashlight":valid&=has(q,"flash ?light|torch|light|dark|see|bright");break;
                case "toggle_wifi":valid&=has(q,"wi[ -]?fi|wireless|internet|network");break;
                case "toggle_bluetooth":valid&=has(q,"bluetooth|blue tooth|bt|headphones?|earbuds?");break;
                case "set_volume":valid&=has(q,"volume|loud\\w*|quiet\\w*|sound|mute|unmute|silence|hear|down|up");break;
                case "set_brightness":valid&=has(q,"bright\\w*|display|screen|dim\\w*|dark\\w*|light\\w*");break;
            }
        }
        if(valid)return calls;
        Matcher m=Pattern.compile("(?i)(?:please )?play (.+?)[.!?]*").matcher(q);
        if(music&&m.matches()&&!has(q,"then|also|turn|switch|next|after"))
            return Collections.singletonList(new Call("play_music").put("query",m.group(1)));
        return Collections.emptyList();
    }
    static List<Call> repeated(String text){
        String q=lower(text).replaceFirst("[.!?]+$","");
        Matcher alarm=Pattern.compile("^(?:please )?(?:(?:set|start|create|add|schedule) (?:me )?)?(?:(?:two |three |2 |3 )?alarms|an alarm|alarm) (?:for |at )?(.+)").matcher(q);
        boolean isAlarm=alarm.matches();
        if(!isAlarm&&!q.contains("timers")&&q.indexOf("timer")==q.lastIndexOf("timer"))return null;
        String body=isAlarm?alarm.group(1).split("[.!?] +",2)[0]:
            q.replaceFirst("^(?:please )?(?:set|start|create|give me|run) (?:me )?","").replaceFirst("^timers? (?:for )?","");
        String[] parts=body.split(",\\s*(?:and )?| (?:and|plus|then) ");
        if(parts.length<2||parts.length>3)return null;
        List<Call> calls=new ArrayList<>();
        String units="(hours?|hrs?|minutes?|mins?|seconds?|secs?)";
        Matcher shared=Pattern.compile(units+"$").matcher(parts[parts.length-1]);
        String suffix=shared.find()&&q.contains("timers")?" "+shared.group():"";
        int periods=0;
        for(String part:parts){
            if(isAlarm){
                if(!part.matches("(?:(?:another |one )?(?:at |for )?)?(?:[01]?\\d|2[0-3])(?::[0-5]\\d)?(?: ?[ap]m)?"))return null;
                if(part.endsWith("am")||part.endsWith("pm"))periods++;
                String time=Values.clock(part.replaceFirst("^(?:another |one )(?:at |for )",""));
                if(time==null)return null;
                calls.add(new Call("set_alarm").put("time",time));
            }else{
                if(part.matches("\\d+"))part+=suffix;
                if(!part.matches("(?:(?:start|set) )?(?:(?:a|another|an) )?(?:timer for )?[a-z0-9 -]+?[ -]?"+units+"(?: timer)?"))return null;
                String duration=part.replaceFirst("^(?:(?:start|set) )?(?:(?:a|another|an) )?(?:timer for )?","");
                if(!Values.digits(duration).matches("\\d+ *"+units+"(?: timer)?"))return null;
                Integer seconds=Values.duration(duration,1);
                if(seconds==null||seconds<1||seconds>86400)return null;
                calls.add(new Call("set_timer").put("duration_seconds",seconds));
            }
        }
        return periods==0||periods==parts.length?calls:null;
    }
}
