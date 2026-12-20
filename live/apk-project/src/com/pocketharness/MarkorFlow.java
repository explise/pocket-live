package com.pocketharness.live;

import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.List;

/** One foreground creation request. No filesystem access. Never retry a create or save click. */
final class MarkorFlow {
    private static final String PKG="net.gsantner.markor";
    private static MarkorFlow active;
    private final HarnessService service;
    private final NoteRequest plan;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final long end=SystemClock.uptimeMillis()+7800;
    private int stage;
    private boolean entered;
    private MarkorFlow(HarnessService s,NoteRequest p){service=s;plan=p;}
    static void cancel(){active=null;}
    static boolean start(Context ctx,String goal){
        NoteRequest p=NoteRequest.parse(goal);
        if(p==null)return false;
        cancel();
        HarnessService s=HarnessService.current();
        if(s==null){Toast.makeText(ctx,"Enable Float over apps to use Markor",Toast.LENGTH_LONG).show();return true;}
        try{
            ctx.startActivity(new Intent(Intent.ACTION_MAIN).setClassName(PKG,PKG+".activity.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            HarnessService.stopLive();
            active=new MarkorFlow(s,p);
            active.later(400);
        }catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(ctx,"Couldn’t open Markor",Toast.LENGTH_SHORT).show();
        }
        return true;
    }
    private void later(int ms){ui.postDelayed(this::tick,ms);}
    private void finish(String text){
        active=null;
        if(text!=null)Toast.makeText(service,text,Toast.LENGTH_LONG).show();
    }
    private AccessibilityNodeInfo one(AccessibilityNodeInfo root,String id){
        List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(id.contains(":")?id:PKG+":id/"+id);
        AccessibilityNodeInfo match=null;
        for(AccessibilityNodeInfo n:nodes){
            if(!n.isVisibleToUser() || !PKG.contentEquals(n.getPackageName()))continue;
            if(match!=null)return null;
            match=n;
        }
        return match;
    }
    private static String text(AccessibilityNodeInfo n){
        return n==null || n.getText()==null?"":n.getText().toString();
    }
    private boolean has(AccessibilityNodeInfo root,String id,String label){
        for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByViewId(PKG+":id/"+id))
            if(n.isVisibleToUser() && label.equalsIgnoreCase(text(n)))return true;
        return false;
    }
    private void click(AccessibilityNodeInfo node,int next){
        if(node==null || !node.isEnabled() || !node.isClickable() || !node.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
            finish("Couldn’t activate that control in Markor");return;
        }
        stage=next;later(350);
    }
    private void fill(AccessibilityNodeInfo field,String value,int next){
        Bundle args=new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        if(!field.isEditable() || !field.isEnabled() || field.isPassword() ||
            !field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)){
            finish("Couldn’t fill that field in Markor");return;
        }
        stage=next;later(200);
    }
    private void tick(){
        if(active!=this || service!=HarnessService.current())return;
        if(SystemClock.uptimeMillis()>end){finish("Check Markor · Couldn’t verify this step");return;}
        AccessibilityNodeInfo r=service.getRootInActiveWindow();
        try{
            if(r==null){later(160);return;}
            if(!PKG.contentEquals(r.getPackageName())){
                if(entered)finish(null);else later(160);
                return;
            }
            entered=true;
            advance(r);
        }catch(RuntimeException changed){finish("Markor changed · Stopped");}
        finally{if(r!=null)r.recycle();}
    }
    private void advance(AccessibilityNodeInfo r){
        String titleId="opoc_filesystem_item__title";
        if(stage==0){
            AccessibilityNodeInfo add=one(r,"fab_add_new_item");
            if(add==null || !has(r,"opoc_filesystem_item__description",Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath()) ||
               r.findAccessibilityNodeInfosByText("Markor").isEmpty()){later(180);return;}
            if(has(r,titleId,plan.name+plan.extension)){finish("That name already exists in Markor");return;}
            click(add,1);return;
        }
        if(stage<=3){
            AccessibilityNodeInfo name=one(r,"new_file_dialog__name"),ext=one(r,"new_file_dialog__ext");
            if(name==null || ext==null){later(160);return;}
            if(stage==1){
                if(!text(name).isEmpty() && !(Build.VERSION.SDK_INT>=26 && name.isShowingHintText()) && !text(name).equals("my_note")){
                    finish("Name field already filled");return;
                }
                fill(name,plan.name,2);return;
            }
            if(!plan.name.equals(text(name))){finish("Check the name in Markor");return;}
            if(!plan.folder && !plan.extension.equals(text(ext))){
                if(stage==3){finish("Check the file extension");return;}
                fill(ext,plan.extension,3);return;
            }
            AccessibilityNodeInfo button=one(r,plan.folder?"android:id/button3":"android:id/button1");
            if(!(plan.folder?"Folder":"OK").equalsIgnoreCase(text(button))){finish("Check the Markor dialog");return;}
            click(button,4);return;
        }
        if(plan.folder){
            if(has(r,titleId,plan.name))finish("Folder created in Markor");
            else later(180);
            return;
        }
        AccessibilityNodeInfo editor=one(r,"document__fragment__edit__highlighting_editor");
        if(editor==null){later(170);return;}
        String title=text(one(r,"note__activity__text_note_title"));
        if(!title.equals(plan.name) && !title.equals(plan.name+plan.extension)){finish("Unexpected note · Stopped");return;}
        if(stage==4){
            if(!text(editor).isEmpty()){finish("Note already has content");return;}
            fill(editor,plan.body,5);return;
        }
        if(!plan.body.equals(text(editor))){finish("Check the note in Markor");return;}
        // Markor enables Save asynchronously after the editor receives a change.
        AccessibilityNodeInfo save=one(r,"action_save");
        if(save==null){later(160);return;}
        if(stage==5){
            if(!save.isEnabled()){later(160);return;}
            click(save,6);return;
        }
        if(save.isEnabled()){later(160);return;}
        finish("Saved in Markor");
    }
}
