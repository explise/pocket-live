package com.pocketharness.live;
import android.content.*;
import android.os.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Service responses are displayed as inert text, never passed to the action planner. */
public final class ServiceActivity extends ReviewPage {
    static final String STORE="approved_public_service";
    private static final AtomicInteger revision=new AtomicInteger();
    private static volatile McpLookup pending;
    private static volatile LookupApproval activeLookup;
    private volatile boolean running;
    private SharedPreferences config;
    private String query="";
    private LookupRouter.Slot slot;
    private SharedPreferences primary,secondary;
    static boolean requested(String s){
        return LookupRouter.parse(s,false,false)!=null;
    }
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        primary=getSharedPreferences(STORE,0);
        secondary=getSharedPreferences(STORE+"_secondary",0);
        LookupRouter route=LookupRouter.parse(request,primary.contains("url"),secondary.contains("url"));
        if(route==null){finish();return;}
        query=route.query;
        select(route.slot);
    }
    private void select(LookupRouter.Slot next){
        if(running)return;
        slot=next;
        if(slot==LookupRouter.Slot.ASK){
            header("Which service?","Select a connection to review. Nothing has been sent.");
            action("Primary",()->select(LookupRouter.Slot.PRIMARY));
            action("Secondary",()->select(LookupRouter.Slot.SECONDARY));
            cancelButton();return;
        }
        config=slot==LookupRouter.Slot.PRIMARY?primary:secondary;
        display();
    }
    static void abort(){
        revision.incrementAndGet();
        LookupApproval lookup=activeLookup;activeLookup=null;
        if(lookup!=null)lookup.cancel();
        McpLookup prior=pending;pending=null;
        if(prior!=null)prior.cancel();
    }
    private void disconnect(){
        abort();Arrival.clear();running=false;config.edit().clear().apply();display();
        status.setText("Disconnected. No tool is enabled.");
    }
    private void display(){
        boolean first=slot==LookupRouter.Slot.PRIMARY;
        String label=first?"Primary":"Secondary";
        String endpoint=config.getString("url","");
        if(endpoint.isEmpty()){
            header(label+" service","Enter an HTTPS MCP endpoint without credentials. Discovery only requests the list of tools.");
            EditText url=field("https://…","");
            action("Find read-only tools",()->start(url.getText().toString().trim(),null,null));
        }else{
            header(label+" lookup",endpoint+"\nAllowed tool · "+config.getString("name","")+"\nOnly the reviewed query will be shared.");
            String shownPin=config.getString("pin","");
            String shownName=config.getString("name","");
            EditText input=field("Public query",query);
            action("Look up",()->{
                String text=input.getText().toString().trim();
                if(text.isEmpty() || text.length()>512 || Hybrid.sensitive(text) || text.contains("@")
                    || text.matches("(?is).*https?://.*")){status.setText("Enter a short public question without private details or URLs.");return;}
                if(!endpoint.equals(config.getString("url","")) || !shownPin.equals(config.getString("pin",""))
                        || !shownName.equals(config.getString("name",""))){
                    display();status.setText("The service changed. Review it again.");return;
                }
                start(endpoint,shownPin,text);
            });
            action("Disconnect",this::disconnect);
        }
        action(first?"Manage secondary service":"Manage primary service",()->{
            if(running)return;
            query="";
            select(first?LookupRouter.Slot.SECONDARY:LookupRouter.Slot.PRIMARY);
        });
        cancelButton();
    }
    private void start(String endpoint,String pin,String text){
        if(running)return;
        abort();int token=revision.get();
        McpLookup client;
        SharedPreferences reviewed=config;
        McpLookup.Guard guard=()->revision.get()==token && !locked() && config==reviewed &&
            (pin==null || (endpoint.equals(config.getString("url","")) && pin.equals(config.getString("pin",""))));
        final LookupApproval approved;
        try{
            client=new McpLookup(endpoint,guard);
            approved=pin==null?null:LookupApproval.preview(endpoint,config.getString("name",""),pin,
                text,guard,LookupApproval.dispatch(client));
            if(approved!=null && !approved.approve()){status.setText("Review the service again.");return;}
        }
        catch(Exception bad){status.setText("Enter an HTTPS address without credentials or query parameters.");return;}
        pending=client;activeLookup=approved;running=true;
        status.setText(approved==null?"Checking "+endpoint:approved.preview());
        new Thread(()->{
            try{
                if(pin==null){
                    List<McpLookup.Tool> choices=client.discover();
                    runOnUiThread(()->{
                        if(!ready(token))return;
                        header("Choose one tool",endpoint+"\nEach eligible tool accepts one public text query. Only connect a service you trust.");
                        if(choices.isEmpty())status.setText("No supported read-only query tools at "+endpoint);
                        for(McpLookup.Tool tool:choices)action("Enable "+tool.name,()->{
                            if(revision.get()!=token)return;
                            config.edit().putString("url",endpoint).putString("name",tool.name).putString("pin",tool.pin).apply();
                            abort();display();
                        });
                        cancelButton();
                    });
                }else{
                    String result=approved.send().text;
                    runOnUiThread(()->{
                        if(!ready(token))return;
                        display();
                        status.setText(endpoint+" · "+config.getString("name","")+"\n\n"+result);
                    });
                }
            }catch(Exception bad){
                runOnUiThread(()->{if(ready(token))status.setText("Lookup unavailable. Check the service and reconnect if its tool changed.");});
            }
        }).start();
    }
    private boolean ready(int token){
        if(token!=revision.get() || !active())return false;
        running=false;pending=null;activeLookup=null;return true;
    }
    protected void onStop(){
        if(running){abort();running=false;status.setText("Lookup cancelled.");}
        super.onStop();
    }
}
