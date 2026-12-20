package com.pocketharness.live;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import com.pocketharness.live.HarnessService.Node;
import java.util.*;
import org.json.JSONObject;

/** Bounded text snapshot. A row can get its label from a non-interactive child. */
final class AccessibleScreen {
    final List<Node> fields=new ArrayList<>();
    private Node focusRequest,searchRequest;
    private AccessibilityNodeInfo searchCandidate;
    boolean search(AccessibilityNodeInfo root,Node expected,String query){
        searchRequest=expected;
        try{
            read(root,0);
            if(full() || fields.size()!=1 || searchCandidate==null || !searchCandidate.refresh())return false;
            AccessibilityNodeInfo n=searchCandidate;
            Rect r=new Rect();n.getBoundsInScreen(r);
            if(!n.isEditable() || !n.isEnabled() || !n.isVisibleToUser() || n.isPassword() ||
                    !pkg.equals(String.valueOf(n.getPackageName())) ||
                    !r.equals(new Rect(expected.x1,expected.y1,expected.x2,expected.y2)) ||
                    !searchEditor(n))return false;
            // Only inspect emptiness at dispatch. Never retain or log the current value.
            if(!(android.os.Build.VERSION.SDK_INT>=26 && n.isShowingHintText()) &&
                    !android.text.TextUtils.isEmpty(n.getText()))return false;
            android.os.Bundle args=new android.os.Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,query);
            return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
        }finally{
            if(searchCandidate!=null)searchCandidate.recycle();
            searchCandidate=null;searchRequest=null;
        }
    }
    private static boolean searchEditor(AccessibilityNodeInfo n){
        CharSequence hint=android.os.Build.VERSION.SDK_INT>=26?n.getHintText():null;
        String id=n.getViewIdResourceName();
        if(!"Search".equals(FieldLabel.get(hint,id)))return false;
        int type=n.getInputType();
        int variation=type & android.text.InputType.TYPE_MASK_VARIATION;
        if((type & android.text.InputType.TYPE_MASK_CLASS)!=android.text.InputType.TYPE_CLASS_TEXT ||
           variation==128 || variation==144 || variation==224)return false;
        return FieldLabel.strongSearch(hint,id);
    }
    private AccessibilityNodeInfo focusCandidate;
    boolean focus(AccessibilityNodeInfo root,Node target){
        focusRequest=target;
        try{
            read(root,0);
            if(focusCandidate==null || full() || fields.size()>=12)return false;
            int count=0;
            for(Node field:fields)if(target.label.equals(field.label))count++;
            return count==1 && focusCandidate.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        }finally{
            if(focusCandidate!=null)focusCandidate.recycle();
            focusCandidate=null;focusRequest=null;
        }
    }
    final List<Node> buttons=new ArrayList<>();
    int resultLists;
    final Set<String> pageTitles=new LinkedHashSet<>();
    final Set<String> headings=new LinkedHashSet<>();
    final Set<String> selected=new LinkedHashSet<>();
    final Set<String> evidence=new LinkedHashSet<>();
    final Set<String> lines=new LinkedHashSet<>();
    final StringBuilder text=new StringBuilder();
    private final String pkg;
    private int remaining=250;
    private Node match;
    private boolean clicked,issued;
    boolean editable,focused,scrollable,forward,backward;
    boolean attemptedClick(){return issued;}
    private final List<String> fragments=new ArrayList<>();
    private int interactive,switches,standardTitles,standardSummaries,navLabels;
    private boolean lastChecked,lastEnabled;

    AccessibleScreen(String target) { pkg=target.split(" / ",2)[0]; }

    boolean click(AccessibilityNodeInfo root,Node expected) {
        match=expected;
        read(root,0);
        return clicked;
    }

    boolean scrollForward(AccessibilityNodeInfo n,int depth) {return scroll(n,depth,true);}
    boolean scroll(AccessibilityNodeInfo n,int depth,boolean forward) {
        if(n==null || depth>30 || remaining--<=0 || n.isPassword() || n.isEditable() ||
            !pkg.equals(String.valueOf(n.getPackageName()))) return false;
        if(n.isVisibleToUser() && n.isEnabled() && n.isScrollable() &&
            n.performAction(forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return true;
        for(int i=0;i<n.getChildCount() && remaining>0;i++) {
            AccessibilityNodeInfo child=n.getChild(i);
            if(child==null) continue;
            try { if(scroll(child,depth+1,forward)) return true; }
            finally {child.recycle();}
        }
        return false;
    }
    boolean complete(){return !full() && fields.size()<12;}
    private boolean full() { return issued || remaining<=0 || text.length()>=4000 || buttons.size()>=60; }

    String read(AccessibilityNodeInfo n,int depth) {return read(n,depth,false);}
    private String read(AccessibilityNodeInfo n,int depth,boolean inResults) {
        if (n==null || depth>30 || full()) return "";
        remaining--;
        if (n.isPassword() || !pkg.equals(String.valueOf(n.getPackageName()))) return "";
        boolean visible=n.isVisibleToUser();
        if(n.isEditable()){
            editable|=visible;focused|=visible && n.isFocused();
            if(visible)interactive++;
            if(visible && n.isEnabled() && fields.size()<12){
                String title=FieldLabel.get(android.os.Build.VERSION.SDK_INT>=26?n.getHintText():null,n.getViewIdResourceName());
                Rect r=new Rect();n.getBoundsInScreen(r);
                if(title!=null && !r.isEmpty()){
                    Node field=new Node();
                    field.label=title;field.role="android.widget.EditText";field.selected=n.isFocused();
                    field.x1=r.left;field.y1=r.top;field.x2=r.right;field.y2=r.bottom;
                    fields.add(field);
                    if(searchRequest!=null && searchCandidate==null && "Search".equals(title) &&
                        r.equals(new Rect(searchRequest.x1,searchRequest.y1,searchRequest.x2,searchRequest.y2)) &&
                        searchEditor(n))searchCandidate=AccessibilityNodeInfo.obtain(n);
                    if(focusRequest!=null && focusCandidate==null && !field.selected && n.isFocusable() &&
                        title.equals(focusRequest.label) && r.equals(new Rect(focusRequest.x1,focusRequest.y1,focusRequest.x2,focusRequest.y2)))
                        focusCandidate=AccessibilityNodeInfo.obtain(n);
                }
            }
            return "";
        }
        if(visible && n.isScrollable()){
            scrollable=true;
            int actions=n.getActions();
            forward|=(actions & AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0;
            backward|=(actions & AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)!=0;
        }
        boolean button=visible && n.isEnabled() && n.isClickable();
        String own="";
        if (visible) {
            CharSequence label=n.getText();
            if (label==null || label.length()==0) label=n.getContentDescription();
            if (label!=null) own=label.toString().trim();
        }
        if(!button && !own.isEmpty() && (android.os.Build.VERSION.SDK_INT>=28 && n.isHeading() ||
                String.valueOf(n.getViewIdResourceName()).endsWith("/collapsing_toolbar")))headings.add(own);
        int titles=standardTitles,summaries=standardSummaries,navBefore=navLabels;
        String resource=n.getViewIdResourceName();
        if(resource==null)resource="";
        String role=String.valueOf(n.getClassName());
        if(visible && !n.isEditable() && !n.isPassword() && !button && !own.isEmpty() && own.length()<=500 && !n.isCheckable() &&
                role.endsWith("TextView") && n.getText()!=null && !n.isSelected())evidence.add(own);
        boolean results=visible && (role.endsWith("ListView") || role.endsWith("RecyclerView")) &&
            resource.matches(".*:id/search_results?(_list|_view|_recycler_view)?");
        if(results)resultLists++;
        if(visible && !button && !own.isEmpty() && role.endsWith("TextView") &&
           resource.matches(".*:id/(large_title|page_title|detail_title|toolbar_title)"))pageTitles.add(own);
        if(visible && !own.isEmpty()){
            if(resource.equals("android:id/title"))standardTitles++;
            if(resource.equals("android:id/summary"))standardSummaries++;
            if(resource.contains(":id/navigation_bar_item_"))navLabels++;
        }
        int start=fragments.size(),prior=switches;
        boolean ownSwitch=visible && n.isCheckable() && String.valueOf(n.getClassName()).endsWith("Switch");
        if(ownSwitch){
            switches++;
            lastChecked=n.isChecked();
            lastEnabled=n.isEnabled();
        }
        if(visible && (n.isCheckable() || n.isClickable() || n.isLongClickable()))interactive++;
        int nestedStart=interactive;
        if(!own.isEmpty())fragments.add(own);
        String name=own;
        for (int i=0;i<n.getChildCount() && !full();i++) {
            AccessibilityNodeInfo child=n.getChild(i);
            if (child==null) continue;
            try {
                String nested=read(child,depth+1,results);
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
                b.nestedAction=interactive!=nestedStart;
                for(int i=start;i<fragments.size();i++){
                    String t=fragments.get(i);
                    if(!name.equals(t) && t.length()<=100 && !t.matches("(?s).*[\\p{C}].*")){b.detail=t;break;}
                }
                b.label=name; b.clickable=true;
                b.selected=n.isSelected();b.checkable=n.isCheckable();b.checked=n.isChecked();
                // Android preferences often expose the label and switch as siblings.
                // Only propagate state when there is exactly one interactive descendant.
                if(lastEnabled && switches-prior==1 && interactive-nestedStart==(ownSwitch?0:1)){
                    b.switchControl=true;b.checkable=true;b.checked=lastChecked;
                }
                b.role=String.valueOf(n.getClassName());
                b.inResults=inResults;
                b.resultRow=(inResults || (n.getCollectionItemInfo()!=null && !n.isLongClickable())) &&
                    (b.role.endsWith("Layout") || b.role.endsWith("TextView") || b.role.endsWith("ViewGroup"));
                b.searchBar=resource.endsWith(":id/open_search_bar") && b.role.endsWith("EditText") &&
                    !n.isLongClickable() && !n.isCheckable() && !n.isSelected();
                b.tab=navLabels>navBefore || resource.matches(".*:id/(tab_|bottom_nav_|navigation_tab_).+");
                b.preference=standardTitles-titles==1 && standardSummaries-summaries<=1 &&
                    b.role.endsWith("Layout") && !b.nestedAction && !n.isLongClickable();
                b.x1=r.left; b.y1=r.top; b.x2=r.right; b.y2=r.bottom;
                buttons.add(b);
                lines.add(name);
                text.append("#").append(buttons.size()).append(" ").append(JSONObject.quote(name)).append('\n');
                if (match!=null && name.equals(match.label) && b.role.equals(match.role) && b.selected==match.selected && b.inResults==match.inResults && b.resultRow==match.resultRow && b.searchBar==match.searchBar && b.tab==match.tab && b.preference==match.preference && b.checked==match.checked && b.checkable==match.checkable && b.switchControl==match.switchControl && b.nestedAction==match.nestedAction && b.detail.equals(match.detail) &&
                        r.equals(new Rect(match.x1,match.y1,match.x2,match.y2))){
                    issued=true;
                    clicked=n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
                return "";
            }
        }
        if (!own.isEmpty()) lines.add(own.substring(0,Math.min(own.length(),500)));
        if (!own.isEmpty()) text.append(JSONObject.quote(own.substring(0,Math.min(own.length(),500)))).append('\n');
        return n.isClickable() ? "" : name;
    }
}
