package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Resolve a spoken diagram edit against the current graph before changing any part of it. */
final class SketchEdit {
    private static final Pattern ARROW=Pattern.compile("^(remove|delete|reverse|flip) (?:the |that )?(?:direct )?(?:arrow|link|connection|line) from (.+?) to (.+)$");
    private static final Pattern UNLINK=Pattern.compile("^(?:disconnect|unlink) (.+?) from (.+)$");
    private static final Pattern INSERT=Pattern.compile("^(?:insert|put|add) (.+?) between (.+?) and (.+)$");
    private static final Pattern RENAME=Pattern.compile("^renamed? (.+?) (?:to|as) (.+)$");
    final Sketch base;
    final String request,operation,from,to,value;
    final List<Integer> choices=new ArrayList<>();
    private int source=-1,destination=-1;
    private boolean pickingSource;
    Sketch result;
    String message;
    private SketchEdit(Sketch g,String request,String op,String from,String to,String value){
        this.base=g;this.request=request;this.operation=op;
        this.from=from;this.to=to;this.value=value;
        resolve();
    }
    // Use exact board indices. Never interpret generated prose as an edit command.
    static SketchEdit insertion(Sketch g,int a,int b,String label){
        if(a<0 || b<0 || a>=g.labels.size() || b>=g.labels.size() || !g.links[a][b] ||
            !label.matches("[A-Za-z][A-Za-z0-9 -]{0,31}"))return null;
        SketchEdit edit=new SketchEdit(g,a,b,label);
        return edit.result==null?null:edit;
    }
    private SketchEdit(Sketch g,int a,int b,String label){
        base=g;operation="insert";from=g.labels.get(a);to=g.labels.get(b);value=label;
        request="Insert "+label+" between "+from+" and "+to;
        source=a;destination=b;apply(b);
    }
    SketchEdit relabel(String label){return insertion(base,source,destination,label);}
    SketchEdit reposition(String raw){
        String s=Sketch.words(raw).replaceFirst("^(?:move|put|place) (?:it|that) ","");
        if(s.startsWith("between ")){
            String[] ends=s.substring(8).split(" and ",-1);
            if(ends.length!=2)return null;
            List<Integer> left=matches(ends[0]),right=matches(ends[1]);
            if(left.size()!=1 || right.size()!=1)return null;
            return insertion(base,left.get(0),right.get(0),value);
        }
        boolean before=s.startsWith("before ");
        if(!before && !s.startsWith("after "))return null;
        List<Integer> options=matches(s.substring(before?7:6));
        if(options.size()!=1)return null;
        int at=options.get(0),other=-1;
        for(int i=0;i<base.labels.size();i++)if(before?base.links[i][at]:base.links[at][i]){
            if(other>=0)return null;
            other=i;
        }
        return insertion(base,before?other:at,before?at:other,value);
    }
    static SketchEdit parse(Sketch g,String raw){
        String s=Sketch.words(raw).replaceFirst("^(?:please |can you |could you |actually |now )+","");
        Matcher m=ARROW.matcher(s);
        if(m.matches())return new SketchEdit(g,raw,m.group(1),m.group(2),m.group(3),"");
        m=UNLINK.matcher(s);
        if(m.matches())return new SketchEdit(g,raw,"remove",m.group(1),m.group(2),"");
        m=INSERT.matcher(s);
        if(m.matches())return new SketchEdit(g,raw,"insert",m.group(2),m.group(3),Sketch.label(m.group(1)));
        m=RENAME.matcher(s);
        if(m.matches())return new SketchEdit(g,raw,"rename",m.group(1),"",Sketch.label(m.group(2)));
        return null;
    }
    private static String norm(String s){
        return Sketch.words(s).replaceAll("[^a-z0-9 ]+"," ").replaceAll("\\s+"," ").trim()
            .replaceFirst("^(?:the |a |an )","").replaceFirst(" (?:box|node)$","");
    }
    private List<Integer> matches(String target){return matches(base,target);}
    static List<Integer> matches(Sketch base,String target){
        String key=norm(target);
        List<Integer> exact=new ArrayList<>(),joined=new ArrayList<>(),partial=new ArrayList<>();
        if(key.isEmpty())return exact;
        if(key.matches("that|it|this") && base.focus>=0){exact.add(base.focus);return exact;}
        for(int i=0;i<base.labels.size();i++){
            String name=norm(base.labels.get(i));
            if(name.equals(key))exact.add(i);
            else if(key.length()>=4 && name.replace(" ","").equals(key.replace(" ","")))joined.add(i);
            else if(key.length()>=2 && (" "+name+" ").contains(" "+key+" "))partial.add(i);
        }
        return !exact.isEmpty()?exact:!joined.isEmpty()?joined:partial;
    }
    private void resolve(){
        choices.clear();
        List<Integer> starts=matches(from);
        boolean rename=operation.equals("rename");
        List<Integer> ends=rename?Collections.emptyList():matches(to);
        if(starts.isEmpty() || !rename && ends.isEmpty()){message="No matching box · Try its full name";return;}
        if(source<0){
            for(int a:starts){
                if(rename){choices.add(a);continue;}
                for(int b:ends)if(base.links[a][b]){choices.add(a);break;}
            }
            if(choices.isEmpty()){message="No direct arrow in that direction";return;}
            if(choices.size()>1){pickingSource=true;message="Which box? Say a name or number";return;}
            source=choices.get(0);choices.clear();
        }
        if(rename){apply(-1);return;}
        for(int b:ends)if(base.links[source][b])choices.add(b);
        if(choices.size()>1){pickingSource=false;message="Which destination? Say a number";return;}
        int b=choices.get(0);choices.clear();apply(b);
    }
    void answer(String raw){
        String s=Sketch.words(raw);
        if(s.matches("cancel|neither|never mind|forget it|go back")){
            choices.clear();message="Edit cancelled";return;
        }
        int n=BoardNotes.position(s,choices.size());
        if(n<0 || n>=choices.size()){
            String name=s.replaceFirst("^(?:i mean |use |choose )","").replaceFirst(" (?:one|please)$","");
            if(!name.matches("it|this|that|the last") && !name.isEmpty()){
                List<Integer> candidates=matches(name);
                candidates.retainAll(choices);
                if(candidates.size()==1)n=choices.indexOf(candidates.get(0));
            }
            if(n<0 || n>=choices.size()){message="Say a name, number or “Cancel”";return;}
        }
        int id=choices.get(n);
        choices.clear();
        if(pickingSource){source=id;resolve();}else apply(id);
    }
    private void apply(int dest){
        Sketch work=new Sketch(base);
        if(operation.equals("rename") || operation.equals("insert")){
            if(value.isEmpty() || value.length()>38 || norm(value).isEmpty()){message="Try a shorter name";return;}
            for(String label:base.labels)if(norm(value).equals(norm(label))){message="That name is already in use";return;}
        }
        if(operation.equals("rename")){
            work.labels.set(source,value);work.focus=source;message="Renamed";
        }else{
            work.links[source][dest]=false;work.focus=dest;
            if(operation.matches("flip|reverse")){
                if(work.links[dest][source]){message="Already linked both ways";return;}
                work.links[dest][source]=true;work.focus=source;message="Arrow reversed";
            }else if(operation.equals("insert")){
                if(work.labels.size()>=Sketch.MAX || base.edges()>=40){message="This diagram is full";return;}
                int at=work.labels.size();work.labels.add(value);
                work.links[source][at]=true;work.links[at][dest]=true;work.focus=at;message="Box inserted";
            }else message="Arrow removed";
        }
        result=work;
    }
}
