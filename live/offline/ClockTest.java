package com.pocketharness.live;
import java.util.*;
public class ClockTest {
    static Calendar now=new GregorianCalendar(2026,11,19,12,1);
    static ClockCommand parse(String s){return ClockCommand.parse(s,now);}
    static void alarm(String s,int h,int m,boolean weekdays){
        ClockCommand c=parse(s);
        assert c!=null && c.hour==h && c.minute==m && c.weekdays==weekdays && c.seconds==0:s;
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
