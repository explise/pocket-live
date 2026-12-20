package com.pocketharness.live;
import java.util.*;

public class EventTest {
    static long date(TimeZone zone,int day,int h,int m){
        Calendar c=Calendar.getInstance(zone);
        c.clear();c.set(2026,11,day,h,m);return c.getTimeInMillis();
    }
    public static void main(String[] args){
        TimeZone z=TimeZone.getTimeZone("Asia/Kolkata");
        long now=date(z,19,22,25);
        EventPlan p=EventPlan.parse("Wake me up two hours before my flight.");
        assert p.minutes==120 && p.topic.equals("flight");
        EventPlan.Occurrence e=new EventPlan.Occurrence(1,date(z,20,8,15),"Flight BLR-Mumbai");
        assert p.matches(e,now,z) && p.wake(e)==date(z,20,6,15);
        assert EventPlan.limit(p.wake(e),now,z).isEmpty();
        assert !p.matches(new EventPlan.Occurrence(1,e.start,"Preflight checklist"),now,z);
        assert !e.same(new EventPlan.Occurrence(1,e.start+60000L,e.title));
        assert !e.same(new EventPlan.Occurrence(1,e.start,"Rescheduled"));
        assert !e.same(new EventPlan.Occurrence(2,e.start,e.title));
        EventPlan other=EventPlan.parse("Please set an alarm for 45 minutes before my dentist appointment tomorrow");
        assert other.minutes==45 && other.matches(new EventPlan.Occurrence(2,date(z,20,0,30),"Dentist appointment"),now,z);
        assert other.wake(new EventPlan.Occurrence(2,date(z,20,0,30),"Dentist appointment"))==date(z,19,23,45);
        assert !other.matches(new EventPlan.Occurrence(2,date(z,21,0,30),"Dentist appointment"),now,z);
        assert !EventPlan.limit(date(z,20,23,30),now,z).isEmpty();
        assert !EventPlan.limit(date(z,19,22,26),now,z).isEmpty();
        assert !EventPlan.limit(date(z,19,22,24),now,z).isEmpty();
        assert EventPlan.parse("Wake me an hour and thirty minutes before my meeting").minutes==90;
        for(String s:new String[]{"Do not wake me before my flight","Wake me two hours before my flight and delete it","Wake me 1 second before my train","Wake me 0 minutes before my alarm","Wake me 25 hours before my trip","Set an alarm at 6 am","Wake me before my flight","Wake me two hours before my flight on Tuesday","Wake me an hour before my train; send email"})
            assert EventPlan.parse(s)==null:s;
        System.out.println("Event parsing, date boundaries and occurrence checks passed");
    }
}
