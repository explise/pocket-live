package com.pocketharness.live;
import android.accessibilityservice.*;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

public class HarnessService extends AccessibilityService {
    private static HarnessService instance;
    static LivePanel live;
    @Override public void onServiceConnected(){ instance=this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(live==null || event==null || !isEnabled() || getPackageName().contentEquals(
                event.getPackageName()==null?"":event.getPackageName()))return;
        int type=event.getEventType();
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type==AccessibilityEvent.TYPE_VIEW_SELECTED ||
                type==AccessibilityEvent.TYPE_WINDOWS_CHANGED || type==AccessibilityEvent.TYPE_VIEW_SCROLLED){
            live.scheduleDock();
            if(type!=AccessibilityEvent.TYPE_VIEW_SELECTED) live.onScreenEvent(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED);
        }else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED){
            live.onScreenEvent(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED);
        }
    }
    static boolean connected(){return instance!=null;}
    static HarnessService current(){
        HarnessService service=instance;
        return service!=null && AccessConsent.granted(service)?service:null;
    }
    static boolean isEnabled(){return current()!=null;}
    static void disableAccess(){
        MarkorFlow.cancel();
        stopLive();
        HarnessService service=instance;
        if(service!=null)service.disableSelf();
    }
    static void startLive(){
        stopLive();
        HarnessService service=current();
        if(service==null) return;
        live=new LivePanel(service);
        live.show();
    }
    static void stopLive(){
        LivePanel previous=live;
        live=null;
        if(previous!=null) previous.close();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(live!=null)live.resize();
    }
    @Override public void onInterrupt(){MarkorFlow.cancel();stopLive();}
    @Override public void onDestroy(){stopLive();instance=null;super.onDestroy();}
    @Override public boolean onUnbind(android.content.Intent i){
        stopLive(); instance=null; return super.onUnbind(i);
    }
    static boolean globalHome(){return isEnabled() && instance.performGlobalAction(GLOBAL_ACTION_HOME);}
    static boolean globalBack(){return isEnabled() && instance.performGlobalAction(GLOBAL_ACTION_BACK);}
    static boolean swipe(int x1,int y1,int x2,int y2,long ms){
        if(!isEnabled()) return false;
        Path p=new Path();p.moveTo(x1,y1);p.lineTo(x2,y2);
        return instance.dispatchGesture(new GestureDescription.Builder().addStroke(
            new GestureDescription.StrokeDescription(p,0,ms)).build(),null,null);
    }
    static final class Node {
        int x1,y1,x2,y2;
        String label="";
        boolean clickable, selected, checkable, checked;
        String role="", detail="";
        boolean inResults,resultRow,searchBar,nestedAction, switchControl, tab, preference;
    }
}
