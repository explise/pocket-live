package com.pocketharness.live;

import java.util.*;

/** Task-local feedback. Never persist screen data or carry node ids across observations. */
final class AgentTrace {
    static final int MAX_STEPS=16;
    private final Set<String> issued=new HashSet<>();
    private final Deque<String> recent=new ArrayDeque<>();
    private String pending="";
    private int failures,depth;
    private boolean pendingTap;
    boolean canBack(){return depth>0;}
    boolean waitedWithoutChange(){return !recent.isEmpty() && recent.getLast().equals("wait → unchanged");}
    void clarified(){failures=0;pending="";add("User clarified the goal. Recheck available items.");}
    boolean stalled(){return failures>=3;}
    List<String> history(){return new ArrayList<>(recent);}
    private void add(String entry){
        if(recent.size()>=6)recent.removeFirst();
        recent.addLast(entry);
    }
    void rejected(String reason){failures++;add(reason);}
    boolean triedTap(ScreenBinding screen,String id){
        return issued.contains(new AgentStep("tap",id,"").key(screen));
    }
    boolean reserve(AgentStep step,ScreenBinding screen){
        return step.tool.equals("wait") || issued.add(step.key(screen));
    }
    void executed(AgentStep step,ScreenBinding screen,boolean dispatched){
        String description=step.describe(screen);
        if(!dispatched){rejected(description+" failed");return;}
        if(step.tool.equals("back"))depth=Math.max(0,depth-1);
        pendingTap=step.tool.equals("tap");
        pending=description.trim();
    }
    void observed(boolean changed){
        if(pending.isEmpty())return;
        if(changed){
            if(pendingTap)depth++;
            failures=0;
            add(pending+" → screen changed");
        }else rejected(pending+" → unchanged");
        pending="";
    }
}
