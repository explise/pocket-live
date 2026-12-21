package com.pocketharness.live;
import android.app.*;
import android.content.*;

final class LocalTools {
    static boolean open(Context c,String text){
        if(c.getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
        Class<? extends Activity> page;
        if(StatementAmounts.request(text)!=null)page=StatementActivity.class;
        else if(PhotoField.requested(text)!=null)page=PhotoActivity.class;
        else if(text.matches("(?i).*\\b(calendar|free slot|free time|minutes? (?:today|tomorrow)|minutes? (?:between|from)|meet)\\b.*")
            && (FreeSlot.parse(text)!=null || FreeSlot.guidance(text)!=null))page=AvailabilityActivity.class;
        else if(ServiceActivity.requested(text))page=ServiceActivity.class;
        else if(RoutePair.requested(text))page=DirectionsActivity.class;
        else return false;
        try{
            c.startActivity(new Intent(c,page).putExtra("request",text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        }catch(RuntimeException denied){
            android.widget.Toast.makeText(c,"Android couldn’t open the review.",0).show();
        }
        return true;
    }
}
