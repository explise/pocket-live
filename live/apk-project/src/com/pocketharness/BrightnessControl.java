package com.pocketharness.live;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.Locale;

/** Operates only the labeled brightness slider in Android's own Quick Settings. */
final class BrightnessControl implements Runnable {
    private static final String SYSTEM_UI="com.android.systemui";
    private static BrightnessControl active;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HarnessService service;
    private final int percent;
    private final boolean openedHere;
    private int polls;
    private boolean adjusting;
    private int remaining;
    private boolean ambiguous;
    private AccessibilityNodeInfo slider;

    private BrightnessControl(HarnessService service,int percent,boolean openedHere){
        this.service=service;
        this.percent=percent;
        this.openedHere=openedHere;
    }

    static void cancel(){
        BrightnessControl pending=active;
        if(pending!=null)pending.ui.removeCallbacks(pending);
        active=null;
    }

    // Quick Settings is a system window. The visual screen encoder intentionally
    // filters those out, so use the actual active root for this operation.
    private static String foreground(HarnessService service){
        try{
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if(root==null)return "";
            try{return root.getPackageName()==null?"":root.getPackageName()+" / "+root.getWindowId();}
            finally{root.recycle();}
        }catch(RuntimeException unavailable){return "";}
    }

    static String start(Context context,int percent){
        cancel();
        if(percent<0 || percent>100)return "Use a brightness from 0 to 100%.";
        HarnessService service=HarnessService.current();
        if(service!=null && HarnessService.isEnabled()){
            String window=foreground(service);
            if(window.isEmpty() || LiveRules.systemPrompt(window) ||
                    service.getSystemService(KeyguardManager.class).isKeyguardLocked())
                return "Unlock your screen and finish any Android prompt first.";
            boolean openedHere=!window.startsWith(SYSTEM_UI+" / ");
            if(!openedHere || service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)){
                active=new BrightnessControl(service,percent,openedHere);
                active.ui.postDelayed(active,240);
                return "Checking the brightness slider…";
            }
        }
        // No special write-settings access is requested. Leave the system control with the user.
        context.startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return "Choose brightness in Display settings.";
    }

    private void find(AccessibilityNodeInfo node,int depth,boolean inBrightness){
        String id=String.valueOf(node.getViewIdResourceName());
        inBrightness|=id.startsWith(SYSTEM_UI+":id/brightness");
        if(remaining--<=0 || depth>18 || ambiguous)return;
        if(node.isVisibleToUser() && node.isEnabled() && !node.isPassword()
                && SYSTEM_UI.contentEquals(String.valueOf(node.getPackageName()))
                && node.getRangeInfo()!=null && node.getActionList().contains(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)){
            String description=String.valueOf(node.getContentDescription()).toLowerCase(Locale.ROOT);
            if(id.equals(SYSTEM_UI+":id/brightness_slider") || id.equals(SYSTEM_UI+":id/slider")
                    && (inBrightness || description.contains("brightness")) || description.matches("brightness(?:[ ,:].*)?")){
                if(slider!=null){ambiguous=true;return;}
                slider=AccessibilityNodeInfo.obtain(node);
            }
        }
        for(int i=0;i<node.getChildCount() && remaining>0 && !ambiguous;i++){
            AccessibilityNodeInfo child=node.getChild(i);
            if(child!=null)try{find(child,depth+1,inBrightness);}finally{child.recycle();}
        }
    }

    @Override public void run(){
        if(active!=this)return;
        if(service!=HarnessService.current() || !HarnessService.isEnabled() ||
                service.getSystemService(KeyguardManager.class).isKeyguardLocked()){
            cancel();return;
        }
        String window=foreground(service);
        if(LiveRules.systemPrompt(window)){cancel();return;}
        if(!window.startsWith(SYSTEM_UI+" / ")){
            if(adjusting){cancel();return;}
            retry();return;
        }
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        try{
            if(root==null || !window.equals(root.getPackageName()+" / "+root.getWindowId())){retry();return;}
            remaining=350;ambiguous=false;
            find(root,0,false);
            if(ambiguous){finish(false);return;}
            if(slider==null){retry();return;}
            AccessibilityNodeInfo.RangeInfo range=slider.getRangeInfo();
            if(range==null || range.getMax()<=range.getMin()){finish(false);return;}
            float target=range.getMin()+(range.getMax()-range.getMin())*percent/100f;
            if(range.getType()==AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT)target=Math.round(target);
            if(Math.abs(range.getCurrent()-target)<0.001f){finish(true);return;}
            if(!adjusting){
                Bundle args=new Bundle();
                args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,target);
                if(!window.equals(foreground(service)) ||
                        !slider.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),args)){
                    finish(false);return;
                }
                adjusting=true;
                polls=0;
            }
            retry();
        }catch(RuntimeException unavailable){finish(false);}
        finally{
            if(slider!=null){slider.recycle();slider=null;}
            if(root!=null)root.recycle();
        }
    }
    private void retry(){
        if(++polls>14)finish(false);
        else ui.postDelayed(this,140);
    }
    private void finish(boolean confirmed){
        cancel();
        if(confirmed && openedHere && Build.VERSION.SDK_INT>=31 &&
                foreground(service).startsWith(SYSTEM_UI+" / "))
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        Toast.makeText(service,confirmed?"Brightness slider · "+percent+"%":
            "Couldn’t verify brightness. Adjust the slider in Quick Settings.",Toast.LENGTH_SHORT).show();
    }
}
