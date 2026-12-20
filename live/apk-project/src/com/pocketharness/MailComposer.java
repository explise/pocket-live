package com.pocketharness.live;

import android.content.*;
import android.net.Uri;

final class MailComposer {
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
