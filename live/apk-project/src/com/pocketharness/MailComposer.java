package com.pocketharness.live;

import android.content.*;
import android.net.Uri;
import android.content.pm.*;
import java.util.*;

final class MailComposer {
    static final class Editors {
        final Map<String,String> labels=new LinkedHashMap<>();
        final String preferred;
        Editors(Context context){
            PackageManager pm=context.getPackageManager();
            Intent probe=new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"));
            for(ResolveInfo info:pm.queryIntentActivities(probe,PackageManager.MATCH_DEFAULT_ONLY)){
                ActivityInfo a=info.activityInfo;
                if(a==null || !a.exported || !a.enabled)continue;
                labels.put(a.packageName,a.applicationInfo.loadLabel(pm).toString().trim());
            }
            ComponentName handler=probe.resolveActivity(pm);
            // The Android chooser isn't a mail editor. Ask locally when there is no default.
            preferred=handler!=null && labels.containsKey(handler.getPackageName())?handler.getPackageName():null;
        }
        String named(String label){
            String match=null;
            for(Map.Entry<String,String> app:labels.entrySet()){
                if(!app.getValue().equalsIgnoreCase(label))continue;
                if(match!=null)return null;
                match=app.getKey();
            }
            return match;
        }
        String choices(){
            StringBuilder line=new StringBuilder("Say the mail app");
            int index=0;
            for(String label:labels.values()){
                if(index>=5)break;
                line.append("  ·  ").append(++index).append(". ").append(label);
            }
            return line.toString();
        }
        String pick(String words){
            String name=words.trim().replaceFirst("[.!?]$","");
            String pkg=named(name);
            if(pkg!=null)return pkg;
            int index=Ordinal.index(name,Math.min(5,labels.size()));
            return index<0?null:new ArrayList<>(labels.keySet()).get(index);
        }
    }
    static boolean supports(Context context,String pkg){
        if(pkg==null || pkg.isEmpty())return false;
        Intent probe=new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:")).setPackage(pkg);
        return probe.resolveActivity(context.getPackageManager())!=null;
    }
    static boolean open(Context context,MailDraft draft){return open(context,draft,null);}
    static boolean open(Context context,MailDraft draft,String pkg){
        if(!draft.name.isEmpty())return false;
        String uri="mailto:"+Uri.encode(draft.to,"@");
        if(!draft.subject.isEmpty())uri+="?subject="+Uri.encode(draft.subject);
        if(!draft.body.isEmpty())uri+=(draft.subject.isEmpty()?"?":"&")+"body="+Uri.encode(draft.body);
        Intent compose=new Intent(Intent.ACTION_SENDTO,Uri.parse(uri));
        if(pkg!=null)compose.setPackage(pkg);
        compose.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        try{
            context.startActivity(compose);
            return true;
        }catch(ActivityNotFoundException|SecurityException unavailable){return false;}
    }
}
