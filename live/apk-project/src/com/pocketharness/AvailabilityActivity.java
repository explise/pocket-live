package com.pocketharness.live;
import android.Manifest;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract.*;
import java.util.*;

public final class AvailabilityActivity extends ReviewPage {
    private final TimeZone zone=TimeZone.getDefault();
    private FreeSlot.Request plan;
    private long[] range;
    private boolean reading;
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        plan=FreeSlot.parse(request);
        header("Find free time",plan==null?FreeSlot.guidance(request):"");
        if(plan!=null){
            range=FreeSlot.window(zone,System.currentTimeMillis(),plan);
            status.setText(format(range[0],range[1])+"\n"+plan.minutes+" minutes · Visible calendars only");
            action("Check my calendar",this::checkCalendar);
        }
        cancelButton();
    }
    private String format(long start,long end){
        return EventPlan.format(start,zone,"EEE, MMM d, yyyy · h:mm a")+" – "+
            EventPlan.format(end,zone,"h:mm a")+" · "+zone.getID();
    }
    public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code!=41 || !active())return;
        if(checkSelfPermission(Manifest.permission.READ_CALENDAR)==0)checkCalendar();
        else status.setText("Calendar access denied. Availability unknown.");
    }
    private void checkCalendar(){
        if(reading)return;
        if(checkSelfPermission(Manifest.permission.READ_CALENDAR)!=0){
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},41);return;
        }
        reading=true;
        new Thread(()->{
            String answer;
            try{answer=lookup();}catch(RuntimeException error){answer="Calendar unavailable. I couldn’t verify a free slot.";}
            String result=answer;
            runOnUiThread(()->{
                reading=false;
                if(active())status.setText(checkSelfPermission(Manifest.permission.READ_CALENDAR)==0?result:"Calendar permission changed.");
            });
        }).start();
    }
    private String lookup(){
        try(Cursor calendars=getContentResolver().query(Calendars.CONTENT_URI,new String[]{Calendars._ID},
            Calendars.VISIBLE+"=1",null,null)){
            if(calendars==null || !calendars.moveToFirst())return "No readable calendars. Availability unknown.";
        }
        Uri.Builder uri=Instances.CONTENT_URI.buildUpon();
        // Pad for UTC storage of all-day events, then intersect with the exact local bounds.
        ContentUris.appendId(uri,range[0]-86400000L);ContentUris.appendId(uri,range[1]+86400000L);
        List<long[]> busy=new ArrayList<>();
        String[] fields={Instances.BEGIN,Instances.END,Instances.ALL_DAY,Instances.STATUS,
            Instances.SELF_ATTENDEE_STATUS,Instances.AVAILABILITY};
        try(Cursor c=getContentResolver().query(uri.build(),fields,Instances.VISIBLE+"=1",null,null)){
            if(c==null)throw new IllegalStateException();
            while(c.moveToNext()){
                if(c.getInt(3)==Events.STATUS_CANCELED || c.getInt(4)==Attendees.ATTENDEE_STATUS_DECLINED ||
                    c.getInt(5)==Events.AVAILABILITY_FREE)continue;
                if(c.isNull(0) || c.isNull(1) || busy.size()>5000)throw new IllegalStateException();
                long a=c.getLong(0),b=c.getLong(1);
                busy.add(c.getInt(2)!=0?FreeSlot.allDay(zone,a,b):new long[]{a,b});
            }
        }
        long from=Math.max(range[0],(System.currentTimeMillis()+59999)/60000*60000);
        FreeSlot.Slot slot=FreeSlot.find(from,range[1],plan.minutes,busy.toArray(new long[0][]));
        return slot==null?"No available slot fits that window.":"Earliest free slot\n"+format(slot.start,slot.end);
    }
}
