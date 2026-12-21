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
            if(!c.label.isEmpty())request.putExtra(AlarmClock.EXTRA_MESSAGE,c.label);
            request.putExtra(AlarmClock.EXTRA_HOUR,c.hour);
            request.putExtra(AlarmClock.EXTRA_MINUTES,c.minute);
            if(c.schedule==ClockCommand.Schedule.WEEKDAYS) request.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS,
                new ArrayList<>(Arrays.asList(Calendar.MONDAY,Calendar.TUESDAY,Calendar.WEDNESDAY,
                    Calendar.THURSDAY,Calendar.FRIDAY)));
            else if(c.schedule==ClockCommand.Schedule.WEEKENDS) request.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, new ArrayList<>(Arrays.asList(Calendar.SATURDAY,Calendar.SUNDAY)));
            else if(c.schedule==ClockCommand.Schedule.DAILY) request.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, new ArrayList<>(Arrays.asList(1,2,3,4,5,6,7)));
        }
        return request;
    }

    // Construct requests without sending them or modifying the user's alarms.
    static boolean dryRun(){
        Calendar now=new GregorianCalendar(2026,0,1,16,0);
        Intent alarm=build(ClockCommand.parse("wake me up at seven thirty a m",now));
        Intent repeat=build(ClockCommand.parse("set a weekday alarm for 8 AM",now));
        Intent timer=build(ClockCommand.parse("start a twenty minute timer",now));
        Intent mixed=build(ClockCommand.parse("start a timer for an hour and twenty minutes",now));
        Intent weekend=build(ClockCommand.parse("wake me at half past six am on weekends",now));
        Intent daily=build(ClockCommand.parse("set a daily alarm at 8 pm",now));
        return mixed.getIntExtra(AlarmClock.EXTRA_LENGTH,-1)==4800
            && Arrays.asList(7,1).equals(weekend.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS))
            && weekend.getIntExtra(AlarmClock.EXTRA_MINUTES,-1)==30
            && Arrays.asList(1,2,3,4,5,6,7).equals(daily.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS))
            && AlarmClock.ACTION_SET_ALARM.equals(alarm.getAction())
            && alarm.getIntExtra(AlarmClock.EXTRA_HOUR,-1)==7
            && alarm.getIntExtra(AlarmClock.EXTRA_MINUTES,-1)==30
            && !alarm.hasExtra(AlarmClock.EXTRA_DAYS)
            && alarm.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI,false)
            && Arrays.asList(2,3,4,5,6).equals(repeat.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS))
            && AlarmClock.ACTION_SET_TIMER.equals(timer.getAction())
            && timer.getIntExtra(AlarmClock.EXTRA_LENGTH,-1)==1200;
    }
}
