package com.pocketharness.live;
import java.util.*;
public class FreeSlotTest {
    public static void main(String[] args){
        FreeSlot.Request r=FreeSlot.parse("Jo and I can meet tomorrow between two and five. Find 45 minutes that fit my calendar.");
        assert r!=null && r.minutes==45 && r.from==840 && r.to==1020;
        assert FreeSlot.parse("Find 45 minutes tomorrow")==null;
        assert FreeSlot.parse("Find 45 minutes tomorrow between 9 PM and 2 AM")==null;
        long m=60000L;
        FreeSlot.Slot s=FreeSlot.find(0,100*m,45,new long[][]{{15*m,35*m},{0,20*m},{35*m,55*m}});
        assert s.start==55*m && s.end==100*m;
        assert FreeSlot.find(0,99*m,45,new long[][]{{0,55*m}})==null;
        TimeZone zone=TimeZone.getTimeZone("Asia/Kolkata");
        long[] day=FreeSlot.allDay(zone,86400000L,172800000L);
        assert day[0]==86400000L-330*m;
        long[] window=FreeSlot.window(zone,0,r);
        assert FreeSlot.find(window[0],window[1],45,new long[][]{day})==null;
        try{FreeSlot.find(0,100*m,45,null);throw new AssertionError();}catch(IllegalStateException denied){}
    }
}
