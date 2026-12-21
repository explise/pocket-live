package com.pocketharness.live;
import java.util.*;
public class CalendarDraftTest {
    public static void main(String[] args){
        TimeZone utc=TimeZone.getTimeZone("UTC");
        String text="Planning\nWhen: 2027-03-08 14:00 - 15:00\nWhere: Hall";
        CalendarDraft draft=CalendarDraft.fromMessage(text);
        CalendarDraft.Gate gate=new CalendarDraft.Gate();
        CalendarDraft.Insert i=gate.take(draft,utc);
        assert i!=null && i.title.equals("Planning") && i.location.equals("Hall");
        assert i.endMillis-i.beginMillis==3600000 && gate.take(draft,utc)==null;
        assert CalendarDraft.fromMessage(text+"\n2027-03-10 16:00 - 17:00")==null;
        assert !CalendarDraft.fromMessage(text.replace(" - 15:00","")).resolve(utc).ok();
        assert !CalendarDraft.fromMessage(text.replace("2027-03-08","03/08/2027")).resolve(utc).ok();
        assert !CalendarDraft.fromMessage(text.replace("2027-03-08","2027-02-29")).resolve(utc).ok();
        CalendarDraft.Gate cancelled=new CalendarDraft.Gate();cancelled.cancel();
        assert cancelled.take(draft,utc)==null;
    }
}
