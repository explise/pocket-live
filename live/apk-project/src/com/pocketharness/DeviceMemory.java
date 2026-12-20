package com.pocketharness.live;

import android.app.*;
import android.content.*;
import java.util.*;

/** All callers run on the UI thread. The memory store is independent of cloud credentials. */
final class DeviceMemory {
    private static final String FILE="pocket_local_memory_v1";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(FILE,Context.MODE_PRIVATE);}
    static Map<String,String> snapshot(Context c){
        Map<String,String> out=new TreeMap<>();
        for(Map.Entry<String,?> e:prefs(c).getAll().entrySet())
            if(e.getValue() instanceof String)out.put(e.getKey(),(String)e.getValue());
        return out;
    }
    static boolean locked(Context c){return c.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    static boolean brief(Context c){
        String style=prefs(c).getString("reply style","");
        return style.matches("(?i)(brief|short|concise) (answers|replies|responses)");
    }
    static void clear(Context c){if(!locked(c))prefs(c).edit().clear().apply();}
    static MemoryBook.Result write(Context c,MemoryBook.Request request){
        if(locked(c))return new MemoryBook.Result("Unlock to use memory.");
        Map<String,String> before=snapshot(c),after=new TreeMap<>(before);
        MemoryBook.Result answer=MemoryBook.apply(request,after);
        if(!before.equals(after)){
            SharedPreferences.Editor edit=prefs(c).edit();
            for(String k:before.keySet())if(!after.containsKey(k))edit.remove(k);
            for(String k:after.keySet())if(!after.get(k).equals(before.get(k)))edit.putString(k,after.get(k));
            edit.apply();
        }
        return answer;
    }
    static String handle(Context context,String raw,boolean spoken){
        String text=Hybrid.strip(raw);
        if(RecallSlot.command(text)!=RecallSlot.Command.NONE)return null;
        MemoryBook.Request r=MemoryBook.parse(text,snapshot(context));
        if(r==null)return null;
        if(locked(context))return "Unlock to use memory.";
        if(!text.equals(raw.trim()))return "Use memory directly on this device without asking DeepSeek.";
        if(r.kind==MemoryBook.Kind.LIST){
            MemoryActivity.open(context);
            return "Memory · Saved on this device";
        }
        MemoryBook.Result reply=write(context,r);
        if(reply.draft!=null){
            try{DraftActivity.launchReview(context,"",r.key,reply.draft,spoken);}
            catch(ActivityNotFoundException|SecurityException blocked){return "Can’t open draft review here.";}
        }
        return reply.text;
    }
}
