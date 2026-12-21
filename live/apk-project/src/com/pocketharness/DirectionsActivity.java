package com.pocketharness.live;
import android.content.*;
import android.os.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class DirectionsActivity extends ReviewPage {
    private EditText origin,first,second,mode,departure;
    private SharedPreferences prefs;
    private volatile McpLookup client;
    private final TimeZone zone=TimeZone.getDefault();
    private String endpoint,pin;
    protected void onCreate(Bundle state){
        super.onCreate(state);Arrival.clear();
        prefs=getSharedPreferences(ServiceActivity.STORE,0);
        endpoint=prefs.getString("url","");pin=prefs.getString("pin","");
        if(pin.isEmpty()){
            header("Compare two routes","Connect a read-only directions service first.");
            action("Manage service",()->LocalTools.open(this,"Manage service"));
            cancelButton();return;
        }
        header("Compare two routes","Only these details go to "+endpoint+" · "+prefs.getString("name","")+
            ". Use distinct place names. Departure in "+zone.getID()+".");
        origin=field("Starting place","");
        first=field("Destination 1","");
        second=field("Destination 2","");
        mode=field("Bus, walk, drive, bike, train or transit",RoutePair.mode(request));
        departure=field("Now or yyyy-MM-dd HH:mm","Now");
        action("Compare travel times",this::compare);
        cancelButton();
    }
    private boolean current(){
        return pin.equals(prefs.getString("pin","")) && endpoint.equals(prefs.getString("url",""));
    }
    private void compare(){
        if(client!=null)return;
        try{
            String when=departure.getText().toString().trim();
            long time=System.currentTimeMillis();
            if(!when.equalsIgnoreCase("now")){
                SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US);
                format.setTimeZone(zone);format.setLenient(false);
                time=format.parse(when).getTime();
                if(!format.format(new Date(time)).equals(when) || time<System.currentTimeMillis())throw new IllegalArgumentException();
            }
            RoutePair pair=new RoutePair(origin.getText().toString(),first.getText().toString(),second.getText().toString(),
                mode.getText().toString().trim().toLowerCase(Locale.US),time);
            if(!current())throw new IllegalArgumentException();
            McpLookup call=new McpLookup(endpoint,()->current() && !locked());
            client=call;status.setText("Checking both routes from "+pair.origin+"…");
            for(EditText field:new EditText[]{origin,first,second,mode,departure})field.setEnabled(false);
            new Thread(()->{
                RoutePair.Result result=null;
                try{result=pair.result(call.lookup(pin,pair.query()),System.currentTimeMillis());}catch(Exception unavailable){}
                RoutePair.Result reply=result;
                runOnUiThread(()->{
                    if(client!=call || !active())return;
                    client=null;
                    for(EditText field:new EditText[]{origin,first,second,mode,departure})field.setEnabled(true);
                    if(!current() || reply==null){
                        status.setText("Incomplete comparison. Check both place names, mode and departure. I need two current routes from "+endpoint);return;
                    }
                    showResult(pair,reply);
                });
            }).start();
        }catch(Exception invalid){status.setText("Which places? Enter a starting point, two distinct names, one mode and a future time.");}
    }
    private void showResult(RoutePair pair,RoutePair.Result result){
        header("From "+pair.origin,result.summary(pair)+"\n"+pair.mode+" · "+
            EventPlan.format(pair.departure,zone,"MMM d, HH:mm z")+"\n"+endpoint);
        action("Use "+pair.first,()->select(pair,result,result.a));
        action("Use "+pair.second,()->select(pair,result,result.b));
        action("Compare again",this::recreate);
        cancelButton();
    }
    protected void onStop(){
        McpLookup call=client;client=null;
        if(call!=null){
            call.cancel();
            for(EditText field:new EditText[]{origin,first,second,mode,departure})field.setEnabled(true);
            status.setText("Comparison cancelled.");
        }
        super.onStop();
    }
    private void select(RoutePair pair,RoutePair.Result result,int minutes){
        long now=System.currentTimeMillis(),elapsed=SystemClock.elapsedRealtime();
        Arrival eta=new Arrival(result.observed,pair.departure+minutes*60000L,elapsed,zone.getID());
        if(!current() || !eta.valid(now,elapsed,TimeZone.getDefault())){
            status.setText("These routes expired. Compare again.");return;
        }
        Arrival.select(eta);
        header("Selected arrival",eta.message(now,zone)+"\nSay “Let Pat know when I’ll arrive” in the bar or choose a number.");
        action("Review arrival text",()->LocalTools.arrival(this,""));
        action("Discard",()->{Arrival.clear();finish();});
    }
}
