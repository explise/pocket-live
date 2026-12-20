package com.pocketharness.live;
import java.util.*;
public class ClockTest {
    static Calendar now=new GregorianCalendar(2026,11,19,12,1);
    static ClockCommand parse(String s){return ClockCommand.parse(s,now);}
    static void alarm(String s,int h,int m,boolean weekdays){
        ClockCommand c=parse(s);
        assert c!=null && c.hour==h && c.minute==m && c.schedule==(weekdays?ClockCommand.Schedule.WEEKDAYS:ClockCommand.Schedule.ONCE) && c.seconds==0:s;
    }
    static void timer(String s,int expected){
        PhoneCommand p=PhoneCommand.parse(s,now);
        assert p!=null && p.clock!=null && p.clock.seconds==expected:s;
    }
    public static void main(String[] args){
        alarm("set an alarm for 7 AM",7,0,false);
        alarm("wake me up at seven thirty a m",7,30,false);
        alarm("set an alarm for tomorrow at 6:30 AM",6,30,false);
        alarm("Set a weekday alarm for 8 AM",8,0,true);
        alarm("set an alarm for eight a m on weekdays",8,0,true);
        alarm("Wake me up at 12 AM",0,0,false);
        alarm("Alarm at 12 PM",12,0,false);
        alarm("please set an alarm for ten oh five p.m.",22,5,false);
        alarm("set alarm for 18:05",18,5,false);
        alarm("wake me up at midnight",0,0,false);
        alarm("set an alarm at eleven forty five pm",23,45,false);
        assert parse("start a twenty minute timer").seconds==1200;
        assert parse("wake me up in 20 minutes").seconds==1200;
        assert parse("set a timer for fifteen seconds").seconds==15;
        assert parse("set an alarm in two hours").seconds==7200;
        timer("start a timer for an hour and twenty minutes",4800);
        timer("set a 5-minute and 30-second timer",330);
        timer("timer for 1 hour 2 minutes and 3 seconds",3723);
        timer("start a half hour timer",1800);
        timer("wake me in a quarter of an hour",900);
        timer("set a timer for two and a half hours",9000);
        timer("timer for a minute and a half",90);
        timer("timer for 24 hours",86400);
        alarm("wake me at six thirty tomorrow morning",6,30,false);
        alarm("add an alarm for tomorrow morning at six am",6,0,false);
        alarm("wake me at seven o'clock am tomorrow",7,0,false);
        alarm("set an alarm for today evening at five p m",17,0,false);
        alarm("set an alarm for 6:30 am tomorrow morning",6,30,false);
        alarm("wake me tomorrow morning at seven",7,0,false);
        alarm("wake me at half past seven in the morning",7,30,false);
        alarm("alarm at a quarter past six in the evening",18,15,false);
        assert parse("set a daily alarm at 9 pm").schedule==ClockCommand.Schedule.DAILY;
        assert parse("wake me at 8 am on weekends").schedule==ClockCommand.Schedule.WEEKENDS;
        for(String bad:new String[]{"wake me tomorrow morning at seven pm","wake me today evening at six am",
                "alarm at five o'clock","timer for 1 hour and 60 minutes","timer for 24 hours and 1 second",
                "timer for 1 second and 2 hours","timer for 1 hour and","timer for 2 minutes and 3 minutes",
                "timer for 2 minutes then open camera","timer for 2 minutes actually 5 minutes",
                "timer for half an hour unless I cancel","wake me at 12 tomorrow morning",
                "set a daily alarm tomorrow at 7 am","wake me at 6 on weekends",
                "set a weekday alarm at 7 am on weekends","set a daily alarm in two hours"}){
            PhoneCommand p=PhoneCommand.parse(bad,now);
            assert p==null || (p.clock!=null && p.clock.hour<0 && p.clock.seconds==0):bad;
        }
        for(String bad:new String[]{"don't set an alarm for 7 AM","cancel timer","tap Alarm","Type set an alarm for 7 am",
           "set an alarm for seven","set alarm at 25:00","set alarm at 13 pm","alarm at 8:65 pm",
           "wake me up tomorrow at 5 pm","set alarm for today at 7 am","set timer for 0 minutes",
           "set timer for 25 hours","set an alarm for 7 PM then tap OK","wake me up at eight pm on sunday",
           "set an alarm for tomorrow at 6:30","set a weekday alarm in 2 hours"}){
            ClockCommand c=parse(bad);
            assert c==null || (c.hour<0 && c.seconds==0):bad;
        }
        System.out.println("Clock tests passed");
    }
}
