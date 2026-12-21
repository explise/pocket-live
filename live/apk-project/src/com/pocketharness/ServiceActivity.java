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
    private volatile boolean running;
    private SharedPreferences config;
    private String query="";
    static boolean requested(String s){
        return s.matches("(?i)^(?:(?:connect|manage|disconnect) (?:a |my )?(?:public |connected |mcp )?service|look up .{1,512} (?:with|using) my connected service)[.?!]?$");
    }
    protected void onCreate(Bundle saved){
        super.onCreate(saved);config=getSharedPreferences(STORE,0);
        if(request.toLowerCase(Locale.US).startsWith("look up "))
            query=request.substring(8).replaceFirst("(?i) (?:with|using) my connected service[.?!]?$","");
        display();
    }
    static void abort(){
        revision.incrementAndGet();
        McpLookup prior=pending;pending=null;
        if(prior!=null)prior.cancel();
    }
    private void disconnect(){
        abort();Arrival.clear();running=false;config.edit().clear().apply();display();
        status.setText("Disconnected. No tool is enabled.");
    }
    private void display(){
        String endpoint=config.getString("url","");
        if(endpoint.isEmpty()){
            header("Connect a public service","Enter an HTTPS MCP endpoint without credentials. Discovery only requests the list of tools.");
            EditText url=field("https://…","");
            action("Find read-only tools",()->start(url.getText().toString().trim(),null,null));
        }else{
            header("Public lookup",endpoint+"\nAllowed tool · "+config.getString("name","")+"\nOnly the reviewed query will be shared.");
            EditText input=field("Public query",query);
            action("Look up",()->{
                String text=input.getText().toString().trim();
                if(text.isEmpty() || text.length()>512 || Hybrid.sensitive(text) || text.contains("@")
                    || text.matches("(?is).*https?://.*")){status.setText("Enter a short public question without private details or URLs.");return;}
                start(endpoint,config.getString("pin",""),text);
            });
            action("Disconnect",this::disconnect);
        }
        cancelButton();
    }
    private void start(String endpoint,String pin,String text){
        if(running)return;
        abort();int token=revision.get();
        McpLookup client;
        try{client=new McpLookup(endpoint,()->revision.get()==token && !locked());}
        catch(Exception bad){status.setText("Enter an HTTPS address without credentials or query parameters.");return;}
        pending=client;running=true;status.setText("Checking "+endpoint);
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
                    String result=client.lookup(pin,text);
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
        running=false;pending=null;return true;
    }
    protected void onStop(){
        if(running){abort();running=false;status.setText("Lookup cancelled.");}
        super.onStop();
    }
}
