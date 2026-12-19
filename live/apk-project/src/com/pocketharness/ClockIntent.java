package com.pocketharness.live;

import android.content.Intent;
import android.provider.AlarmClock;
import java.util.*;

final class ClockIntent {
    static Intent build(ClockCommand c) {
        if(c.hour<0 && c.seconds==0) throw new IllegalArgumentException("Missing clock time");
        Intent request=new Intent(c.seconds>0?AlarmClock.ACTION_SET_TIMER:AlarmClock.ACTION_SET_ALARM);
        request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        request.putExtra(AlarmClock.EXTRA_SKIP_UI,true);
        if(c.seconds>0) request.putExtra(AlarmClock.EXTRA_LENGTH,c.seconds);
        else {
            request.putExtra(AlarmClock.EXTRA_HOUR,c.hour);
            request.putExtra(AlarmClock.EXTRA_MINUTES,c.minute);
            if(c.weekdays) request.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS,
                new ArrayList<>(Arrays.asList(Calendar.MONDAY,Calendar.TUESDAY,Calendar.WEDNESDAY,
                    Calendar.THURSDAY,Calendar.FRIDAY)));
        }
        return request;
    }

    // Construct requests without sending them or modifying the user's alarms.
    static boolean dryRun(){
        Calendar now=new GregorianCalendar(2026,0,1,16,0);
        Intent alarm=build(ClockCommand.parse("wake me up at seven thirty a m",now));
        Intent repeat=build(ClockCommand.parse("set a weekday alarm for 8 AM",now));
        Intent timer=build(ClockCommand.parse("start a twenty minute timer",now));
        return AlarmClock.ACTION_SET_ALARM.equals(alarm.getAction())
            && alarm.getIntExtra(AlarmClock.EXTRA_HOUR,-1)==7
            && alarm.getIntExtra(AlarmClock.EXTRA_MINUTES,-1)==30
            && !alarm.hasExtra(AlarmClock.EXTRA_DAYS)
            && alarm.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI,false)
            && Arrays.asList(2,3,4,5,6).equals(repeat.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS))
            && AlarmClock.ACTION_SET_TIMER.equals(timer.getAction())
            && timer.getIntExtra(AlarmClock.EXTRA_LENGTH,-1)==1200;
    }
}
