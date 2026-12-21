package com.pocketharness.live;

import java.util.*;

/** Two spoken alternatives. View IDs and bounds expire after each observation. */
final class SpokenPair {
    private final String window;
    private final List<ScreenBinding.Anchor> choices;
    final QuestionChoices display;
    SpokenPair(String source,List<ScreenBinding.Anchor> items){this(source,items,null);}
    SpokenPair(String source,List<ScreenBinding.Anchor> items,QuestionChoices display){
        this.display=display;
        window=source;
        choices=new ArrayList<>(items);
    }
    List<ScreenBinding.Anchor> anchors(){return Collections.unmodifiableList(choices);}
    static SpokenPair recovery(AppGoal goal,ScreenBinding screen,AgentTrace trace,ActionMenu menu,long now){
        if(!trace.needsChoice(screen) || goal.media || goal.image!=null || goal.draftResult
                || screen.hasEditor || screen.expired(now) || !menu.tools.contains("ask")
                || menu.tools.contains("finish") || menu.targets.size()!=2)return null;
        List<ScreenBinding.Anchor> items=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!"tap".equals(menu.targets.get(a.id)))continue;
            if(TaskRun.cleanLabel(a.itemLabel)==null)return null;
            for(ScreenBinding.Anchor other:screen.anchors)
                if(other!=a && a.itemLabel.equalsIgnoreCase(other.itemLabel))return null;
            items.add(a);
            labels.add(a.itemLabel);
        }
        if(items.size()!=2)return null;
        try{
            QuestionChoices question=new QuestionChoices("Which should I open?",labels);
            if(!goal.clarifications.accepts(question.line))return null;
            return new SpokenPair(screen.window,items,question);
        }catch(VisualJson.Error invalid){return null;}
    }

    ScreenBinding.Anchor select(String answer){
        String words=answer.trim().replaceFirst("(?i)[, ]+please[.!]?$","")
            .replaceFirst("(?i)^(?:no,? )?(?:actually |i meant )","");
        int index=Ordinal.index(words,2);
        for(ScreenBinding.Anchor a:choices)if(a.itemLabel.trim().equalsIgnoreCase(words))
            return index<0 || choices.get(index)==a?a:null;
        return index>=0?choices.get(index):null;
    }
    AgentStep resolve(ScreenBinding.Anchor choice, ScreenBinding fresh, AppGoal goal, AgentTrace trace){
        if(choice==null || !choices.contains(choice) || !window.equals(fresh.window))return null;
        ScreenBinding.Anchor match=null;
        for(ScreenBinding.Anchor item:fresh.anchors){
            if(!choice.itemLabel.equalsIgnoreCase(item.itemLabel))continue;
            if(match!=null)return null;
            match=item;
        }
        if(match==null || choice.clickable!=match.clickable || !choice.itemRole.equals(match.itemRole)
            || !choice.detail.equals(match.detail) || choice.group.isEmpty()!=match.group.isEmpty()
            || !Objects.equals(choice.resource,match.resource) || !choice.targetRole.equals(match.targetRole)
            || !choice.targetLabel.equals(match.targetLabel))return null;
        ActionMenu menu=new ActionMenu(goal,fresh,trace);
        if(match.clickable && "tap".equals(menu.targets.get(match.id)))return new AgentStep("tap",match.id,"");
        return AgentStep.evidence(goal,fresh,match)?new AgentStep("finish",match.id,""):null;
    }
}
