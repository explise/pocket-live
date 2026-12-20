package com.pocketharness.live;

import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Objects;

/** Short-lived local binding. Only the selected string goes to the translator. */
final class ChatSelection {
    final String window;
    final GoCredential.Binding provider;
    final ScreenCapture.Capture capture;
    private int remaining=350, fields;
    private String selected, editorId, original;
    final Rect bubble=new Rect(), composer=new Rect();
    private boolean unsafe;

    private ChatSelection(String window,GoCredential.Binding provider,ScreenCapture.Capture capture){
        this.window=window;this.provider=provider;this.capture=capture;
    }
    static ChatSelection read(HarnessService service,String window,GoCredential.Binding provider,String session){
        if(window.isEmpty() || !Hybrid.visualAllowed(service) || !GoCredential.current(Hybrid.prefs(service),provider)
                || ScreenCapture.packageOf(window).matches("(?i).*(password|payment|wallet|bank|authenticator).*"))return null;
        ScreenCapture.Capture capture=ScreenCapture.capture(service,window,session,provider.provider,
            provider.consentRevision,SystemClock.elapsedRealtime());
        if(!capture.ok())return null;
        ChatSelection source=new ChatSelection(window,provider,capture);
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return null;
        try{source.visit(root,0);}finally{root.recycle();}
        return !source.unsafe && source.remaining>=0 && !source.bubble.isEmpty() &&
            !Translation.privateText(source.selected) && !Hybrid.sensitive(source.selected)
            && window.equals(ScreenCapture.activeWindow(service))?source:null;
    }
    private void visit(AccessibilityNodeInfo node,int depth){
        if(unsafe || --remaining<0 || !node.isVisibleToUser())return;
        if(depth>30 || node.isPassword()){unsafe=true;return;}
        String text=node.getText()==null?"":node.getText().toString();
        if(node.isEditable()){
            fields++;
            String id=node.getViewIdResourceName();
            if(id!=null && id.matches("(?i).*/(?:message|message_input|compose_message_text|chat_input|message_edit_text|entry)") &&
                    node.isEnabled() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)){
                editorId=id;
                original=android.os.Build.VERSION.SDK_INT>=26 && node.isShowingHintText()?"":text;
                node.getBoundsInScreen(composer);
            }
            return;
        }
        int start=node.getTextSelectionStart(),end=node.getTextSelectionEnd();
        boolean range=start>=0 && end>start && end<=text.length();
        if((range || node.isSelected()) && !text.trim().isEmpty() && !node.isCheckable()
                && "android.widget.TextView".contentEquals(String.valueOf(node.getClassName()))){
            if(selected!=null){unsafe=true;return;}
            selected=range?text.substring(start,end):text;
            node.getBoundsInScreen(bubble);
        }
        for(int i=0;i<node.getChildCount() && remaining>=0 && !unsafe;i++){
            AccessibilityNodeInfo child=node.getChild(i);
            if(child!=null)try{visit(child,depth+1);}finally{child.recycle();}
        }
    }
    String text(){return selected;}
    boolean insertable(){return fields==1 && editorId!=null && !composer.isEmpty() && original.length()<2000;}
    boolean current(HarnessService service){
        if(capture.binding.expired(SystemClock.elapsedRealtime()))return false;
        ChatSelection fresh=read(service,window,provider,capture.frame.turnId);
        return fresh!=null && capture.frame.digest.equals(fresh.capture.frame.digest)
            && selected.equals(fresh.selected) && bubble.equals(fresh.bubble)
            && fields==fresh.fields && composer.equals(fresh.composer)
            && Objects.equals(editorId,fresh.editorId) && Objects.equals(original,fresh.original);
    }
    boolean insert(HarnessService service,String draft){
        if(!insertable() || !current(service))return false;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return false;
        try{
            java.util.List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(editorId);
            try{
                if(nodes.size()!=1)return false;
                AccessibilityNodeInfo field=nodes.get(0);
                Rect rect=new Rect();
                if(!field.refresh() || !field.isEditable() || !field.isEnabled() || field.isPassword() ||
                    !field.isVisibleToUser() || !window.equals(ScreenCapture.activeWindow(service)))return false;
                field.getBoundsInScreen(rect);
                String prior=field.getText()==null || (android.os.Build.VERSION.SDK_INT>=26 && field.isShowingHintText())
                    ?"":field.getText().toString();
                if(!composer.equals(rect) || !original.equals(prior))return false;
                String value=prior.isEmpty()?draft:prior+" "+draft;
                if(field.getMaxTextLength()>0 && field.getMaxTextLength()<value.length())return false;
                Bundle args=new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
                return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)
                    && field.refresh() && value.contentEquals(String.valueOf(field.getText()));
            }finally{for(AccessibilityNodeInfo n:nodes)n.recycle();}
        }finally{root.recycle();}
    }
}
