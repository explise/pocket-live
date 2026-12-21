package com.pocketharness.live;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import com.pocketharness.live.HarnessService.Node;

/** Local read only. Bind each value to the bounds of the Android row that contained it. */
final class RowReader {
    final List<String> rows=new ArrayList<>();
    final List<Node> sources=new ArrayList<>();
    private int budget=500;
    private final String pkg;
    private boolean blocked;
    private RowReader(String pkg){this.pkg=pkg;}
    static RowReader read(HarnessService service,String window){
        if(HarnessService.current()!=service || ScreenCapture.unsafeWindow(service,window)!=null)return null;
        String pkg=ScreenCapture.packageOf(window);
        if(pkg.matches("(?i).*(bank|wallet|payment|password|authenticator).*"))return null;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,window);
        if(root==null)return null;
        RowReader reader=new RowReader(pkg);
        try{
            reader.visit(root,0,null);
            return reader.blocked || reader.budget<0?null:reader;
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
        boolean start=parent==null && !container && (n.getCollectionItemInfo()!=null || n.isClickable() ||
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
        if(budget<=0)blocked=true;
        if(start && !row.label.isEmpty()){
            if(row.label.length()>360 || Hybrid.sensitive(row.label)){
                if(row.selected)blocked=true;
                return;
            }
            rows.add(row.label);sources.add(row);
        }
    }
}
