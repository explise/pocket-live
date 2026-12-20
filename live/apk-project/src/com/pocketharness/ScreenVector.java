package com.pocketharness.live;
import com.pocketharness.live.HarnessService.Node;
import java.util.*;

/** Bounded local encoding. Retains actionable roles, normalized labels and coarse geometry.
 * Editable fields and password subtrees are omitted upstream. No text history is persisted. */
final class ScreenVector {
    final String window;
    final List<Node> matches=new ArrayList<>();
    final Set<String> labels=new LinkedHashSet<>(),active=new HashSet<>();
    final List<String> controls=new ArrayList<>();
    final List<Node> settingRows=new ArrayList<>();
    final List<Node> rows=new ArrayList<>();
    boolean suggestions;
    final int fingerprint;
    /** Suggestions never replace exact matches or authorize an action. */
    void rank(AccessibleScreen screen,ScreenGoal goal,Grounder model,String previous){
        if(model==null || goal.query==null || goal.query.isEmpty())return;
        List<Grounder.Row> input=new ArrayList<>();
        for(Node b:screen.buttons)
            input.add(new Grounder.Row(b.label,b.detail,b.role,b.x1,b.y1,b.x2,b.y2));
        float[][] matrix=Grounder.features(goal.query,previous,input);
        Map<Node,Float> scores=new IdentityHashMap<>();
        boolean fallback=rows.isEmpty();
        for(int i=0;i<input.size();i++){
            Node b=screen.buttons.get(i);
            float score=model.score(matrix[i]);
            scores.put(b,score);
            if(!fallback || b.checkable || b.nestedAction || !RowQuery.safe(b.label))continue;
            // Require a shared word or stem as well as a positive decision margin.
            if(score>0 && (matrix[i][2]>0 || matrix[i][7]>0 || matrix[i][8]>0))rows.add(b);
        }
        suggestions=fallback && !rows.isEmpty();
        Collections.sort(rows,(a,b)->{
            int tier=suggestions?0:Integer.compare(RowQuery.score(goal.query,b.label,b.detail),
                    RowQuery.score(goal.query,a.label,a.detail));
            return tier!=0?tier:Float.compare(scores.get(b),scores.get(a));
        });
        if(suggestions && rows.size()>3)rows.subList(3,rows.size()).clear();
    }
    String timer="";
    boolean keypad(){
        for(int i=0;i<=9;i++)if(!labels.contains(String.valueOf(i)))return false;
        return true;
    }
    ScreenVector(String w,AccessibleScreen screen,ScreenGoal goal,int step){
        window=w;
        for(String s:screen.selected)active.add(ScreenGoal.clean(s));
        for(Node b:screen.buttons){
            String label=ScreenGoal.clean(b.label);
            if(label.isEmpty())continue;
            labels.add(label);
            if(b.selected||b.checked)active.add(label);
            controls.add(b.role+"/"+label+"/"+(b.x1/64)+"/"+(b.y1/64)+"/"+b.checked);
            if(goal.setting!=null && w.startsWith("com.android.settings / ")){
                if(b.switchControl && goal.setting.target(b.label))settingRows.add(b);
                else if(!b.checkable && !b.nestedAction && b.role.endsWith("Layout") &&
                        goal.setting.link(b.label,b.detail))settingRows.add(b);
            }
            if(goal.query!=null && !b.checkable && !b.nestedAction &&
                    RowQuery.score(goal.query,b.label,b.detail)>0 &&
                    (!w.startsWith("com.android.settings / ") || ((!b.detail.isEmpty() || RowQuery.score(goal.query,b.label,"")==100) && b.role.endsWith("Layout"))))rows.add(b);
            if(goal.matches(step,label) && !LiveRules.manual(label) && !b.checkable)matches.add(b);
        }
        if(goal.draft())for(String line:screen.lines){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^(\\d{1,2})\\s*h(?:ours?)?[, ]+\\s*(\\d{1,2})\\s*m(?:inutes?)?[, ]+\\s*(\\d{1,2})\\s*s(?:econds?)?$").matcher(line.trim());
            if(m.matches())timer=String.format(Locale.US,"%02dh %02dm %02ds",Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)));
        }
        if(goal.query!=null)Collections.sort(rows,(a,b)->Integer.compare(RowQuery.score(goal.query,b.label,b.detail),RowQuery.score(goal.query,a.label,a.detail)));
        fingerprint=Objects.hash(window,controls,active,timer);
    }
    boolean selected(ScreenGoal goal,int step){
        for(String s:active)if(goal.matches(step,s))return true;
        return false;
    }
    boolean watch(){
        return labels.contains("pause") && labels.contains("lap") ||
            labels.contains("start") && (active.contains("stopwatch") || labels.contains("reset"));
    }
}
