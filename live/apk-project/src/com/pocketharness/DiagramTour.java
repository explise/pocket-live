package com.pocketharness.live;

import java.util.*;

/** A read-only walkthrough. Every link belongs to exactly one spoken step. */
final class DiagramTour {
    enum Command { START, TALK, NEXT, BACK, REPEAT, RESUME, EXIT, NONE }
    static Command command(String raw){
        String s=SketchQuery.normalize(raw);
        if(s.matches("talk me through (?:this|the|my)(?: diagram| board| flow| flow chart)?"))return Command.TALK;
        if(s.matches("walk me through (?:this|the|my)(?: diagram| board| flow| flow chart)?|(?:start|begin) (?:a |the )?walk ?through|show (?:the )?first step"))return Command.START;
        if(s.matches("next(?: step)?|go (?:forward|ahead)|move on"))return Command.NEXT;
        if(s.matches("go back(?: one step)?|(?:back|previous)(?: step)?"))return Command.BACK;
        if(s.matches("repeat(?: (?:this|that|the))?(?: step)?|say that again"))return Command.REPEAT;
        if(s.matches("(?:continue|resume)(?: (?:the )?walk ?through)?"))return Command.RESUME;
        if(s.matches("(?:end|exit|finish|close) (?:the )?walk ?through"))return Command.EXIT;
        return Command.NONE;
    }
    final Sketch graph;
    final List<SketchQuery> steps=new ArrayList<>();
    int index;
    DiagramTour(Sketch graph){
        this.graph=graph;
        int[] levels=graph.levels(),cols=graph.columns(levels);
        int n=levels.length;
        List<Integer> order=new ArrayList<>();
        for(int i=0;i<n;i++)order.add(i);
        order.sort(Comparator.comparingInt(i->levels[i]*Sketch.MAX+cols[i]));
        boolean[][] used=new boolean[n][n];
        // Group branches or joins, keeping feedback separate from forward links.
        for(boolean back:new boolean[]{false,true})for(int a:order){
            boolean isolated=true;
            for(int b:order){
                if(graph.links[a][b] || graph.links[b][a])isolated=false;
                if(!pending(a,b,back,levels,used))continue;
                List<Integer> out=new ArrayList<>(),in=new ArrayList<>();
                for(int i:order){
                    if(pending(a,i,back,levels,used))out.add(i);
                    if(pending(i,b,back,levels,used))in.add(i);
                }
                boolean join=in.size()>out.size();
                List<Integer> others=join?in:out;
                // Always consume the current edge, even if the group spans pages.
                int member=join?a:b;
                others.remove(Integer.valueOf(member));others.add(0,member);
                others=others.subList(0,Math.min(3,others.size()));
                for(int i:others)used[join?i:a][join?b:i]=true;
                SketchQuery previous=steps.isEmpty()?null:steps.get(steps.size()-1);
                steps.add(SketchQuery.step(graph,join?b:a,others,join,back,previous));
            }
            if(!back && isolated)steps.add(SketchQuery.step(graph,a,Collections.emptyList(),false,false,null));
        }
    }
    private boolean pending(int a,int b,boolean back,int[] levels,boolean[][] used){
        return graph.links[a][b] && !used[a][b] && (levels[b]<=levels[a])==back;
    }
    boolean move(int delta){
        if(index+delta<0 || index+delta>=steps.size())return false;
        index+=delta;return true;
    }
    SketchQuery current(){return steps.get(index);}
    String progress(){return "Step "+(index+1)+" of "+steps.size();}
}
