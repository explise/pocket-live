package com.pocketharness.live;
import android.accessibilityservice.*;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

public class HarnessService extends AccessibilityService {
    private static HarnessService instance;
    static LivePanel live;
    @Override public void onServiceConnected(){ instance=this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(live==null || event==null || getPackageName().contentEquals(
                event.getPackageName()==null?"":event.getPackageName()))return;
        int type=event.getEventType();
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type==AccessibilityEvent.TYPE_VIEW_SELECTED ||
                type==AccessibilityEvent.TYPE_WINDOWS_CHANGED || type==AccessibilityEvent.TYPE_VIEW_SCROLLED){
            live.scheduleDock();
            if(type!=AccessibilityEvent.TYPE_VIEW_SELECTED) live.onScreenEvent();
        }else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED){
            live.onScreenEvent();
        }
    }
    static HarnessService current(){return instance;}
    static boolean isEnabled(){ return instance!=null; }
    static void startLive(){
        stopLive();
        if(instance==null) return;
        live=new LivePanel(instance);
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
    static boolean globalHome(){return instance!=null && instance.performGlobalAction(GLOBAL_ACTION_HOME);}
    static boolean globalBack(){return instance!=null && instance.performGlobalAction(GLOBAL_ACTION_BACK);}
    static boolean swipe(int x1,int y1,int x2,int y2,long ms){
        if(instance==null) return false;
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
