package com.pocketharness.live;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Capture only explicitly selected non-editor text. Never fall back to the whole screen. */
final class SelectedMessages {
    final ArrayList<String> lines=new ArrayList<>();
    final String window;
    private int remaining=350;
    private boolean invalid;
    private SelectedMessages(String window){this.window=window;}
    static SelectedMessages read(HarnessService service,String window,int limit){
        if(service==null || ScreenCapture.unsafeWindow(service,window)!=null ||
            ScreenCapture.packageOf(window).matches("(?i).*(authenticator|bank|wallet|password|payment).*"))return null;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return null;
        SelectedMessages result=new SelectedMessages(window);
        try{
            result.visit(root,0);
            return result.invalid || result.lines.isEmpty() || result.lines.size()>limit ||
                !window.equals(ScreenCapture.activeWindow(service))?null:result;
        }catch(RuntimeException stale){return null;}finally{root.recycle();}
    }
    private void visit(AccessibilityNodeInfo n,int depth){
        if(--remaining<0 || depth>30 || n.isPassword()){invalid=true;return;}
        if(!n.isVisibleToUser() || n.isEditable() || !ScreenCapture.packageOf(window).equals(String.valueOf(n.getPackageName())))return;
        CharSequence t=n.getText();
        if(t!=null && t.length()>0){
            int a=n.getTextSelectionStart(),b=n.getTextSelectionEnd();
            String value=a>=0 && b>a && b<=t.length()?t.subSequence(a,b).toString():n.isSelected()?t.toString():"";
            value=value.trim();
            if(!value.isEmpty()){
                if(value.length()>4000 || Hybrid.sensitive(value))invalid=true;
                else lines.add(value);
                return;
            }
        }
        for(int i=0;i<n.getChildCount() && !invalid;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null)try{visit(child,depth+1);}finally{child.recycle();}
        }
    }
}
