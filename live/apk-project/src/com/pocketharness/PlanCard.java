package com.pocketharness.live;

import android.content.Context;
import java.util.*;
import java.util.regex.Pattern;

/** Model proposals are displayed only. Draft buttons contain validated single commands. */
final class PlanCard {
    private static Decoder parser;
    private static final Pattern request=Pattern.compile("(?i)^(?:preview|plan|show my plan for)(?:\\s+|$)");
    static boolean requested(String text){return request.matcher(text.trim()).find();}
    private static String duration(int seconds){
        int h=seconds/3600, m=seconds/60%60, s=seconds%60;
        String result="";
        if(h>0)result+=h+" hr ";
        if(m>0)result+=m+" min ";
        if(s>0)result+=s+" sec";
        return result.trim();
    }
    private static String clean(Object value){
        return String.valueOf(value).replaceAll("[\\p{Cc}\\p{Cf}]"," ").replace('_',' ').trim();
    }
    private static String title(String key){
        String s=clean(key);
        return Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    static String describe(Decoder.Call c,List<String> drafts){
        Map<String,Object> a=c.args;
        switch(c.name){
            case "set_timer":
                int seconds=(Integer)a.get("duration_seconds");
                if(a.size()==1&&seconds%60==0&&seconds<=86400)
                    drafts.add("Start a "+seconds/60+" minute timer");
                return "Timer for "+duration(seconds)+(a.containsKey("label")?"  ·  "+clean(a.get("label")):"");
            case "set_alarm":
                String time=(String)a.get("time");
                if(a.size()==1)drafts.add("Set an alarm for "+time);
                return "Alarm at "+time+(a.containsKey("repeat")?"  ·  "+a.get("repeat"):"")+
                    (a.containsKey("label")?"  ·  "+clean(a.get("label")):"");
            case "set_volume":case "set_brightness":
                String label=c.name.equals("set_volume")?"Volume":"Brightness";
                return label+"  ·  "+(a.containsKey("level")?a.get("level")+"%":a.get("action"));
            case "open_app":return "Open "+clean(a.get("app_name"));
            case "toggle_bluetooth":return "Bluetooth  ·  "+a.get("state");
            case "toggle_wifi":return "Wi-Fi  ·  "+a.get("state");
            case "toggle_flashlight":return "Flashlight  ·  "+a.get("state");
            case "play_music":return a.containsKey("query")?"Play "+clean(a.get("query")):"Play music";
            case "web_search":return "Search for "+clean(a.get("query"));
            case "get_current_datetime":return "Check date and time";
            default:
                StringBuilder text=new StringBuilder(title(c.name));
                for(Map.Entry<String,Object> item:a.entrySet())
                    text.append("  ·  ").append(title(item.getKey())).append(" ").append(clean(item.getValue()));
                return text.toString();
        }
    }
    private static LiveReply unclear(){
        return new LiveReply("Preview","What would you like to do?","Try “Preview set a 10 minute timer and open Calendar”.",-1);
    }
    static synchronized LiveReply suggest(Context ctx,String text){
        if(!Drafts.eligible(text))return null;
        try{
            if(parser==null)parser=new Decoder(new PhoneNet(ctx.getApplicationContext().getAssets()));
            List<Decoder.Call> calls=parser.parse(text);
            return calls.size()==1?Drafts.suggest(text,calls.get(0)):null;
        }catch(Exception|LinkageError unavailable){return null;}
    }
    static synchronized LiveReply infer(Context ctx,String text){
        String q=request.matcher(text.trim()).replaceFirst("").trim();
        if(q.isEmpty()||q.length()>260||LiveRules.cancelled(Repair.resolve(q))||
            q.matches("(?is).*\\b(?:says?|said|wrote|explain|quote|pretend|ignore|meaning of|practicing|saying|what does)\\b.*"))return unclear();
        if(q.matches("(?i).+\\b(?:tap|highlight|swipe|scroll|point to)\\b.*")){
            return new LiveReply("Draft only","Screen steps",q,-1);
        }
        try{
            if(parser==null)parser=new Decoder(new PhoneNet(ctx.getApplicationContext().getAssets()));
            List<Decoder.Call> calls=parser.parse(q);
            if(calls.isEmpty())return unclear();
            StringBuilder body=new StringBuilder();
            List<String> drafts=new ArrayList<>();
            int i=0;
            for(Decoder.Call call:calls){
                if(i>0)body.append('\n');
                if(calls.size()>1)body.append(++i).append("    ");
                body.append(describe(call,drafts));
            }
            if(!drafts.isEmpty())body.append("\n\nChoose a draft to edit.");
            return new LiveReply("Preview only",calls.size()>1?calls.size()+" steps":"One step",
                body.toString(),-1,drafts.toArray(new String[0]));
        }catch(Exception|LinkageError error){
            return new LiveReply("Preview","Planner unavailable","Try a direct command instead.",-1);
        }
    }
}
