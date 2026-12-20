package com.pocketharness.live;

import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** One cancellable, app-scoped task. The provider can only choose from locally constructed actions. */
final class AppAgent {
    private static final ExecutorService WORK=Executors.newFixedThreadPool(2);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HarnessService service;
    private final LivePanel panel;
    private final AppGoal goal;
    private final String session=UUID.randomUUID().toString();
    private final GoCredential.Binding provider;
    private String pkg, previous="", destination="";
    private int turns, waits;
    private boolean entered, wasSilent;
    private volatile boolean cancelled;
    private volatile VisualGateway.Transport transport;

    AppAgent(HarnessService service,LivePanel panel,AppGoal goal){
        this.service=service;this.panel=panel;this.goal=goal;
        provider=Hybrid.visualAllowed(service)?GoCredential.binding(Hybrid.prefs(service)):null;
    }

    void cancel(){
        cancelled=true;
        ui.removeCallbacksAndMessages(null);
        VisualGateway.Transport pending=transport;
        if(pending!=null)pending.cancel();
    }

    private void finish(String message){
        if(cancelled)return;
        cancel();
        panel.sessionIdle(message);
    }

    private boolean current(){
        return !cancelled && service==HarnessService.current() &&
            !service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked() &&
            (provider==null || (Hybrid.visualAllowed(service) && GoCredential.current(Hybrid.prefs(service),provider)));
    }

