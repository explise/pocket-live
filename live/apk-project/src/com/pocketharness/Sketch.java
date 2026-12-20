package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Small editable directed graph. Labels are data only. */
final class Sketch {
    static final int MAX=18;
    final List<String> labels=new ArrayList<>();
    final boolean[][] links=new boolean[MAX][MAX];
    int focus=-1;
    Sketch(){}
    Sketch(Sketch old){
        labels.addAll(old.labels);focus=old.focus;
        for(int i=0;i<MAX;i++)links[i]=old.links[i].clone();
    }
    static boolean request(String raw){
        String s=words(raw);
        return s.matches("(?:please |can you )?(?:(?:open|start|create|draw|make) (?:a |an |the )?(?:new |live )?(?:diagram|flow ?chart|mind map)|(?:open (?:a |the )?(?:blank )?white ?board and )?(?:draw along(?: with me)?|(?:draw|sketch) (?:what|as|while) (?:i say|i speak|i talk|i explain|i m saying|i am saying|we discuss|we talk about|we re talking about|i m talking about)))");
    }
    static String words(String s){
        return s.trim().toLowerCase(Locale.US).replaceAll("[.,!?;:'’]+"," ").replaceAll("\\s+"," ").trim();
    }
    static boolean drawingMode(String text){
        return words(text).matches("(?:use|draw with) deep ?(?:seek|sake)");
    }
    static boolean controlPreview(String text){
        String s=words(text);
        return s.equals("draw") || s.equals("draw with") || s.startsWith("draw with ") ||
            s.startsWith("draw along") || s.startsWith("draw what ") || s.startsWith("draw as ");
    }
    static boolean stopSharing(String text){
        String s=words(text);
        return s.matches(".*\\b(?:stop|cancel|go off ?lines?|keep (?:this |it )?(?:private|local)|pause|wait|never mind|forget (?:that|it)|do not|don t|dont|no more|off the record|turn off deep ?seek|disable deep ?seek|without sharing)\\b.*")
            || s.matches("no|never|enough|offline|private|not now|no thanks");
    }
    static String label(String s){
        String name=s.trim().replaceFirst("^(?:the|a|an|our|my|your) ","").replaceFirst(" both$","");
        return BoardNotes.clean(name);
    }
    int find(String name){
        String clean=label(name);
        if(name.matches("it|this|that|that box|this box|the last one"))return focus;
        for(int i=0;i<labels.size();i++)if(labels.get(i).equalsIgnoreCase(clean))return i;
        return -1;
    }
    int node(String raw){
        int i=find(raw);
        if(i>=0)return i;
        String s=label(raw);
        if(s.isEmpty() || s.length()>38 || labels.size()>=MAX || s.matches("(?i)it|that|this|and|or|the|a|an"))throw new IllegalArgumentException();
        labels.add(s);return labels.size()-1;
    }
    private void connect(String from,String to){
        int source=node(from),dest=node(to);
        if(source==dest)throw new IllegalArgumentException();
        links[source][dest]=true;focus=dest;
    }
    private String[] parts(String s){return s.replaceFirst(" both$","").split(" (?:and|plus) ");}
    private boolean clause(String s){
        s=s.replaceFirst("^(?:so |first |next |and |then |now |basically |actually |after that |from there )+","");
        Matcher m=Pattern.compile("^(?:rename|change) (.+?) (?:to|as) (.+)$").matcher(s);
        if(m.matches()){
            int at=find(m.group(1));
            String value=label(m.group(2));
            if(at<0 || find(m.group(2))>=0 || value.length()>38 || value.isEmpty())return false;
            labels.set(at,value);focus=at;return true;
        }
        m=Pattern.compile("^(?:disconnect|unlink) (.+?) (?:from|and) (.+)$").matcher(s);
        if(m.matches()){
            int a=find(m.group(1)),b=find(m.group(2));
            if(a<0 || b<0 || !links[a][b])return false;
            links[a][b]=false;return true;
        }
        m=Pattern.compile("^(?:connect|link|draw an arrow from) (.+?) (?:to|and) (.+)$").matcher(s);
        if(m.matches()){connect(m.group(1),m.group(2));return true;}
        m=Pattern.compile("^(.+?) (?:sends?|sense|passes?|feeds?|routes?|streams?) (.+?) (?:back )?(?:to|into) (.+)$").matcher(s);
        if(m.matches()){
            String source=m.group(1),target=m.group(3);
            if(source.matches("it|this|that") && focus>=0)source=labels.get(focus);
            for(String medium:parts(m.group(2))){
                if(medium.matches("it|this|that|them"))connect(source,target);
                else{connect(source,medium);connect(medium,target);}
            }
            return true;
        }
        m=Pattern.compile("^(.+?) (?:go(?:es)? (?:back )?(?:to|into|through)|flows? (?:to|into|through)|leads? to|connects? to|feeds? into|splits? into|branches? into|becomes?|creates?|produces?|generates?|outputs?|triggers?|uses?|turns? into|is connected to|are connected to|is sent to|are sent to|has|includes?|contains?|consists of) (.+)$").matcher(s);
        if(m.matches()){
            String a=m.group(1);
            if(a.matches("it|this|that") && focus>=0)a=labels.get(focus);
            for(String from:parts(a))for(String to:parts(m.group(2)))connect(from,to);
            return true;
        }
        m=Pattern.compile("^(.+?) (?:receives?|takes in|gets?) (.+)$").matcher(s);
        if(m.matches()){for(String input:parts(m.group(2)))connect(input,m.group(1));return true;}
        m=Pattern.compile("^(?:(?:we |we re going to |let s |i )?(?:start|begin) with|we have|there is|there are|add|draw|put|the first step is|it starts with) (?:a box (?:called|for|named) )?(.+)$").matcher(s);
        if(m.matches()){
            for(String item:parts(m.group(1)))focus=node(item);
            return true;
        }
        return false;
    }
    // A narrow subset of the offline grammar is safe to commit during assisted
    // drawing. Let the model resolve qualified claims and fuzzy references.
    private static final Pattern QUALIFIED=Pattern.compile(
        "\\b(?:if|unless|when|while|until|after|before|once|then|instead|rather|actually|except|sometimes|usually|only|otherwise|but|or|because|also|maybe|always|never|no|not|without|don|doesn|didn|isn|aren|cannot|can|could|would|should|might|may|must|will|won|need|needs|want|wants|think|suppose|imagine|please|why|how|what|where|which|who|do|does|did|i|we|you|he|she|they|it|them|this|that|those|these|there|its|their|is|are|was|were|has|have|had|change|replace|remove|delete|rename|undo|reverse|disconnect|move|add|ignore)\\b");
    private static final Pattern DIRECT=Pattern.compile(
        "(?:connect|link|draw an arrow from) .+ (?:to|and) .+|.+ (?:sends?|sense|passes?|routes?|streams?|feeds?) .+ (?:to|into) .+|.+ (?:go(?:es)? (?:back )?(?:to|into)|flows? (?:to|into)|feeds? into|leads? to|connects? to|splits? into|branches? into|produces?|outputs?|triggers?|generates?) .+");
    private static final Pattern INCOMPLETE=Pattern.compile(
        ".*\\b(?:the|a|an|and|plus|to|from|in|into|for|then|both|go|goes|sends?|produces?|connects?|with|on|through|gets?|as|back|by|of|like|about)\\b.*");
    Sketch preview(String partial,boolean assisted){
        // A provisional sound-alike is never used for a save or model input.
        String s=words(partial);
        if(s.contains(" son s ") && find(s.substring(0,s.indexOf(" son s ")))>=0)
            s=s.replaceFirst(" son s "," sends ");
        Sketch draft=direct(s);
        if(draft==null && !assisted)draft=apply(partial);
        if(draft==null)return null;
        // A short, changing last syllable often resolves to an existing name.
        // Wait for final speech instead of briefly adding a near-duplicate.
        for(int i=labels.size();i<draft.labels.size();i++){
            String candidate=words(draft.labels.get(i));
            if(candidate.length()<3)continue;
            for(String label:labels){
                String known=words(label);
                int shared=Math.max(3,Math.max(candidate.length(),known.length())-2);
                if(candidate.regionMatches(0,known,0,shared))return null;
            }
        }
        return draft;
    }
    Sketch direct(String raw){
        if(raw.length()>150 || raw.contains("?"))return null;
        String s=words(raw);
        if(QUALIFIED.matcher(s).find() || !DIRECT.matcher(s).matches())return null;
        Sketch next=apply(s);
        if(next==null || next.edges()<=edges())return null;
        for(int i=labels.size();i<next.labels.size();i++){
            String name=words(next.labels.get(i));
            if(name.split(" ").length>3 || INCOMPLETE.matcher(name).matches())return null;
            for(String old:labels){
                String existing=words(old);
                if((" "+existing+" ").contains(" "+name+" ") || (" "+name+" ").contains(" "+existing+" "))return null;
            }
        }
        return next;
    }
    // Preserve the old path for a single optional insertion. Do not guess
    // when the model also renamed nodes, rewired branches or added a subgraph.
    Sketch reconcile(Sketch previous,String raw){
        int n=previous.labels.size();
        String s=words(raw);
        if(labels.size()!=n+1 || edges()>=40 || focus!=n ||
            !labels.subList(0,n).equals(previous.labels) ||
            !s.matches(".*\\b(?:sometimes|optionally|optional)\\b.*") ||
            s.matches(".*\\b(?:not|never|no|always|instead|required|mandatory|must|isn|don|doesn|cannot|without|unless|only)\\b.*"))return this;
        int from=-1,to=-1;
        for(int i=0;i<n;i++){
            if(links[i][n]){if(from>=0)return this;from=i;}
            if(links[n][i]){if(to>=0)return this;to=i;}
        }
        if(from<0 || to<0 || !previous.links[from][to] || links[from][to])return this;
        for(int i=0;i<n;i++)for(int j=0;j<n;j++)
            if((i!=from || j!=to) && previous.links[i][j]!=links[i][j])return this;
        Sketch repaired=new Sketch(this);
        repaired.links[from][to]=true;
        return repaired;
    }
    Sketch apply(String raw){
        Sketch work=new Sketch(this);
        try{
            boolean changed=false;
            for(String s:words(raw).replace(" feed back to "," feedback to ").split(" (?:and then|then) ")){
                if(!work.clause(s) || work.edges()>40)return null;
                changed=true;
            }
            return changed?work:null;
        }catch(IllegalArgumentException e){return null;}
    }
    int edges(){
        int count=0;
        for(boolean[] row:links)for(boolean b:row)if(b)count++;
        return count;
    }
    // Longest forward path, excluding feedback edges, keeps inputs aligned.
    int[] levels(){
        int n=labels.size();
        int[] state=new int[n],level=new int[n];
        ArrayList<Integer> order=new ArrayList<>();
        for(int i=0;i<n;i++){
            boolean incoming=false;
            for(int j=0;j<n;j++)incoming|=links[j][i];
            if(!incoming)visit(i,state,order);
        }
        for(int i=0;i<n;i++)visit(i,state,order);
        Arrays.fill(state,0);
        Collections.reverse(order);
        for(int a:order){
            state[a]=1;
            for(int b=0;b<n;b++)if(links[a][b] && state[b]==0)level[b]=Math.max(level[b],level[a]+1);
        }
        return level;
    }
    // Order siblings by the center of their incoming links. A new intermediate
    // step should inherit the existing lane instead of sorting by creation time.
    int[] columns(int[] levels){
        int n=levels.length;
        int[] order=new int[n];
        double[] x=new double[n],key=new double[n];
        for(int rank=0;rank<n;rank++){
            ArrayList<Integer> row=new ArrayList<>();
            for(int i=0;i<n;i++){
                if(levels[i]!=rank)continue;
                row.add(i);
                int count=0;
                for(int j=0;j<n;j++)if(links[j][i] && levels[j]<rank){
                    key[i]+=x[j];count++;
                }
                key[i]=count==0?.5:key[i]/count;
            }
            row.sort(Comparator.comparingDouble(i->key[i]));
            for(int j=0;j<row.size();j++){
                int id=row.get(j);
                order[id]=j;
                x[id]=(j+.5)/row.size();
            }
        }
        return order;
    }
    private void visit(int a,int[] state,List<Integer> order){
        if(state[a]!=0)return;
        state[a]=1;
        for(int b=0;b<state.length;b++)if(links[a][b])visit(b,state,order);
        order.add(a);
    }
}
