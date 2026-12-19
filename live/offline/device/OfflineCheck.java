package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.Calendar;

/** In-process Android smoke tests. No microphone, live clock changes or external intents. */
public class OfflineCheck extends Instrumentation {
    @Override public void onCreate(Bundle options){super.onCreate(options);start();}
    @Override public void onStart(){
        Bundle checks=new Bundle();
        try {
            Context ctx=getTargetContext();
            boolean voice=Offline.selfTest(ctx).equalsIgnoreCase("open clock");
            checks.putBoolean("speech",voice);
            boolean clock=ClockIntent.dryRun();
            checks.putBoolean("clock",clock);
            boolean model=Offline.english(ctx).plan("Open Settings then tap Display").size()==2;
            checks.putBoolean("planner",model);
            boolean battery=PhoneActions.run(ctx,PhoneCommand.parse("check my battery",Calendar.getInstance())).startsWith("Battery");
            checks.putBoolean("battery",battery);
            finish(voice && clock && model && battery?Activity.RESULT_OK:Activity.RESULT_CANCELED,checks);
        }catch(Throwable t){
            checks.putString("error",t.toString());finish(Activity.RESULT_CANCELED,checks);
        }
    }
}
