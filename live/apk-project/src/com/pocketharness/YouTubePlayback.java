package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A single, time-bounded playback action. Never redirect a named request to the global media session. */
final class YouTubePlayback {
    private static final String APP="com.google.android.youtube";
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static YouTubePlayback active;
    private final HarnessService service;
    private final Consumer<String> reply;
    private final String action, opposite;
    private final long deadline=SystemClock.elapsedRealtime()+4500;
    private String window;
    private boolean revealed, pressed;

    static void cancel(){active=null;}

    static boolean foreground(){
        return APP.equals(ScreenCapture.packageOf(ScreenCapture.activeWindow(HarnessService.current())));
    }

    static void start(PhoneCommand command,Consumer<String> reply){
        cancel();
        HarnessService service=HarnessService.current();
        if(service==null){reply.accept("Turn on Float over apps to control YouTube.");return;}
        active=new YouTubePlayback(service,command.kind.endsWith("pause"),reply);
        active.begin();
    }

    private YouTubePlayback(HarnessService service,boolean pause,Consumer<String> reply){
        this.service=service;
        this.reply=reply;
        action=pause?"Pause":"Play";
        opposite=pause?"Play":"Pause";
    }

    private void finish(String result){
        if(active!=this)return;
        active=null;
        reply.accept(result);
    }

    private boolean ready(){
        return HarnessService.current()==service && !service.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void begin(){
        try{
            if(!ready()){finish("Unlock your phone first.");return;}
            if(!foreground()){
                Intent launch=service.getPackageManager().getLaunchIntentForPackage(APP);
                if(launch==null){finish("YouTube isn’t installed.");return;}
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            UI.postDelayed(this::step,120);
        }catch(RuntimeException blocked){finish("Couldn’t open YouTube.");}
    }

    private void step(){
        if(active!=this)return;
        try{
            if(!ready()){finish("Playback cancelled.");return;}
            if(SystemClock.elapsedRealtime()>=deadline){
                finish(pressed?"Pressed "+action+" in YouTube. Playback unverified.":"No YouTube player found. Open a video first.");
                return;
            }
            String current=ScreenCapture.activeWindow(service);
            if(window==null && APP.equals(ScreenCapture.packageOf(current)))window=current;
            if(window!=null){
                if(!window.equals(current) || ScreenCapture.unsafeWindow(service,current)!=null){
                    finish("Screen changed. Playback stopped checking.");return;
                }
                AccessibilityNodeInfo root=ScreenCapture.rootFor(service,current);
                if(root!=null){
                    try{inspect(root);}finally{root.recycle();}
                }
            }
            if(active==this)UI.postDelayed(this::step,250);
        }catch(RuntimeException unavailable){finish("Couldn’t check the YouTube player.");}
    }

    static boolean matches(String label,String action){
        return action.equalsIgnoreCase(label) || (action+" video").equalsIgnoreCase(label)
            || (action+" button").equalsIgnoreCase(label);
    }

    private boolean eligible(AccessibilityNodeInfo n){
        return APP.contentEquals(String.valueOf(n.getPackageName())) && n.isVisibleToUser() && n.isEnabled()
            && n.isClickable() && !n.isEditable() && !n.isPassword() && !n.isCheckable();
    }

    private String label(AccessibilityNodeInfo n){
        CharSequence label=n.getContentDescription();
        if(label==null || label.length()==0)label=n.getText();
        return label==null?"":label.toString().trim();
    }

    private void inspect(AccessibilityNodeInfo root){
        List<AccessibilityNodeInfo> nodes=new ArrayList<>();
        try{
            nodes.addAll(root.findAccessibilityNodeInfosByText(action));
            nodes.addAll(root.findAccessibilityNodeInfosByText(opposite));
            AccessibilityNodeInfo button=null;
            for(AccessibilityNodeInfo n:nodes){
                if(!eligible(n))continue;
                String label=label(n);
                if(!matches(label,action) && !matches(label,opposite))continue;
                if(button!=null && !button.equals(n)){finish("More than one YouTube player control is visible.");return;}
                button=n;
            }
            if(button!=null){
                if(!button.refresh() || !eligible(button))return;
                if(matches(label(button),opposite)){
                    finish(action.equals("Play")?"YouTube is playing.":"YouTube is paused.");return;
                }
                if(!pressed && matches(label(button),action) && window.equals(ScreenCapture.activeWindow(service))){
                    pressed=button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if(!pressed)finish("YouTube didn’t accept "+action+".");
                }
                return;
            }
            if(revealed || pressed)return;
            // Only reveal controls via a known YouTube player overlay, never a guessed screen coordinate.
            List<AccessibilityNodeInfo> overlays=root.findAccessibilityNodeInfosByViewId(APP+":id/player_control_overlay");
            nodes.addAll(overlays);
            if(overlays.size()!=1)return;
            AccessibilityNodeInfo overlay=overlays.get(0);
            if(overlay.refresh() && eligible(overlay) && label(overlay).matches("(?i)(show controls|show player controls|)")
                    && window.equals(ScreenCapture.activeWindow(service))){
                revealed=true;
                overlay.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }finally{for(AccessibilityNodeInfo n:nodes)n.recycle();}
    }
}
