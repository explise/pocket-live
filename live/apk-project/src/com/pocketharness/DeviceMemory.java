package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.os.UserManager;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.regex.Pattern;

/** All callers run on the UI thread. No decrypted facts are cached across operations. */
final class DeviceMemory {
    static final String UNAVAILABLE="Couldn’t access encrypted memory. Unlock the device and try again.";
    private static final Pattern QUESTION=Pattern.compile(
        "(?i)^(?:(?:please,? |can you |could you )+)?(?:what|who|when|where)(?:['’]s| +is| +are) +.+$");

    static boolean locked(Context c){
        KeyguardManager guard=c.getSystemService(KeyguardManager.class);
        UserManager users=c.getSystemService(UserManager.class);
        return guard==null || guard.isKeyguardLocked() || guard.isDeviceLocked()
            || users==null || !users.isUserUnlocked();
    }

    static void migrate(Context c){
        if(locked(c))return;
        try{
            GoCredential.removePlaintext(Hybrid.prefs(c));
            if(MemoryVault.needsMigration(c))snapshot(c);
        }catch(RuntimeException unavailable){
            // A storage failure must not crash startup. Retry on next resume.
        }
    }

    /** null means unavailable. Never pass an empty replacement to storage on failure. */
    static Map<String,String> snapshot(Context c){
        if(locked(c))return null;
        try{return new MemoryVault(c).load();}
        catch(IOException|GeneralSecurityException|RuntimeException unavailable){return null;}
    }

    static boolean brief(Context c){
        Map<String,String> entries=snapshot(c);
        String style=entries==null?null:entries.get("reply style");
        return style!=null && style.matches("(?i)(brief|short|concise) (answers|replies|responses)");
    }

    private static boolean save(Context c,Map<String,String> entries){
        if(locked(c))return false;
        try{new MemoryVault(c).save(entries);return true;}
        catch(IOException|GeneralSecurityException|RuntimeException unavailable){return false;}
    }
    static boolean clear(Context c){
        return snapshot(c)!=null && save(c,Collections.emptyMap());
    }
    static MemoryBook.Result write(Context c,MemoryBook.Request request){
        if(locked(c))return new MemoryBook.Result("Unlock to use memory.");
        Map<String,String> entries=snapshot(c);
        if(entries==null)return new MemoryBook.Result(UNAVAILABLE);
        return apply(c,request,entries);
    }

    private static MemoryBook.Result apply(Context c,MemoryBook.Request request,Map<String,String> entries){
        Map<String,String> after=new TreeMap<>(entries);
        MemoryBook.Result result=MemoryBook.apply(request,after);
        if(!entries.equals(after) && !save(c,after))return new MemoryBook.Result(UNAVAILABLE);
        return result;
    }

    // Most commands never need a Keystore operation. Named questions can match any saved label.
    static boolean claims(Context c,String raw){
        String text=Hybrid.strip(raw);
        if(RecallSlot.command(text)!=RecallSlot.Command.NONE)return false;
        if(MemoryBook.parse(text,Collections.emptyMap())!=null)return true;
        if(!QUESTION.matcher(text).matches())return false;
        Map<String,String> entries=snapshot(c);
        return entries==null || MemoryBook.parse(text,entries)!=null;
    }

    static String handle(Context context,String raw,boolean spoken){
        String text=Hybrid.strip(raw);
        if(RecallSlot.command(text)!=RecallSlot.Command.NONE)return null;
        MemoryBook.Request local=MemoryBook.parse(text,Collections.emptyMap());
        if(local==null && !QUESTION.matcher(text).matches())return null;
        if(locked(context))return "Unlock to use memory.";
        if(local!=null && local.kind==MemoryBook.Kind.LIST){
            if(!text.equals(raw.trim()))return "Use memory directly on this device without asking DeepSeek.";
            MemoryActivity.open(context);
            return "Memory · Saved on this device";
        }
        Map<String,String> entries=snapshot(context);
        // An unreadable store must never turn a local lookup into a network question.
        if(entries==null)return UNAVAILABLE;
        MemoryBook.Request r=MemoryBook.parse(text,entries);
        if(r==null)return null;
        if(!text.equals(raw.trim()))return "Use memory directly on this device without asking DeepSeek.";
        MemoryBook.Result reply=apply(context,r,entries);
        if(reply.draft!=null){
            try{DraftActivity.launchReview(context,"",r.key,reply.draft,spoken);}
            catch(ActivityNotFoundException|SecurityException blocked){return "Can’t open draft review here.";}
        }
        return reply.text;
    }
}
