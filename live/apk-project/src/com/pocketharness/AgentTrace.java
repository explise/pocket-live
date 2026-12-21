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
    private String rejectedDigest="";
    private boolean repeatedInvalid;
    void invalid(String reason,ScreenBinding screen){
        String digest=screen.digest;
        boolean same=!digest.isEmpty() && digest.equals(rejectedDigest);
        rejected(reason);
        rejectedDigest=digest;
        repeatedInvalid=same;
    }
    boolean needsChoice(ScreenBinding screen){
        return failures==2 && repeatedInvalid && rejectedDigest.equals(screen.digest);
    }
    private void clearInvalid(){rejectedDigest="";repeatedInvalid=false;}
    private static class Branch {
        final String exact,label,window;
        final List<String> siblings;
        Branch(String exact, String label, List<String> siblings, String window){
            this.window=window;
            this.exact=exact;this.label=label;this.siblings=siblings;
        }
    }
    private final Deque<Branch> path=new ArrayDeque<>();
    private final List<Branch> abandoned=new ArrayList<>();
    private boolean returning;
    private Branch pendingBranch,pendingBack;
    private static List<String> menu(ScreenBinding screen){
        List<String> labels=new ArrayList<>();
        for(ScreenBinding.Anchor a:screen.anchors)
            if(a.clickable && !AgentStep.risky(a.itemLabel) && !AgentStep.risky(a.targetLabel))
                labels.add(a.itemLabel);
        Collections.sort(labels);
        return labels;
    }
    List<String> parentOptions(){
        return path.isEmpty()?Collections.emptyList():path.peek().siblings;
    }
    private boolean abandoned(ScreenBinding screen,String id){
        ScreenBinding.Anchor a=screen.anchor(id);
        if(a==null || abandoned.isEmpty())return false;
        List<String> current=menu(screen);
        for(Branch b:abandoned){
            if(!b.label.equals(a.itemLabel) || Collections.frequency(b.siblings,b.label)!=1 ||
                    Collections.frequency(current,b.label)!=1)continue;
            if(b.window==null || !b.window.equals(screen.window))continue;
            if(b.siblings.equals(current))return true;
            // A single added or removed sibling may be a transient control. Only
            // infer this on the original window with two other distinct landmarks.
            if(Math.abs(b.siblings.size()-current.size())!=1)continue;
            List<String> smaller=b.siblings.size()<current.size()?b.siblings:current;
            List<String> larger=smaller==current?b.siblings:current;
            if(smaller.size()>=3 && new HashSet<>(larger).size()==larger.size()
                    && new HashSet<>(smaller).size()==smaller.size() && larger.containsAll(smaller))return true;
        }
        return false;
    }
    private final Set<String> explored=new HashSet<>();

    private boolean pendingTap;
    boolean canBack(){return !path.isEmpty() && !returning;}
    boolean waitedWithoutChange(){return !recent.isEmpty() && recent.getLast().equals("wait → unchanged");}
    void clarified(){clearInvalid();failures=0;pending="";add("User clarified the goal. Recheck available items.");}
    boolean retrying(){return failures>0 && !stalled();}
    boolean stalled(){return failures>=3;}
    List<String> history(){return new ArrayList<>(recent);}
    private void add(String entry){
        if(recent.size()>=6)recent.removeFirst();
        recent.addLast(entry);
    }
    void rejected(String reason){clearInvalid();failures++;add(reason);}
    boolean triedTap(ScreenBinding screen,String id){
        if(screen==null || id==null)return false;
        AgentStep tap=new AgentStep("tap",id,"");
        Integer attempts=repeatTaps.get(repeatKey(tap,screen));
        return abandoned(screen,id) || explored.contains(exactKey(tap,screen)) || usedOnScreen.contains(exactKey(tap,screen)) || (attempts!=null && attempts>=MAX_TAP_REPEATS);
    }
    boolean reserve(AgentStep step,ScreenBinding screen){
        if(step==null || step.tool==null) return false;
        if(step.tool.equals("wait")) return true;
        if(screen==null) return false;
        String exact=exactKey(step,screen);
        if(explored.contains(exact) || usedOnScreen.contains(exact)) return false;
        if(step.tool.equals("tap")){
            if(abandoned(screen,step.id))return false;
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
        if(step.tool.equals("back") && canBack()){
            Branch left=path.pop();
            explored.add(left.exact);
            abandoned.add(left);
            pendingBack=left;
            returning=true;
        }
        pendingTap=step.tool.equals("tap");
        if(pendingTap){
            ScreenBinding.Anchor selected=screen.anchor(step.id);
            pendingBranch=new Branch(exactKey(step,screen),selected==null?"":selected.itemLabel,menu(screen),screen.window);
        }
        pending=description.trim();
    }
    void observed(boolean changed){
        if(pending.isEmpty())return;
        if(changed){
            if(pendingTap)path.push(pendingBranch);
            pendingBack=null;
            returning=false;
            clearInvalid();failures=0;
            add(pending+" → screen changed");
            // A new observation gets a fresh local control cache. The global
            // tap repeat budget still bounds cosmetic-change loops.
            usedOnScreen.clear();
        }else{
            if(pendingBack!=null){
                path.push(pendingBack);
                explored.remove(pendingBack.exact);
                abandoned.remove(pendingBack);
                pendingBack=null;
                returning=false;
            }
            rejected(pending+" → unchanged");
        }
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