    void start(){
        ui.postDelayed(()->finish("I couldn’t verify the result in time."),45000);
        try{
            if(!current()){finish("Unlock your phone first.");return;}
            if(Hybrid.sensitive(goal.request)){finish("Keep private codes out of app tasks.");return;}
            pkg=goal.media?AppGoal.YOUTUBE:Offline.resolve(service,goal.app);
            if(pkg==null || pkg.equals(service.getPackageName()) || pkg.matches("(?i).*(bank|wallet|payment|password|authenticator|systemui|permissioncontroller).*")){
                finish("I couldn’t find a suitable app.");return;
            }
            panel.sessionWorking(goal.request,"Opening "+goal.app);
            if(!pkg.equals(ScreenCapture.packageOf(ScreenCapture.activeWindow(service)))){
                Intent launch=service.getPackageManager().getLaunchIntentForPackage(pkg);
                if(launch==null){finish("Couldn’t find "+goal.app+".");return;}
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            observe(400);
        }catch(RuntimeException blocked){finish("Couldn’t open "+goal.app+".");}
    }

    private void observe(long delay){
        ui.postDelayed(()->WORK.execute(()->{
            try{
                if(!current()){ui.post(()->finish("Task cancelled."));return;}
                String window=ScreenCapture.activeWindow(service);
                ScreenCapture.Capture snapshot=pkg.equals(ScreenCapture.packageOf(window))?
                    ScreenCapture.capture(service,window,session,provider==null?"go":provider.provider,
                        provider==null?0:provider.consentRevision,SystemClock.elapsedRealtime()):null;
                ui.post(()->observed(snapshot));
            }catch(RuntimeException error){ui.post(()->finish("Couldn’t read the current screen."));}
        }),delay);
    }

    private void observed(ScreenCapture.Capture snapshot){
        if(cancelled)return;
        if(!current()){finish("Task cancelled.");return;}
        if(snapshot==null || !snapshot.ok()){
            if(snapshot==null && entered){finish("You switched apps. Stopped.");return;}
            if(snapshot!=null && !"empty_screen".equals(snapshot.failure) && !"window_changed".equals(snapshot.failure)){
                finish("This screen can’t be used for this task.");return;
            }
            if(++waits>28){finish("Check for an Android prompt in "+goal.app+" and try again.");return;}
            observe(250);return;
        }
        entered=true;
        ScreenBinding screen=snapshot.binding;
        boolean changed=!screen.digest.equals(previous);
        if(goal.selected){
            if(!changed && waits++<7){observe(300);return;}
            if(changed){
                panel.sessionWorking(goal.request,"Checking playback");
                YouTubePlayback.verifySelection(wasSilent,result->{
                    if(!cancelled)finish(result);
                });
                return;
            }
            goal.selected=false;
            goal.history.add("No change after selection. Try another result.");
        }
        if(!changed && waits++<4){observe(250);return;}
        if(changed && !destination.isEmpty()){
            for(ScreenBinding.Anchor a:screen.anchors){
                if(a.itemLabel.equalsIgnoreCase(destination) && !a.clickable){
                    finish("Opened "+destination+".");return;
                }
            }
        }
        if(++turns>6){finish("I couldn’t verify the result after six steps.");return;}
        waits=0;
        Map<String,String> options=goal.choices(screen);
        if(options.isEmpty()){finish("No more matching options in "+goal.app+".");return;}
        panel.sessionWorking(goal.request,goal.media?"Choosing a video":"Finding "+goal.topic);
        WORK.execute(()->choose(snapshot,options));
    }

    private void choose(ScreenCapture.Capture snapshot,Map<String,String> actions){
        if(cancelled)return;
        try{
            String choice;
            if(provider==null || (actions.size()==1 && actions.containsKey("search")))choice=goal.local(actions,snapshot.binding);
            else{
                JSONObject input=VisualGateway.input(goal.request,snapshot.frame,null,null,"[]");
                input.put("actions",new JSONObject(actions)).put("history",new org.json.JSONArray(goal.history));
                String prompt=GoGateway.read(service.getAssets().open("action.txt"),8000);
                VisualGateway.Transport client=new VisualGateway.HttpTransport(service,snapshot.frame,snapshot.binding);
                transport=client;
                if(cancelled)return;
                if(turns==1 && client instanceof VisualGateway.HttpTransport)
                    ((VisualGateway.HttpTransport)client).allowFirstImage();
                String reply=client.complete(service,session,provider,prompt,input);
                choice=AppGoal.decision(reply,actions);
            }
            if(choice==null || choice.equals("stop")){
                ui.post(()->finish("I couldn’t find a safe match in "+goal.app+"."));return;
            }
            if(cancelled)return;
            ScreenCapture.Recheck fresh=ScreenCapture.recheck(service,snapshot.frame,snapshot.binding,SystemClock.elapsedRealtime());
            ui.post(()->{
                if(cancelled)return;
                if(fresh.status!=ScreenCapture.Status.SAME){observe(200);return;}
                execute(choice,fresh.binding);
            });
        }catch(VisualGateway.SourceChanged changed){ui.post(()->{if(!cancelled)observe(250);});}
        catch(Exception unavailable){ui.post(()->finish("I couldn’t verify the next step in "+goal.app+"."));}
        finally{transport=null;}
    }

    private void execute(String id,ScreenBinding screen){
        if(!current() || !screen.window.equals(ScreenCapture.activeWindow(service)) ||
                ScreenCapture.unsafeWindow(service,screen.window)!=null){finish("The screen changed. Stopped.");return;}
        boolean dispatched=false;
        try{
            if(id.equals("search")){
                String query=goal.topic.isEmpty()?"popular videos":goal.topic;
                panel.sessionWorking(goal.request,"Searching "+goal.app);
                service.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(query)))
                    .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                dispatched=true;
            }else{
                AccessibilityNodeInfo root=ScreenCapture.rootFor(service,screen.window);
                if(root==null){observe(200);return;}
                try{
                    if(id.equals("scroll")){
                        panel.sessionWorking(goal.request,"Looking further down");
                        dispatched=new AccessibleScreen(screen.window).scrollForward(root,0);
                    }else{
                        ScreenBinding.Anchor a=screen.anchor(id);
                        panel.sessionWorking(goal.request,goal.media?"Opening video":"Opening "+a.targetLabel);
                        if(goal.media)wasSilent=!service.getSystemService(android.media.AudioManager.class).isMusicActive();
                        dispatched=click(root,a,screen.window);
                        if(dispatched && goal.topic.equalsIgnoreCase(a.targetLabel))destination=a.targetLabel;
                    }
                }finally{root.recycle();}
            }
        }catch(RuntimeException blocked){dispatched=false;}
        previous=screen.digest;
        goal.record(id,screen,dispatched);
        observe(dispatched?850:220);
    }

    private boolean click(AccessibilityNodeInfo root,ScreenBinding.Anchor a,String window){
        if(a==null || !a.clickable || LiveRules.manual(a.targetLabel))return false;
        // Virtual views (including YouTube cards) may be absent from text search.
        // Repeat the same bounded traversal as capture and require one exact target.
        List<AccessibilityNodeInfo> found=new ArrayList<>();
        int[] remaining={500};
        try{
            collect(root,a,found,remaining,0);
            if(found.size()!=1 || remaining[0]<0 || !current() ||
                !window.equals(ScreenCapture.activeWindow(service)))return false;
            AccessibilityNodeInfo target=found.get(0);
            return target.refresh() && matches(target,a) && target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }finally{for(AccessibilityNodeInfo n:found)n.recycle();}
    }

    private void collect(AccessibilityNodeInfo n,ScreenBinding.Anchor a,List<AccessibilityNodeInfo> found,int[] remaining,int depth){
        if(--remaining[0]<0 || depth>30 || found.size()>1 || !n.isVisibleToUser() || n.isPassword() ||
            n.isEditable() || !pkg.contentEquals(String.valueOf(n.getPackageName())))return;
        if(matches(n,a))found.add(AccessibilityNodeInfo.obtain(n));
        for(int i=0;i<n.getChildCount() && remaining[0]>=0;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child==null)continue;
            try{collect(child,a,found,remaining,depth+1);}finally{child.recycle();}
        }
    }

    private boolean matches(AccessibilityNodeInfo n,ScreenBinding.Anchor a){
        if(!n.isVisibleToUser() || !n.isClickable() || !n.isEnabled() || n.isEditable() || n.isCheckable()
            || n.isPassword() || !pkg.contentEquals(String.valueOf(n.getPackageName()))
            || !a.targetRole.equals(String.valueOf(n.getClassName())))return false;
        Rect rect=new Rect();n.getBoundsInScreen(rect);
        android.util.DisplayMetrics metrics=service.getResources().getDisplayMetrics();
        if(!rect.intersect(0,0,metrics.widthPixels,metrics.heightPixels) ||
            !rect.equals(new Rect(a.tx1,a.ty1,a.tx2,a.ty2)))return false;
        CharSequence value=n.getText();
        if(value==null || value.length()==0)value=n.getContentDescription();
        if(value==null || !ScreenCapture.targetLabel(value).equals(a.targetLabel))return false;
        return !value.toString().matches("(?is).*\\b(ad|sponsored|buy|subscribe|install|purchase|join|send|delete|share|pay|allow|confirm)\\b.*");
    }
}
