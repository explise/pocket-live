package com.pocketharness.live;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import com.pocketharness.live.HarnessService.Node;

/** Local read only. Bind each value to the bounds of the Android row that contained it. */
final class RowReader {
    final List<String> rows=new ArrayList<>();
    final List<Node> sources=new ArrayList<>();
    private int budget=500, lists;
    private boolean inList,onlyList,forward,omitted;
    private String listId;
    static RowReader list(HarnessService service,String window){
        return read(service,window,true);
    }
    boolean canScroll(){return forward;}
    boolean incomplete(){return omitted;}
    boolean advance(HarnessService service,String window,LiveRules rules,int ticket){
        if(!rules.current(ticket) || !window.equals(ScreenCapture.activeWindow(service)) ||
            ScreenCapture.unsafeWindow(service,window)!=null)return false;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return false;
        RowReader fresh=new RowReader(pkg);
        fresh.onlyList=true;fresh.retain=true;
        try{
            fresh.visit(root,0,null);
            return fresh.lists==1 && !fresh.blocked && listId.equals(fresh.listId) && rows.equals(fresh.rows)
                && fresh.target!=null && rules.current(ticket) && window.equals(ScreenCapture.activeWindow(service))
                && fresh.target.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        }catch(RuntimeException changed){return false;}
        finally{root.recycle();if(fresh.target!=null)fresh.target.recycle();}
    }
    private boolean retain;
    private AccessibilityNodeInfo target;
    private final String pkg;
    private boolean blocked;
    private RowReader(String pkg){this.pkg=pkg;}
    static RowReader read(HarnessService service,String window){
        return read(service,window,false);
    }
    private static RowReader read(HarnessService service,String window,boolean list){
        if(HarnessService.current()!=service || ScreenCapture.unsafeWindow(service,window)!=null)return null;
        String pkg=ScreenCapture.packageOf(window);
        if(pkg.matches("(?i).*(bank|wallet|payment|password|authenticator).*"))return null;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return null;
        RowReader reader=new RowReader(pkg);reader.onlyList=list;
        try{
            reader.visit(root,0,null);
            return reader.blocked || reader.budget<0 || list && reader.lists!=1?null:reader;
        }catch(RuntimeException changed){return null;}finally{root.recycle();}
    }
    private void visit(AccessibilityNodeInfo n,int depth,Node parent){
        if(blocked || --budget<0 || !n.isVisibleToUser())return;
        if(depth>32 || n.isPassword()){blocked=true;return;}
        if(n.isEditable() || !pkg.equals(String.valueOf(n.getPackageName())))return;
        CharSequence data=n.getText();
        if(data==null || data.length()==0)data=n.getContentDescription();
        if(data instanceof android.text.Spanned){
            android.text.Spanned spans=(android.text.Spanned)data;
            StringBuilder clean=new StringBuilder(data);
            for(android.text.style.StrikethroughSpan old:spans.getSpans(0,data.length(),android.text.style.StrikethroughSpan.class))
                for(int k=spans.getSpanStart(old);k<spans.getSpanEnd(old);k++)clean.setCharAt(k,' ');
            data=clean;
        }
        String text=data==null?"":data.toString().trim().replaceAll("\\s+"," ");
        boolean container=n.isScrollable() || String.valueOf(n.getClassName()).matches(".*(ListView|RecyclerView|ScrollView)");
        boolean previous=inList;
        if(onlyList && container){
            inList=true;lists++;
            listId=n.getClassName()+"|"+n.getViewIdResourceName();
            forward=n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            if(retain && target==null)target=AccessibilityNodeInfo.obtain(n);
        }
        boolean start=(!onlyList || inList) && parent==null && !container && (n.getCollectionItemInfo()!=null || n.isClickable() ||
            n.isSelected() || n.isChecked() || !text.isEmpty() && n.getChildCount()==0);
        Node row=parent;
        if(start){
            Rect r=new Rect();n.getBoundsInScreen(r);
            if(r.isEmpty())return;
            row=new Node();row.x1=r.left;row.y1=r.top;row.x2=r.right;row.y2=r.bottom;
            row.role=String.valueOf(n.getClassName());
        }
        if(row!=null){
            row.selected|=n.isSelected() || n.isChecked();
            if(!text.isEmpty() && !row.label.equals(text))
                row.label+=(row.label.isEmpty()?"":" • ")+text;
        }
        for(int i=0;i<n.getChildCount() && budget>0;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null)try{visit(child,depth+1,row);}finally{child.recycle();}
        }
        inList=previous;
        if(budget<=0)blocked=true;
        if(start && !row.label.isEmpty()){
            if(row.label.length()>360 || Hybrid.sensitive(row.label)){
                omitted=true;
                if(row.selected)blocked=true;
                return;
            }
            rows.add(row.label);sources.add(row);
        }
    }
}
