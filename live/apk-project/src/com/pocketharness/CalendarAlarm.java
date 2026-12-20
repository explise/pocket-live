package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.AlarmClock;
import android.provider.CalendarContract.*;
import java.util.*;
import java.util.concurrent.*;
import static com.pocketharness.live.EventPlan.*;

final class CalendarAlarm {
    interface Host {
        boolean current();
        void display(FlowCard view);
        void close();
    }
    private final Host host;
    private final Context c;
    private final LiveStyle style;
    private final EventPlan plan;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final ExecutorService DATA=Executors.newSingleThreadExecutor();
    private final TimeZone zone=TimeZone.getDefault();
    private int page;
    private boolean sent,hasChoices;
    private String clockPackage;
    CalendarAlarm(Context c,Host host,EventPlan plan){
        this.c=c;this.host=host;this.plan=plan;style=new LiveStyle(c);
    }
    static boolean allowed(Context c){
        return c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED;
    }
    private boolean current(){
        return host.current() && !c.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private void card(String tag,String title,String body,List<String> choices,List<String> details,FlowCard.Choice action){
        if(!current()){host.close();return;}
        int nonce=++page;
        FlowCard view=new FlowCard(c,style,tag,title,body,choices,details,host::close,i->{
            if(nonce!=page || !current())return;
            ++page;
            action.select(i);
        });
        host.display(view);
        view.announceForAccessibility(title);
        ui.postDelayed(()->{if(page==nonce && host.current())host.close();},60000);
    }
    private void done(String title,String body){
        card("Calendar",title,body,Collections.singletonList("Done"),null,i->host.close());
    }
    private List<Occurrence> read(){
        long now=System.currentTimeMillis();
        Uri.Builder uri=Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri,now);
        ContentUris.appendId(uri,now+7L*86400000L);
        List<Occurrence> events=new ArrayList<>();
        String[] fields={Instances.EVENT_ID,Instances.BEGIN,Instances.TITLE};
        String selection=Instances.VISIBLE+"=1 AND "+Instances.ALL_DAY+"=0 AND ("+Instances.STATUS+
            " IS NULL OR "+Instances.STATUS+"<>"+Events.STATUS_CANCELED+") AND ("+
            Instances.SELF_ATTENDEE_STATUS+" IS NULL OR "+Instances.SELF_ATTENDEE_STATUS+"<>"+Attendees.ATTENDEE_STATUS_DECLINED+")";
        try(Cursor cursor=c.getContentResolver().query(uri.build(),fields,selection,null,Instances.BEGIN+" ASC")){
            if(cursor==null)throw new IllegalStateException();
            while(cursor.moveToNext() && events.size()<11){
                if(cursor.isNull(2))continue;
                Occurrence e=new Occurrence(cursor.getLong(0),cursor.getLong(1),cursor.getString(2));
                if(plan.matches(e,now,zone))events.add(e);
            }
        }
        return events;
    }
    void start(){load(null);}
    private void load(Occurrence selected){
        card("Calendar",selected==null?"Looking ahead":"Checking the event","On this device",Collections.emptyList(),null,i->{});
        int request=page;
        DATA.execute(()->{
            try{
                List<Occurrence> events=read();
                ui.post(()->{
                    if(request!=page || !current())return;
                    if(selected==null){choose(events);return;}
                    for(Occurrence e:events)if(e.same(selected)){dispatch(e);return;}
                    done("Event changed","Check Calendar and try again. No alarm was requested.");
                });
            }catch(RuntimeException failure){
                ui.post(()->{if(request==page && current())done("Calendar unavailable","Check calendar access and try again.");});
            }
        });
    }
    private String when(long time){return format(time,zone,"EEE, MMM d  ·  h:mm a");}
    private void choose(List<Occurrence> events){
        if(events.isEmpty()){done("No matching event","I checked timed events in visible calendars for the next seven days.");return;}
        hasChoices=events.size()>1;
        if(events.size()==1){preview(events.get(0));return;}
        List<String> titles=new ArrayList<>(),details=new ArrayList<>();
        for(int i=0;i<Math.min(10,events.size());i++){
            Occurrence e=events.get(i);
            titles.add(e.title);details.add(when(e.start));
        }
        card(events.size()>10?"First 10 in Calendar":events.size()+" in Calendar",
            plan.topic.equals("flight")?"Which flight?":"Which event?",
            "Choose the start time to count back from.",titles,details,i->preview(events.get(i)));
    }
    private void preview(Occurrence event){
        long wake=plan.wake(event);
        String reason=limit(wake,System.currentTimeMillis(),zone);
        if(!reason.isEmpty()){done("Alarm not set",reason);return;}
        String time=format(wake,zone,"h:mm a");
        card("Wake-up   ·   "+format(wake,zone,"EEE, MMM d"),time,event.title+"\n"+when(event.start)+"  ·  "+zone.getDisplayName(zone.inDaylightTime(new Date(wake)),TimeZone.SHORT,Locale.US),
            Arrays.asList("Set alarm",hasChoices?"Back":"Cancel"),null,i->{if(i==0)load(event);else if(hasChoices)load(null);else host.close();});
    }
    private boolean confirmed(long wake){
        AlarmManager.AlarmClockInfo info=c.getSystemService(AlarmManager.class).getNextAlarmClock();
        return info!=null && info.getTriggerTime()==wake && info.getShowIntent()!=null &&
            clockPackage.equals(info.getShowIntent().getCreatorPackage());
    }
    private void dispatch(Occurrence event){
        if(sent || !current())return;
        long wake=plan.wake(event);
        String reason=limit(wake,System.currentTimeMillis(),zone);
        if(!reason.isEmpty() || !zone.equals(TimeZone.getDefault()) || !allowed(c)){
            done("Alarm not set",reason.isEmpty()?"Calendar access or the time zone changed. Try again.":reason);return;
        }
        Calendar t=Calendar.getInstance(zone);t.setTimeInMillis(wake);
        Intent request=new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR,t.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES,t.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_SKIP_UI,true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{
            ComponentName receiver=request.resolveActivity(c.getPackageManager());
            if(receiver==null || receiver.getPackageName().equals("android")){
                done("Choose a default Clock","No alarm was requested.");return;
            }
            clockPackage=receiver.getPackageName();
            if(confirmed(wake)){result(wake,true,true);return;}
            sent=true;
            c.startActivity(request.setPackage(clockPackage));
        }catch(RuntimeException e){done("Clock unavailable","Check the alarm in Clock.");return;}
        card("Clock","Checking alarm",when(wake),Collections.emptyList(),null,i->{});
        check(wake,0);
    }
    private void check(long wake,int attempt){
        ui.postDelayed(()->{
            if(!current())return;
            boolean verified=false;
            try{verified=confirmed(wake);}catch(RuntimeException ignored){}
            if(verified || attempt>=8)result(wake,verified,false);else check(wake,attempt+1);
        },450);
    }
    private void result(long wake,boolean verified,boolean existed){
        card(verified?(existed?"Already scheduled":"Alarm verified"):"Check Clock",format(wake,zone,"h:mm a"),
            verified?when(wake)+"\nAndroid reports this as your next alarm.":"Clock received the request. I couldn’t verify the alarm.",
            Arrays.asList("Open Clock","Done"),null,i->{
                host.close();
                if(i==0)try{c.startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS).setPackage(clockPackage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
                catch(RuntimeException ignored){}
            });
    }
}
