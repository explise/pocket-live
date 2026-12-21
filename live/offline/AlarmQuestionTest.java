package com.pocketharness.live;

import java.util.*;

public final class AlarmQuestionTest {
    static final Calendar NOW=new GregorianCalendar(2026, 0, 1, 16, 5);
    static final class ClockReceiver {
        int count;
        ClockCommand alarm;
        void accept(ClockCommand next){
            if(next!=null && next.hour>=0){count++;alarm=next;}
        }
    }
    public static void main(String[] args){
        AlarmQuestion q=new AlarmQuestion();
        ClockReceiver receiver=new ClockReceiver();
        assert q.offer("Wake me at eight on weekends",NOW,100);
        receiver.accept(q.take("in the morning",NOW,200));
        receiver.accept(q.take("in the morning",NOW,201));
        assert receiver.count==1;
        assert receiver.alarm.hour==8 && receiver.alarm.schedule==ClockCommand.Schedule.WEEKENDS;
        assert q.offer("Set a weekday alarm for 9:15 PM in the morning called School",NOW,300);
        receiver.accept(q.take("actually 7:45 AM",NOW,301));
        assert receiver.count==2;
        assert receiver.alarm.hour==7 && receiver.alarm.minute==45;
        assert receiver.alarm.schedule==ClockCommand.Schedule.WEEKDAYS && "School".equals(receiver.alarm.label);
        assert !q.offer("Set an alarm for 18:05",NOW,300);
        assert !q.offer("Set an alarm in 20 minutes",NOW,300);
        assert !q.offer("Set an alarm for 7 AM",NOW,300);
        for(String text:new String[]{"cancel","never mind","open maps","morning and send a message"}){
            assert q.offer("Set an alarm for 8",NOW,400);
            receiver.accept(q.take(text,NOW,410));
            receiver.accept(q.take("morning",NOW,425));
        }
        assert q.offer("Set an alarm for 8",NOW,400);
        receiver.accept(q.take("pm",NOW,120400));
        assert receiver.count==2;
        System.out.println("Alarm question, correction, cancellation, expiry and duplicate delivery passed");
    }
}
