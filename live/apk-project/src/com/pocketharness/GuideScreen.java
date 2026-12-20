package com.pocketharness.live;
import java.util.*;
import com.pocketharness.live.HarnessService.Node;

/** Keep the learned recommendations separate from the allowed operations. */
final class GuideScreen {
    final String window;
    final AccessibleScreen tree;
    final GoalPolicy.State state;
    final List<GoalPolicy.Decision> picks=new ArrayList<>();
    final List<String> titles=new ArrayList<>(),details=new ArrayList<>();
    final String identity;
    final List<Node> choices=new ArrayList<>();
    boolean field(int index){return index>=tree.buttons.size();}
    GuideScreen(String w,AccessibleScreen tree){this(w,tree,true);}
    GuideScreen(String w,AccessibleScreen tree,boolean includeEditors){
        this.window=w;this.tree=tree;
        List<Grounder.Row> rows=new ArrayList<>();
        StringBuilder key=new StringBuilder(w);
        choices.addAll(tree.buttons);
        if(includeEditors)for(Node f:tree.fields)if(choices.size()<60)choices.add(f);
        key.append("/buttons=").append(tree.buttons.size());
        for(Node b:choices){
            rows.add(new Grounder.Row(b.label,b.detail,b.role,b.x1,b.y1,b.x2,b.y2));
            for(String value:new String[]{b.label,b.detail,b.role})key.append('|').append(value.length()).append(':').append(value);
            key.append('|').append(b.x1).append('/').append(b.y1).append('/').append(b.x2).append('/').append(b.y2)
                .append('/').append(b.checkable).append(b.selected).append(b.checked).append(b.nestedAction).append(b.inResults).append(b.resultRow).append(b.searchBar).append(b.tab).append(b.preference);
        }
        state=new GoalPolicy.State(rows,tree.editable,tree.focused,tree.scrollable);
        identity=key.append(tree.resultLists).append(tree.pageTitles).append(tree.headings).append(tree.selected).append('/').append(tree.editable).append(tree.focused).append(tree.scrollable).append(tree.forward).append(tree.backward).toString();
    }
    String destination(String objective){
        String clean=ScreenGoal.clean(objective);
        String target=clean.replaceFirst("^(find|locate|open|view|show|go to|see) (me )?(the |my )?","");
        if(target.equals(clean) || target.isEmpty())return "";
        for(String s:tree.headings)if(ScreenGoal.clean(s).equals(target))return s;
        for(String s:tree.selected)if(ScreenGoal.clean(s).replaceFirst(" tab$","").equals(target))return s;
        return "";
    }
    List<Node> results(String query,Set<String> prior){
        List<Node> matches=new ArrayList<>();
        if(tree.resultLists>1 || !tree.complete() || tree.fields.size()!=1 || !"Search".equals(tree.fields.get(0).label))return matches;
        String needle=" "+ScreenGoal.clean(query)+" ";
        Set<String> names=new HashSet<>();
        for(Node b:tree.buttons){
            if(tree.resultLists==1 && !b.inResults)continue;
            String label=ScreenGoal.clean(b.label);
            if(!(" "+label+" ").contains(needle) || label.startsWith("search ") || b.searchBar)continue;
            if(!b.resultRow || !allowed(b) || !names.add(label) || prior.contains(b.label) ||
                    (!b.detail.isEmpty() && !RowQuery.safe(b.detail)) ||
                    label.matches(".*\\b(no|zero|nothing|results|suggestions|searching|dial|execute|run|activate|block|apply|archive|download|unsubscribe)\\b.*"))
                return Collections.emptyList();
            matches.add(b);
        }
        return matches;
    }
    boolean opened(String label){
        if(!tree.complete() || tree.editable || tree.resultLists!=0)return false;
        return tree.headings.contains(label) || (tree.pageTitles.size()==1 && tree.pageTitles.contains(label));
    }
    static boolean allowed(Node b){
        String label=ScreenGoal.clean(b.label);
        return !b.checkable && !b.nestedAction && !b.selected && !b.checked && RowQuery.safe(b.label)
            && !LiveRules.manual(label) && !LiveRules.cancelled(label)
            && !label.matches(".*\\b(transfer|send|deny|dismiss|upload|download|accept|post|add|create|new|agree|ok|continue|yes|submit|record|join|reply|logout|login|purchase|exit|finish|update|unsubscribe|payment|payments|pay|sync|unlock|pair|next|sign|skip|stop|disable|enable|commit|restart|close|power|password|passcode|permission|permissions)\\b.*")
            && !b.label.matches("[0-9 +*#-]+");
    }
    // Only traverse structural navigation affordances. The learned ranking alone
    // cannot authorize a click, and a duplicate anywhere on screen blocks it.
    GoalPolicy.Decision route(String page,Set<String> visited,int scrolls){
        if(tree.focused || tree.buttons.size()>=60)return null;
        String dest=ScreenGoal.clean(page);
        int exact=0,via=0,exactAt=-1,viaAt=-1,prefs=0,parentCount=0,parentAt=-1;
        for(int i=0;i<tree.buttons.size();i++){
            Node b=tree.buttons.get(i);
            if(b.preference)prefs++;
            String name=ScreenGoal.clean(b.label).replaceFirst(" tab$","");
            if(name.equals(dest)){exact++;exactAt=i;}
            else if((" "+ScreenGoal.clean(b.detail)+" ").contains(" "+dest+" ")){via++;viaAt=i;}
            else if(b.preference && name.length()>=4 && dest.startsWith(name+" ")){
                parentCount++;parentAt=i;
            }
        }
        if(exact>1 || exact==0 && via>1)return null;
        if(exact==0 && via==0 && parentCount>1)return null;
        int idx=exact==1?exactAt:via==1?viaAt:parentAt;
        if(idx>=0){
            Node b=tree.buttons.get(idx);
            if(!allowed(b) || visited.contains(ScreenGoal.clean(b.label)))return null;
            if(!b.preference && !(b.tab && exact==1))return null;
            for(GoalPolicy.Decision pick:picks)if(pick.op==0 && pick.index==idx)return pick;
            return null;
        }
        if(prefs>=2 && Math.abs(scrolls)<3){
            int direction=scrolls<0 || (scrolls==0 && tree.backward) ? 2 : 1;
            for(GoalPolicy.Decision pick:picks)if(pick.op==direction)return pick;
        }
        return null;
    }
    String compose(GoalPolicy policy,String goal,GoalPolicy.History history){
        List<GoalPolicy.Decision> ranked=policy.rank(goal,state,history);
        Set<String> names=new HashSet<>();
        int clicks=0;
        String first=GoalPolicy.OPS[ranked.get(0).op];
        for(GoalPolicy.Decision d:ranked){
            if(d.op==0){
                Node b=choices.get(d.index);
                if(field(d.index)){
                    if(b.selected || clicks>=3 || tree.fields.size()>=12 || tree.focused && b.label.equals("Text field"))continue;
                    int count=0;
                    for(Node f:tree.fields)if(b.label.equals(f.label))count++;
                    if(count!=1 || (d.features[2]==0 && !first.equals("input_text") &&
                            !goal.matches("(?i).*\\b(type|enter|fill|focus|write|edit|search)\\b.*")))continue;
                    titles.add(b.label.equals("Text field")?"Focus text field":"Focus "+b.label);
                    details.add("Place the cursor");picks.add(d);clicks++;
                    continue;
                }
                if(clicks==3 || !allowed(b) || !names.add(ScreenGoal.clean(b.label)))continue;
                boolean related=d.features[2]>0 || d.features[7]>0 || d.features[8]>0;
                if(!related && d.targetScore<0)continue;
                if(!related && !first.equals("click"))continue;
                int count=0;
                for(Node a:tree.buttons)if(ScreenGoal.clean(b.label).equals(ScreenGoal.clean(a.label)))count++;
                if(count!=1)continue;
                titles.add(b.label);details.add(b.detail);
                clicks++;
            }else if((d.op==1 || d.op==2) && tree.scrollable &&
                    (d.op==1?tree.forward:tree.backward)){
                titles.add(d.op==1?"Scroll down":"Scroll up");details.add("");
            }else continue;
            picks.add(d);
        }
        return first;
    }
}
