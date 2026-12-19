package com.pocketharness.live;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import com.pocketharness.live.HarnessService.Node;
import java.util.*;
import org.json.JSONObject;

/** Bounded text snapshot. A row can get its label from a non-interactive child. */
final class AccessibleScreen {
    final List<Node> buttons=new ArrayList<>();
    final Set<String> selected=new LinkedHashSet<>();
    final Set<String> lines=new LinkedHashSet<>();
    final StringBuilder text=new StringBuilder();
    private final String pkg;
    private int remaining=250;
    private Node match;
    private boolean clicked;

    AccessibleScreen(String target) { pkg=target.split(" / ",2)[0]; }

    boolean click(AccessibilityNodeInfo root,Node expected) {
        match=expected;
        read(root,0);
        return clicked;
    }

    boolean scrollForward(AccessibilityNodeInfo n,int depth) {
        if(n==null || depth>30 || remaining--<=0 || n.isPassword() || n.isEditable() ||
            !pkg.equals(String.valueOf(n.getPackageName()))) return false;
        if(n.isVisibleToUser() && n.isEnabled() && n.isScrollable() &&
            n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true;
        for(int i=0;i<n.getChildCount() && remaining>0;i++) {
            AccessibilityNodeInfo child=n.getChild(i);
            if(child==null) continue;
            try { if(scrollForward(child,depth+1)) return true; }
            finally {child.recycle();}
        }
        return false;
    }
    private boolean full() { return clicked || remaining<=0 || text.length()>=4000 || buttons.size()>=60; }

    String read(AccessibilityNodeInfo n,int depth) {
        if (n==null || depth>30 || full()) return "";
        remaining--;
        if (n.isPassword() || n.isEditable() || !pkg.equals(String.valueOf(n.getPackageName()))) return "";
        boolean visible=n.isVisibleToUser();
        boolean button=visible && n.isEnabled() && n.isClickable();
        String own="";
        if (visible) {
            CharSequence label=n.getText();
            if (label==null || label.length()==0) label=n.getContentDescription();
            if (label!=null) own=label.toString().trim();
        }
        String name=own;
        for (int i=0;i<n.getChildCount() && !full();i++) {
            AccessibilityNodeInfo child=n.getChild(i);
            if (child==null) continue;
            try {
                String nested=read(child,depth+1);
                if (name.isEmpty()) name=nested;
            } finally { child.recycle(); }
        }
        if (full()) return "";
        if(visible && !name.isEmpty() && (n.isSelected() || n.isChecked())) selected.add(name);
        if (button && !name.isEmpty() && name.length()<=160) {
            Rect r=new Rect();
            n.getBoundsInScreen(r);
            if (!r.isEmpty()) {
                Node b=new Node();
                b.label=name; b.clickable=true;
                b.x1=r.left; b.y1=r.top; b.x2=r.right; b.y2=r.bottom;
                buttons.add(b);
                lines.add(name);
                text.append("#").append(buttons.size()).append(" ").append(JSONObject.quote(name)).append('\n');
                if (match!=null && name.equals(match.label) &&
                        r.equals(new Rect(match.x1,match.y1,match.x2,match.y2)))
                    clicked=n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return "";
            }
        }
        if (!own.isEmpty()) lines.add(own.substring(0,Math.min(own.length(),500)));
        if (!own.isEmpty()) text.append(JSONObject.quote(own.substring(0,Math.min(own.length(),500)))).append('\n');
        return n.isClickable() ? "" : name;
    }
}
