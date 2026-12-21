package com.pocketharness.live;

import java.util.*;

/** Task-local feedback. Never persist screen data or carry node ids across observations. */
final class AgentTrace {
    static final int MAX_STEPS=16;
    private static final int MAX_TAP_REPEATS=3;
    /** Per-screen completion reservations. Cleared on observed change, not carried across screens. */
    private final Set<String> usedOnScreen=new HashSet<>();
    /** Bounds tap attempts by public label across cosmetic screen changes. */
    private final Map<String,Integer> repeatTaps=new HashMap<>();
    private final Deque<String> recent=new ArrayDeque<>();
    private String pending="";
    private int failures;
    private final Deque<String> path=new ArrayDeque<>();
    private final Set<String> explored=new HashSet<>();
    private String pendingKey="";
    private boolean pendingTap;
    boolean canBack(){return !path.isEmpty();}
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
        if(screen==null || id==null)return false;
        AgentStep tap=new AgentStep("tap",id,"");
        Integer attempts=repeatTaps.get(repeatKey(tap,screen));
        return explored.contains(exactKey(tap,screen)) || usedOnScreen.contains(exactKey(tap,screen)) || (attempts!=null && attempts>=MAX_TAP_REPEATS);
    }
    boolean reserve(AgentStep step,ScreenBinding screen){
        if(step==null || step.tool==null) return false;
        if(step.tool.equals("wait")) return true;
        if(screen==null) return false;
        String exact=exactKey(step,screen);
        if(explored.contains(exact) || usedOnScreen.contains(exact)) return false;
        if(step.tool.equals("tap")){
            String repeat=repeatKey(step,screen);
            int count=repeatTaps.containsKey(repeat)?repeatTaps.get(repeat):0;
            if(count>=MAX_TAP_REPEATS) return false;
            repeatTaps.put(repeat,count+1);
        }
        usedOnScreen.add(exact);
        return true;
    }
    void executed(AgentStep step,ScreenBinding screen,boolean dispatched){
        if(step==null) return;
        String description=step.describe(screen);
        if(!dispatched){
            release(step,screen);
            rejected(description+" failed");
            return;
        }
        if(step.tool.equals("back") && canBack())explored.add(path.pop());
        pendingTap=step.tool.equals("tap");
        pendingKey=pendingTap?exactKey(step,screen):"";
        pending=description.trim();
    }
    void observed(boolean changed){
        if(pending.isEmpty())return;
        if(changed){
            if(pendingTap)path.push(pendingKey);
            failures=0;
            add(pending+" → screen changed");
            // A new observation gets a fresh local control cache. The global
            // tap repeat budget still bounds cosmetic-change loops.
            usedOnScreen.clear();
        }else rejected(pending+" → unchanged");
        pending="";
    }
    private void release(AgentStep step,ScreenBinding screen){
        if(screen!=null)usedOnScreen.remove(exactKey(step,screen));
        if("tap".equals(step.tool) && screen!=null){
            String repeat=repeatKey(step,screen);
            Integer count=repeatTaps.get(repeat);
            if(count==null)return;
            if(count<=1)repeatTaps.remove(repeat);
            else repeatTaps.put(repeat,count-1);
        }
    }
    private static String exactKey(AgentStep step,ScreenBinding screen){
        ScreenBinding.Anchor a=screen.anchor(step.id);
        String identity=a==null?"id:"+step.id:a.id+"|"+a.targetLabel+"|"+a.targetRole+"|"+
            a.tx1+","+a.ty1+","+a.tx2+","+a.ty2;
        return screen.digest+"|"+step.tool+"|"+identity+"|"+step.text;
    }
    private static String repeatKey(AgentStep step,ScreenBinding screen){
        ScreenBinding.Anchor a=screen.anchor(step.id);
        String label=a==null?"":a.targetLabel;
        return step.tool+"|"+label.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT)+"|"+step.text;
    }
}
