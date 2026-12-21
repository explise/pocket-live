package com.pocketharness.live;

import com.pocketharness.live.HarnessService.Node;
import java.util.*;

/** A system page may expose the switch directly or a link to the next page.
 * A navigation press must lead to a different candidate. Never repeat a switch press. */
final class SwitchStep {
    final SwitchGoal goal;
    final Set<String> visited=new HashSet<>();
    private String previous="";
    private int stable,refreshes;
    private String anchor;
    boolean attempted;
    Node candidate;
    SwitchStep(SwitchGoal goal){this.goal=goal;}
    String evaluate(StepModel policy,ScreenVector screen,boolean expired){
        candidate=null;
        if(anchor!=null && !anchor.equals(screen.window))return "recover";
        List<Node> toggles=new ArrayList<>(),links=new ArrayList<>();
        for(Node b:screen.settingRows){
            if(b.switchControl)toggles.add(b);else links.add(b);
        }
        List<Node> options=toggles.isEmpty()?links:toggles;
        if(options.size()!=1){
            stable=0;return expired?"recover":"observe";
        }
        candidate=options.get(0);
        String key=screen.window+"|"+candidate.label+"|"+candidate.role+"|"+candidate.x1+"|"+candidate.y1+
            "|"+candidate.x2+"|"+candidate.y2+"|"+candidate.switchControl+"|"+candidate.checked;
        stable=key.equals(previous)?stable+1:1;
        previous=key;
        boolean ready=stable>=(attempted?4:3);
        boolean reached=candidate.switchControl && candidate.checked==goal.on;
        boolean used=SwitchGoal.used(candidate.switchControl,attempted,
            visited.contains(ScreenGoal.clean(candidate.label)),visited.size());
        String op=policy.predict(true,ready,1,reached,used,expired,false,!used);
        if(ready && reached && op.equals("verified"))return "verified";
        if(!expired && !reached && ready && !used && op.equals("press"))return "press";
        return expired?"recover":"observe";
    }
    boolean stale(String window){
        stable=0;
        anchor=window;
        return !attempted && ++refreshes<=2;
    }
    void record(){
        anchor=null;
        refreshes=0;
        if(candidate.switchControl)attempted=true;
        else visited.add(ScreenGoal.clean(candidate.label));
        stable=0;
    }
}
