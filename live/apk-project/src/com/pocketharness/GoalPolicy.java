package com.pocketharness.live;

import java.io.*;
import java.util.*;

/** One listwise decision across screen controls, gestures and non-touch operations. */
final class GoalPolicy {
    static final String[] OPS={"click","scroll_down","scroll_up","scroll_left","scroll_right",
        "navigate_back","open_app","input_text","wait","stop","manual"};
    static final int DIM=98;
    private final Grounder targets;
    private final Grounder[] roles=new Grounder[OPS.length];
    private static Grounder read(DataInputStream in,int dimensions)throws IOException{
        int length=in.readInt();
        if(length==0)return null;
        if(length<0 || length>500000)throw new IOException("Invalid policy length");
        byte[] bytes=new byte[length];
        in.readFully(bytes);
        return new Grounder(new ByteArrayInputStream(bytes),0x504f3334,dimensions);
    }
    GoalPolicy(InputStream stream)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream))){
            targets=read(in,DIM);
            if(targets==null)throw new IOException("Missing target model");
            for(int i=0;i<roles.length;i++)roles[i]=read(in,DIM-40);
            if(in.read()!=-1)throw new IOException("Unexpected policy content");
        }
    }

    static final class State {
        final List<Grounder.Row> rows;
        final boolean editable,focused,scroll;
        State(List<Grounder.Row> r,boolean e,boolean f,boolean s){rows=r;editable=e;focused=f;scroll=s;}
        String signature(){
            StringBuilder key=new StringBuilder();
            for(Grounder.Row r:rows)key.append(r.title.length()).append(':').append(r.title).append('/').append(r.t/32).append(',');
            return key.append(editable).append(focused).append(scroll).toString();
        }
    }
    static final class History {
        final int[] ops={-1,-1,-1};
        int steps,same;
        String previous="",signature="";
        void add(State state,int op,String title){
            String key=state.signature();
            same=key.equals(signature)?same+1:0;
            signature=key;
            previous=title;
            steps++;
            ops[2]=ops[1];ops[1]=ops[0];ops[0]=op;
        }
    }
    static final class Decision {
        final int op,index;
        final float[] features;
        float score,roleScore,targetScore;
        Decision(int op,int index,float[] f){this.op=op;this.index=index;features=f;}
    }
    static List<Decision> candidates(String goal,State state,History h){
        List<Grounder.Row> rows=state.rows;
        float[][] local=Grounder.features(goal,h.previous,rows);
        float[] common=new float[DIM];
        int n=29+OPS.length;
        common[n++]=rows.size();common[n++]=state.editable?1:0;
        common[n++]=state.focused?1:0;common[n++]=state.scroll?1:0;
        for(int k:new int[]{0,1,2,3,4,5,6,7,8,9,11}){
            float max=0;
            for(float[] f:local)max=Math.max(max,f[k]);
            common[n++]=max;
        }
        common[n++]=goal.length();
        common[n++]=goal.matches("(?is).*\\d.*")?1:0;
        common[n++]=goal.matches("(?is).*\\b(open|start|launch)\\b.*")?1:0;
        common[n++]=goal.matches("(?is).*\\b(find|search|look|type|enter)\\b.*")?1:0;
        common[n++]=goal.matches("(?is).*\\b(go|back|return)\\b.*")?1:0;
        common[n++]=goal.matches("(?is).*\\b(scroll|swipe|down|up)\\b.*")?1:0;
        common[n++]=h.steps;
        common[n++]=state.signature().equals(h.signature)?1:0;
        common[n++]=h.same;
        common[n++]=h.previous.isEmpty()?0:1;
        for(int id:h.ops){
            if(id>=0)common[n+id]=1;
            n+=OPS.length;
        }
        if(n!=DIM)throw new IllegalStateException("Policy dimensions "+n);
        List<Decision> actions=new ArrayList<>();
        for(int i=0;i<rows.size();i++){
            float[] f=common.clone();
            f[29]=1;
            System.arraycopy(local[i],0,f,0,29);
            actions.add(new Decision(0,i,f));
        }
        for(int i=1;i<OPS.length;i++){
            float[] f=common.clone();f[29+i]=1;
            actions.add(new Decision(i,-1,f));
        }
        return actions;
    }
    List<Decision> rank(String goal,State s,History h){
        List<Decision> list=candidates(goal,s,h);
        score(list);
        Collections.sort(list,(a,b)->Float.compare(b.score,a.score));
        return list;
    }
    void score(List<Decision> list){
        float[] common=Arrays.copyOfRange(list.get(0).features,40,DIM);
        float[] raw=new float[roles.length];
        for(int i=0;i<raw.length;i++)raw[i]=roles[i]==null?-20f:roles[i].score(common);
        for(Decision d:list){
            d.roleScore=raw[d.op];
            d.targetScore=d.op==0?targets.score(d.features):0;
            d.score=d.roleScore+.0001f*d.targetScore;
        }
    }
}
