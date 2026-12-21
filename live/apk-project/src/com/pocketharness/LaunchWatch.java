package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;

/** Local, read-only launch verification. Screen text never leaves this observation. */
final class LaunchWatch {
    interface Listener {void done(LaunchState.Result result);}
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static volatile int generation;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final int ticket=++generation;
    private final long until=SystemClock.elapsedRealtime()+4000;
    private final HarnessService service;
    private final LaunchState state;
    private final String pkg;
    private final Listener listener;

    LaunchWatch(HarnessService service,String pkg,String origin,Listener listener){
        this.service=service;this.pkg=pkg;this.listener=listener;
        this.state=new LaunchState(pkg,origin);
        ui.postDelayed(this::poll,350);
    }
    private boolean active(){
        return ticket==generation && HarnessService.current()==service &&
            !service.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private void poll(){
        if(!active())return;
        WORK.execute(()->{
            if(!active())return;
            String window=ScreenCapture.activeWindow(service);
            Collection<String> lines=Collections.emptyList();
            String unsafe=ScreenCapture.unsafeWindow(service,window);
            if(unsafe==null && window.startsWith(pkg+" / ")){
                AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
                if(root!=null){
                    try{
                        AccessibleScreen page=new AccessibleScreen(window);
                        page.read(root,0);
                        lines=page.lines;
                    }catch(RuntimeException ignored){}finally{root.recycle();}
                }
            }
            LaunchState.Result result=state.observe(window,lines,"protected_prompt".equals(unsafe),active(),
                SystemClock.elapsedRealtime()>=until);
            ui.post(()->{
                if(!active())return;
                if(result==LaunchState.Result.CHECKING)ui.postDelayed(this::poll,250);
                else if(result!=LaunchState.Result.CANCELLED){
                    if(result==LaunchState.Result.READY && !window.equals(ScreenCapture.activeWindow(service)))
                        listener.done(LaunchState.Result.UNVERIFIED);
                    else listener.done(result);
                }
            });
        });
    }

    static String label(Context context,String pkg,String fallback){
        android.content.pm.PackageManager pm=context.getPackageManager();
        try{
            String title=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString().trim();
            if(!title.isEmpty() && title.length()<=60 && !title.contains("\n"))return title;
        }catch(Exception unavailable){}
        return fallback;
    }
    static String open(Context c,Intent intent,String name){
        HarnessService service=HarnessService.current();
        ComponentName target=intent.resolveActivity(c.getPackageManager());
        String origin=service==null?"":ScreenCapture.activeWindow(service);
        c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        if(service==null || target==null || "android".equals(target.getPackageName()))
            return "Requested "+name+". Check the destination.";
        new LaunchWatch(service,target.getPackageName(),origin,result->
            Toast.makeText(service,LaunchState.message(result,label(c,target.getPackageName(),name)),Toast.LENGTH_SHORT).show());
        return "Requested "+name+".";
    }
}
