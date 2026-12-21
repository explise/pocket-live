package com.pocketharness.live;

import java.math.BigDecimal;
import java.util.*;

/** Planning metadata can suggest a sequence, never permissions or completion. */
final class GoalPlan {
    private static final Map<String,String> LABELS=new LinkedHashMap<>();
    static {
        LABELS.put("browse","Browsing");
        LABELS.put("search","Searching");
        LABELS.put("compare","Comparing results");
        LABELS.put("select","Choosing a result");
        LABELS.put("verify","Checking the result");
        LABELS.put("recover","Trying another way");
    }
    final List<String> stages;
    final int progress;

    private GoalPlan(List<String> stages,int progress){
        this.stages=Collections.unmodifiableList(stages);
        this.progress=progress;
    }

    String caption(){
        return (progress+1)+" of "+stages.size()+" · "+LABELS.get(stages.get(progress));
    }

    static final class Reply {
        final GoalPlan plan;
        final AgentStep action;
        final SpokenPair options;
        Reply(GoalPlan plan,AgentStep action){this(plan,action,null);}
        Reply(GoalPlan plan,AgentStep action,SpokenPair options){
            this.plan=plan;this.action=action;this.options=options;
        }
    }

    static Reply parse(String reply,AppGoal goal,ScreenBinding screen,AgentTrace trace,ActionMenu menu)
            throws VisualJson.Error {
        return parse(ModelTurn.STRICT,reply,goal,screen,trace,menu);
    }

    static Reply parse(ModelTurn format,String reply,AppGoal goal,ScreenBinding screen,
                       AgentTrace trace,ActionMenu menu) throws VisualJson.Error {
        Map<?,?> root=format.decode(reply);
        GoalPlan plan=root.containsKey("plan")?parsePlan(root.remove("plan")):null;
        if(root.containsKey("choices")){
            if(!"ask".equals(root.get("tool")) || root.size()!=3)throw new VisualJson.Error("choices");
            String prompt=AgentStep.field(root,"text");
            Object choices=root.get("choices");
            if(!goal.clarifications.accepts(prompt) || !(choices instanceof List)
                    || ((List<?>)choices).size()!=2)throw new VisualJson.Error("question");
            List<ScreenBinding.Anchor> options=new ArrayList<>();
            List<String> labels=new ArrayList<>();
            for(Object id:(List<?>)choices){
                ScreenBinding.Anchor anchor=id instanceof String?screen.anchor((String)id):null;
                if(anchor==null || (!"tap".equals(menu.targets.get(id)) && !AgentStep.evidence(goal,screen,anchor)))
                    throw new VisualJson.Error("choice id");
                String label=anchor.itemLabel.trim();
                if(label.length()>36 || !label.matches("[A-Za-z0-9][A-Za-z0-9 '()-]*"))
                    throw new VisualJson.Error("choice label");
                options.add(anchor);
                labels.add(label);
            }
            if(labels.get(0).equalsIgnoreCase(labels.get(1)))throw new VisualJson.Error("duplicate");
            // Keep the numbered order in the question for voice replies like "the second one".
            String line=prompt.substring(0,prompt.length()-1)+" — 1. "+labels.get(0)+" or 2. "+labels.get(1)+"?";
            if(!goal.clarifications.accepts(line))throw new VisualJson.Error("unsafe choices");
            return new Reply(plan,new AgentStep("ask","",line),new SpokenPair(screen.window,options));
        }
        AgentStep step=AgentStep.parseTool(root,goal,screen,trace.canBack());
        if(!menu.permits(step))return new Reply(null,null);
        return new Reply(plan,step);
    }

    private static GoalPlan parsePlan(Object raw) throws VisualJson.Error {
        if(!(raw instanceof Map))throw new VisualJson.Error("plan");
        Map<?,?> m=(Map<?,?>)raw;
        if(m.size()!=2 || !(m.get("stages") instanceof List) || !(m.get("progress") instanceof BigDecimal))
            throw new VisualJson.Error("plan keys");
        List<?> list=(List<?>)m.get("stages");
        if(list.isEmpty() || list.size()>5)throw new VisualJson.Error("stage count");
        List<String> stages=new ArrayList<>();
        for(Object value:list){
            if(!LABELS.containsKey(value))throw new VisualJson.Error("stage");
            stages.add((String)value);
        }
        BigDecimal index=(BigDecimal)m.get("progress");
        if(index.scale()!=0 || index.signum()<0 || index.compareTo(BigDecimal.valueOf(list.size()))>=0)
            throw new VisualJson.Error("stage index");
        return new GoalPlan(stages,index.intValue());
    }
}
