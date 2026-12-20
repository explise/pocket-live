package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Read-only answers derived solely from the displayed graph. */
final class SketchQuery {
    private static final Pattern INPUT=Pattern.compile("(?:what (?:feeds? into|goes into|comes (?:before|be for|to for)|leads to|flows into)|show (?:the )?inputs (?:to|for|of)) (.+)");
    private static final Pattern OUTPUT=Pattern.compile("(?:what (?:comes after|follows)|show (?:the )?outputs (?:from|for|of)) (.+)|what does (.+?) (?:feed into|lead to|produce|connect to)");
    private static final Pattern PATH=Pattern.compile("(?:show |trace |highlight |find )?(?:the |a )?(?:shortest )?(?:path|route|flow) from (.+?) to (.+)");
    final Sketch graph;
    final BitSet boxes=new BitSet();
    final BitSet lost=new BitSet();
    final boolean[][] edges;
    final List<Integer> choices=new ArrayList<>();
    final String kind;
    private final String[] targets;
    private final int[] resolved={-1,-1};
    private int next;
    int focus;
    String answer;
    private String spoken;
    SketchEdit proposal;
    static boolean suggest(String raw){
        String s=normalize(raw);
        return s.matches("(?:suggest|recommend) (?:a |an |one |another |the )?(?:new |extra |additional )?(?:step|box|stage|check)(?: .*)?") ||
            s.matches("where (?:.* )?(?:add|insert|put|place|include) .+") ||
            s.matches("where (?:should|could|can) (?:we|i|you) (?:out|at) (?:a|an|the) .+") ||
            s.matches("where (?:would|should|could|can) .+ (?:fit|go|belong)");
    }
    static boolean accept(String raw){
        if(normalize(raw).matches("added (?:right )?there"))return true;
        return normalize(raw).matches("(?:(?:yes|okay|ok|sure) )?(?:(?:add|insert|put|place) (?:it|that|this)(?: (?:right )?there)?|apply (?:that|it|the suggestion)|use that suggestion)(?: please)?");
    }
    static String requestedName(String raw){
        Matcher m=Pattern.compile("where (?:should|can|could|would|do) (?:we|i|you) (?:add|insert|put|place|include) (.+?)(?: (?:before|after|between|in the|on the) .*)?|where (?:would|should|could|does|can) (.+?) (?:fit|go|belong)").matcher(normalize(raw));
        if(!m.matches())return "";
        String name=Sketch.label(m.group(1)!=null?m.group(1):m.group(2));
        if(name.matches("(?i)(?:it|this|that|something|(?:new |another )?(?:step|stage|box))") ||
            !name.matches("[A-Za-z][A-Za-z0-9 -]{0,31}") || name.matches("(?i).* (?:to|for|that|which|so) .*"))return "";
        return name;
    }
    static SketchQuery proposed(SketchEdit edit,String reason){
        SketchQuery q=explanation(edit.base,edit.base.focus,reason);
        q.proposal=edit;
        q.answer=edit.from+" → "+edit.value+" → "+edit.to+"\n"+reason;
        q.spoken="I’d put "+edit.value+" between "+edit.from+" and "+edit.to+". "+reason+" Say add it there, or skip it.";
        return q;
    }
    SketchQuery proposalMarks(){
        Sketch g=proposal.result;
        SketchQuery marks=new SketchQuery(g,g.focus,"step");
        for(int i=0;i<g.labels.size();i++){
            if(g.links[i][g.focus])marks.mark(i,g.focus);
            if(g.links[g.focus][i])marks.mark(g.focus,i);
        }
        return marks;
    }
    static int voiceCommand(String text){
        String s=normalize(text);
        if(s.matches("(?:speak|read) (?:the |my )?answers(?: (?:aloud|allowed|out loud))?|turn on spoken answers"))return 1;
        if(s.matches("stop (?:speaking|reading|talking)|(?:mute|silence) (?:the )?answers|turn off spoken answers|silent mode"))return -1;
        if(s.matches("read (?:that|it|this|the answer)(?: (?:aloud|allowed|out loud))?|say that again"))return 2;
        return 0;
    }
    String spoken(){
        if(!choices.isEmpty()){
            ArrayList<String> names=new ArrayList<>();
            for(int i:choices)names.add(graph.labels.get(i));
            return "Which box? "+join(names,"or")+"?";
        }
        return spoken==null?answer:spoken;
    }
    private static String join(List<String> names,String conjunction){
        StringBuilder list=new StringBuilder();
        for(int i=0;i<names.size();i++){
            if(i>0)list.append(i==names.size()-1?" "+conjunction+" ":", ");
            list.append(names.get(i));
        }
        return list.toString();
    }
    static String normalize(String raw){
        return Sketch.words(raw).replaceFirst("^(?:and |please |can you |could you )+","")
            .replaceFirst("^show me ","show ").replace("feed back loop","feedback loop");
    }
    static boolean looksLikeQuestion(String raw){
        return normalize(raw).matches("(?:what|which|where|why|how|who)(?: .*)?|(?:show|trace|highlight|find) (?:the |a |any |all )?(?:paths?|routes?|flows?|inputs?|outputs?|loops?|feedback|cycles?|connections?)(?: .*)?");
    }
    static boolean clear(String raw){
        return normalize(raw).matches("(?:clear|hide|remove) (?:the |all )?(?:highlights?|circles?)|end preview|show (?:the )?(?:whole|full) diagram");
    }
    static SketchQuery parse(Sketch g,String raw,int context){
        String s=normalize(raw);
        Matcher m=INPUT.matcher(s);
        if(m.matches())return new SketchQuery(g,context,"inputs",m.group(1));
        m=OUTPUT.matcher(s);
        if(m.matches())return new SketchQuery(g,context,"outputs",m.group(1)!=null?m.group(1):m.group(2));
        m=PATH.matcher(s);
        if(m.matches())return new SketchQuery(g,context,"path",m.group(1),m.group(2));
        if(s.matches("(?:show|highlight|trace|find) (?:the |all |any )?(?:feedback )?(?:loops?|cycles?)"))
            return new SketchQuery(g,context,"loops");
        m=Pattern.compile("(?:circle|highlight|point (?:at|to)|put a circle around|draw a circle around) (.+)").matcher(s);
        if(m.matches())return new SketchQuery(g,context,"circle",m.group(1));
        // Only resolve the fused speech recognition result when the board supplies the target.
        if(s.equals("what if audiophiles") && g.find("audio")>=0 && g.find("audiophiles")<0)
            s="what if audio fails";
        m=Pattern.compile("what (?:(?:would happen|happens|breaks|changes) )?if (?:(?:we|i) (?:remove|removed|lose|lost|take out) (.+)|(.+?) (?:fails|goes down|is removed|disappears))").matcher(s);
        if(m.matches())return new SketchQuery(g,context,"preview",m.group(1)!=null?m.group(1):m.group(2));
        return null;
    }
    static SketchQuery explanation(Sketch graph,int context,String text){
        SketchQuery result=new SketchQuery(graph,context,"answer");
        result.answer=text;
        return result;
    }
    static boolean conversational(String raw){
        return suggest(raw) || normalize(raw).matches("(?:why|how|where|what|which|who|when|explain|describe|compare|summarize|tell me about|can|could|would|should|is|are|does|do we)(?: .*)?");
    }
    static SketchQuery step(Sketch g,int center,List<Integer> others,boolean inputs,boolean back,SketchQuery previous){
        SketchQuery q=new SketchQuery(g,center,"step");
        q.boxes.set(center);
        String label=g.labels.get(center);
        if(others.isEmpty()){
            q.answer=label+" has no connections.";return q;
        }
        List<String> names=new ArrayList<>();
        for(int i:others){
            q.mark(inputs?i:center,inputs?center:i);
            names.add(g.labels.get(i));
        }
        String group=join(names,"and");
        String source=inputs?group:label,target=inputs?label:group;
        q.answer=source+" → "+target;
        if(back)q.spoken="From "+source+", we loop back to "+target+".";
        else if(inputs)q.spoken=source+" come together at "+target+".";
        else if(others.size()>1)q.spoken="At "+source+", the flow splits into "+target+".";
        else if(previous!=null && previous.focus==center && previous.boxes.cardinality()==2)
            q.spoken="Next, we reach "+target+".";
        else q.spoken="From "+source+", we move to "+target+".";
        if(!inputs && others.size()==1)q.focus=others.get(0);
        return q;
    }
    private SketchQuery(Sketch g,int context,String type,String... names){
        graph=g;kind=type;focus=context;targets=names;
        edges=new boolean[g.labels.size()][g.labels.size()];
        if(!kind.equals("step") && !kind.equals("answer"))resolve();
    }
    private void resolve(){
        while(next<targets.length){
            String name=targets[next];
            if(name.matches("it|that|this|that box") && focus>=0)choices.add(focus);
            else choices.addAll(SketchEdit.matches(graph,name));
            if(choices.isEmpty()){answer="I couldn’t find that box";return;}
            if(choices.size()>1){
                int[] levels=graph.levels(),cols=graph.columns(levels);
                choices.sort(Comparator.comparingInt(i->levels[i]*Sketch.MAX+cols[i]));
                answer="Which box? Say a name or number";return;
            }
            resolved[next++]=choices.remove(0);
        }
        if(kind.equals("circle") || kind.equals("preview")){
            focus=resolved[0];boxes.set(focus);
            if(kind.equals("preview"))preview();
            else answer="Circled "+graph.labels.get(focus);
            return;
        }
        if(kind.equals("path") || kind.equals("loops"))trace();else neighbors();
    }
    void choose(String raw){
        if(choices.isEmpty())return;
        String s=Sketch.words(raw);
        int index=BoardNotes.position(s,choices.size());
        if(index<0 || index>=choices.size()){
            if(s.matches("it|this|that"))return;
            List<Integer> names=SketchEdit.matches(graph,s.replaceFirst(" one$",""));
            names.retainAll(choices);
            if(names.size()!=1)return;
            index=choices.indexOf(names.get(0));
        }
        resolved[next++]=choices.get(index);choices.clear();resolve();
    }
    private void mark(int a,int b){
        boxes.set(a);boxes.set(b);edges[a][b]=true;
    }
    // Preserve the original entry points. Removing a node must never create new inputs.
    private BitSet reachable(BitSet seeds,int excluded){
        BitSet seen=(BitSet)seeds.clone();
        if(excluded>=0)seen.clear(excluded);
        ArrayDeque<Integer> queue=new ArrayDeque<>();
        for(int i=seen.nextSetBit(0);i>=0;i=seen.nextSetBit(i+1))queue.add(i);
        while(!queue.isEmpty()){
            int a=queue.remove();
            for(int b=0;b<edges.length;b++)if(b!=excluded && !seen.get(b) && graph.links[a][b]){
                seen.set(b);queue.add(b);
            }
        }
        return seen;
    }
    private void preview(){
        BitSet roots=new BitSet();
        roots.set(0,edges.length);
        for(int i=0;i<edges.length;i++)for(int j=0;j<edges.length;j++)if(graph.links[i][j])roots.clear(j);
        String label=graph.labels.get(focus);
        BitSet before=reachable(roots,-1);
        if(!before.get(focus)){
            answer="No starting input reaches "+label+". Try showing feedback loops.";return;
        }
        BitSet after=reachable(roots,focus);
        lost.or(before);lost.andNot(after);lost.clear(focus);
        boxes.or(reachable(boxes,-1));
        List<String> missing=new ArrayList<>(),remaining=new ArrayList<>();
        for(int i=0;i<edges.length;i++)if(boxes.get(i)){
            if(i!=focus)(lost.get(i)?missing:remaining).add(graph.labels.get(i));
            for(int j=0;j<edges.length;j++)if(graph.links[i][j] && boxes.get(j) && j!=focus &&
                (i==focus?lost.get(j):lost.get(i)==lost.get(j)))edges[i][j]=true;
        }
        // Trace the surviving incoming routes so the preview shows why there is a fallback.
        BitSet upstream=(BitSet)boxes.clone();
        upstream.and(after);
        ArrayDeque<Integer> queue=new ArrayDeque<>();
        for(int i=upstream.nextSetBit(0);i>=0;i=upstream.nextSetBit(i+1))queue.add(i);
        while(!queue.isEmpty()){
            int j=queue.remove();
            for(int i=0;i<edges.length;i++)if(after.get(i) && graph.links[i][j]){
                mark(i,j);
                if(!upstream.get(i)){upstream.set(i);queue.add(i);}
            }
        }
        String prefix="Without "+label+", ";
        if(missing.isEmpty()){
            answer=prefix+"all other boxes reachable from inputs stay reachable.";
            if(!remaining.isEmpty())answer=prefix+"other inputs or paths still reach "+join(remaining,"and")+".";
        }else{
            answer=prefix+"no input reaches "+join(missing,"or")+".";
            if(!remaining.isEmpty())answer+=" A path remains to "+join(remaining,"and")+".";
        }
    }
    private void neighbors(){
        focus=resolved[0];boxes.set(focus);
        boolean inputs=kind.equals("inputs");
        List<String> names=new ArrayList<>();
        for(int i=0;i<edges.length;i++){
            int a=inputs?i:focus,b=inputs?focus:i;
            if(graph.links[a][b]){mark(a,b);names.add(graph.labels.get(i));}
        }
        String center=graph.labels.get(focus);
        if(names.isEmpty()){answer="No direct "+kind+" for "+center;return;}
        StringBuilder list=new StringBuilder();
        for(String name:names){if(list.length()>0)list.append(", ");list.append(name);}
        String items=join(names,"and");
        spoken=inputs?items+(names.size()==1?" feeds into ":" feed into ")+center+".":center+" leads to "+items+".";
        answer=inputs?list+" → "+center:center+" → "+list;
    }
    private void trace(){
        int n=edges.length,inf=Sketch.MAX+1;
        int[][] d=new int[n][n];
        for(int i=0;i<n;i++)for(int j=0;j<n;j++)d[i][j]=i==j?0:graph.links[i][j]?1:inf;
        for(int k=0;k<n;k++)for(int i=0;i<n;i++)for(int j=0;j<n;j++)
            d[i][j]=Math.min(d[i][j],d[i][k]+d[k][j]);
        if(kind.equals("loops")){
            for(int i=0;i<n;i++)for(int j=0;j<n;j++)if(graph.links[i][j] && d[j][i]<inf)mark(i,j);
            if(!boxes.isEmpty()){
                List<String> names=new ArrayList<>();
                for(int i=boxes.nextSetBit(0);i>=0;i=boxes.nextSetBit(i+1))names.add(graph.labels.get(i));
                spoken=join(names,"and")+" are part of feedback loops.";
            }
            answer=boxes.isEmpty()?"No feedback loops":boxes.cardinality()+" boxes in feedback loops";return;
        }
        int a=resolved[0],b=resolved[1];focus=b;
        boxes.set(a);boxes.set(b);
        if(a==b){answer="Same box · Try “Show feedback loops”";return;}
        if(d[a][b]==inf){answer="No path from "+graph.labels.get(a)+" to "+graph.labels.get(b);return;}
        for(int i=0;i<n;i++)for(int j=0;j<n;j++)
            if(graph.links[i][j] && d[a][i]+1+d[j][b]==d[a][b])mark(i,j);
        List<String> route=new ArrayList<>();
        int at=a;route.add(graph.labels.get(at));
        while(at!=b){
            int next=-1;
            for(int j=0;j<n;j++)if(edges[at][j]){next=j;break;}
            if(next<0)break;
            at=next;route.add(graph.labels.get(at));
        }
        spoken=(boxes.cardinality()>route.size()?"One shortest path. ":"")+route.get(0);
        for(int i=1;i<route.size();i++)spoken+=" to "+route.get(i);
        spoken+=".";
        answer=graph.labels.get(a)+" → "+graph.labels.get(b)+" · "+d[a][b]+(d[a][b]==1?" step":" steps")+" · shortest path";
    }
}
