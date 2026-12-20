package com.pocketharness.live;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

/** Inspect bounds and interaction flags only. Discard incomplete or stale reads. */
final class BarPlacement {
    private final BarClearance slots;
    private int remaining=100;
    private final long deadline=SystemClock.uptimeMillis()+280;
    private final int maxHeight;
    private final Rect bounds=new Rect();
    BarPlacement(BarClearance slots,int maxHeight){this.slots=slots;this.maxHeight=maxHeight;}

    private boolean visit(AccessibilityNodeInfo node,int depth){
        if(--remaining<0 || depth>28 || SystemClock.uptimeMillis()>deadline)return false;
        node.getBoundsInScreen(bounds);
        if(depth>0 && !bounds.isEmpty() && !slots.inRange(bounds.left,bounds.top,bounds.right,bounds.bottom))return true;
        if(node.isVisibleToUser() && bounds.height()<=maxHeight &&
                (node.isClickable() || node.isLongClickable() || node.isEditable() ||
                    node.isCheckable() || node.isSelected() || node.isFocusable()))
            slots.reserve(bounds.left,bounds.top,bounds.right,bounds.bottom);
        for(int i=node.getChildCount()-1;i>=0;i--){
            if(SystemClock.uptimeMillis()>deadline || remaining<=0)return false;
            AccessibilityNodeInfo child=node.getChild(i);
            if(child==null)continue;
            try{if(!visit(child,depth+1))return false;}finally{child.recycle();}
        }
        return true;
    }
    int measure(HarnessService service,String target){
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null)return -1;
        try{
            if(!target.equals(root.getPackageName()+" / "+root.getWindowId()))return -1;
            return visit(root,0)?slots.lift():-1;
        }catch(RuntimeException stale){return -1;}
        finally{root.recycle();}
    }
}
