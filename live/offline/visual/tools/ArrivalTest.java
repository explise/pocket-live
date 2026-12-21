package com.pocketharness.live;
import java.util.*;
public class ArrivalTest {
    public static void main(String[] args){
        TimeZone tz=TimeZone.getTimeZone("UTC");TimeZone.setDefault(tz);
        assert Arrival.recipient("Let Pat know when I’ll arrive.").equals("Pat");
        assert Arrival.recipient("Tell them when I'll arrive").isEmpty();
        long now=23*3600000L;
        Arrival a=new Arrival(now,now+360000L,0,"UTC");
        assert a.message(now,tz).equals("I expect to arrive at 11:06 PM.");
        Arrival b=new Arrival(now,now+7200000L,0,"UTC");
        assert b.message(now,tz).equals("I expect to arrive on Fri, Jan 2 at 1:00 AM.");
        Arrival.select(a);Arrival.select(b);
        assert !Arrival.consume(a.id,now,0);
        assert Arrival.consume(b.id,now,0) && !Arrival.consume(b.id,now,0);
        Arrival.select(b);assert !Arrival.consume(b.id,now,120000);
        assert !b.valid(now+120001,0,tz);
    }
}
