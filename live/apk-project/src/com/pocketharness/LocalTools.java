package com.pocketharness.live;
import android.app.*;
import android.content.*;

final class LocalTools {
    static boolean open(Context c,String text){
        if(c.getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
        String recipient=Arrival.recipient(text);
        if(recipient!=null){arrival(c,recipient);return true;}
        Class<? extends Activity> page;
        if(StatementAmounts.request(text)!=null)page=StatementActivity.class;
        else if(text.matches("(?i)^(?:please )?rename (?:these |my )?(?:files|photos|pictures|documents)\\b.*"))page=RenameActivity.class;
        else if(text.matches("(?i)^(?:please )?share .*\\b(?:photos|pictures|images)\\b.*"))page=PhotosActivity.class;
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
    static void arrival(Context c,String to){
        long now=System.currentTimeMillis();
        Arrival eta=Arrival.fresh(now,android.os.SystemClock.elapsedRealtime());
        if(eta==null){
            android.widget.Toast.makeText(c,"Compare routes and select a current arrival time first.",1).show();return;
        }
        try{
            c.startActivity(new Intent(c,MessageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("channel","sms").putExtra("recipient",to).putExtra("source","Selected arrival time")
                .putExtra("eta",eta.id).putExtra("body",eta.message(now,java.util.TimeZone.getDefault())));
        }catch(RuntimeException denied){android.widget.Toast.makeText(c,"Message review unavailable.",0).show();}
    }
}
