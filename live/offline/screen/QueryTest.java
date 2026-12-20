package com.pocketharness.live;
import java.util.*;

public class QueryTest {
    static int count(SketchQuery q){
        int n=0;
        for(boolean[] row:q.edges)for(boolean v:row)if(v)n++;
        return n;
    }
    // Independent oracle: transitive closure with a fixed set of original roots.
    static BitSet closure(Sketch g,int skip){
        int n=g.labels.size();
        boolean[][] paths=new boolean[n][n];
        BitSet roots=new BitSet();roots.set(0,n);
        for(int i=0;i<n;i++)for(int j=0;j<n;j++){
            if(g.links[i][j])roots.clear(j);
            paths[i][j]=i!=skip && j!=skip && (i==j || g.links[i][j]);
        }
        for(int k=0;k<n;k++)for(int i=0;i<n;i++)for(int j=0;j<n;j++)
            paths[i][j]|=paths[i][k] && paths[k][j];
        BitSet result=new BitSet();
        for(int i=0;i<n;i++)if(roots.get(i))for(int j=0;j<n;j++)if(paths[i][j])result.set(j);
        return result;
    }
    static void checkPreviews(){
        Random rng=new Random(71);
        for(int t=0;t<500;t++){
            Sketch g=new Sketch();
            int n=2+rng.nextInt(17);
            for(int i=0;i<n;i++)g.labels.add("Node "+i);
            for(int k=0;k<2*n;k++){
                int i=rng.nextInt(n),j=rng.nextInt(n);
                if(i!=j)g.links[i][j]=true;
            }
            Sketch original=new Sketch(g);
            for(int f=0;f<n;f++){
                SketchQuery q=SketchQuery.parse(g,"what if we remove it",f);
                BitSet expected=closure(original,-1);
                expected.andNot(closure(original,f));expected.clear(f);
                assert q.lost.equals(expected);
                for(int i=0;i<n;i++)for(int j=0;j<n;j++)assert !q.edges[i][j] || original.links[i][j];
            }
            assert Arrays.deepEquals(original.links,g.links) && original.labels.equals(g.labels);
        }
        System.out.println("Removal previews matched independent closure on 500 seeded graphs");
    }
    public static void main(String[] args){
        checkPreviews();
        assert SketchQuery.suggest("where should we add a human check");
        assert SketchQuery.suggest("suggest a step to check the address before delivery");
        assert !SketchQuery.suggest("where does feedback go");
        assert SketchQuery.requestedName("Where could we put a legal review before publishing?").equals("Legal review");
        assert SketchQuery.requestedName("Where would a noise filter go?").equals("Noise filter");
        assert SketchQuery.accept("Yes, add it there") && !SketchQuery.accept("don't add it there");
        assert !SketchQuery.accept("add it there and remove the phone");
        Sketch draft=new Sketch().apply("orders go to kitchen");
        SketchEdit e=SketchEdit.insertion(draft,0,1,"Review");
        assert e.result.links[0][2] && e.result.links[2][1] && !e.result.links[0][1];
        assert draft.links[0][1] && draft.labels.size()==2;
        assert SketchEdit.insertion(draft,1,0,"Review")==null;
        assert SketchEdit.insertion(draft,0,1,"Kitchen")==null;
        assert SketchEdit.insertion(draft,0,1,"Review\nUndo")==null;
        SketchQuery proposal=SketchQuery.proposed(e,"Check the order.");
        assert e.relabel("Check").result.labels.get(2).equals("Check");
        assert e.reposition("move it before the kitchen").result.links[2][1];
        assert e.reposition("move it after the kitchen")==null;
        assert e.reposition("move it between kitchen and orders")==null;
        assert proposal.graph==draft && proposal.proposalMarks().boxes.cardinality()==3;
        assert proposal.spoken().contains("Review between Orders and Kitchen");
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model produces text and actions").apply("actions go to the phone")
            .apply("the phone sends feedback to the model");
        int m=g.find("model"),p=g.find("phone");
        SketchQuery input=SketchQuery.parse(g,"What feeds into the model?",p);
        assert count(input)==3 && input.focus==m && input.edges[g.find("feedback")][m];
        SketchQuery output=SketchQuery.parse(g,"and what comes after it",input.focus);
        assert count(output)==2 && output.edges[m][g.find("text")];
        SketchQuery path=SketchQuery.parse(g,"Show me the path from the user to the phone",m);
        assert count(path)==6 && path.boxes.cardinality()==6 && !path.boxes.get(g.find("text"));
        assert path.answer.contains("4 steps");
        assert path.spoken().equals("One shortest path. User to Audio to Model to Actions to Phone."):path.spoken();
        assert input.spoken().equals("Audio, Video and Feedback feed into Model."):input.spoken();
        assert output.spoken().equals("Model leads to Text and Actions.");
        assert SketchQuery.voiceCommand("speak answers")==1;
        assert SketchQuery.voiceCommand("please read that allowed")==2;
        assert SketchQuery.voiceCommand("stop speaking")==-1;
        assert SketchQuery.voiceCommand("do not read that aloud")==0;
        assert count(SketchQuery.parse(g,"show the path from text to audio",m))==0;
        SketchQuery loop=SketchQuery.parse(g,"show me the feedback loop",p);
        assert count(loop)==4 && loop.boxes.cardinality()==4;
        assert g.focus==m && g.edges()==9;
        assert SketchQuery.parse(g,"the model produces text",m)==null;
        assert SketchQuery.parse(g,"don't show the feedback loop",m)==null;
        Sketch h=new Sketch().apply("phone order goes to the cashier").apply("web order goes to the kitchen");
        SketchQuery q=SketchQuery.parse(h,"what comes after order",0);
        assert q.choices.size()==2;
        q.choose("third");assert q.choices.size()==2;
        q.choose("the web one");assert q.choices.isEmpty() && q.answer.contains("Kitchen");
        assert SketchQuery.looksLikeQuestion("What comes somewhere near the model");
        assert !SketchQuery.looksLikeQuestion("the kitchen sends food to the counter");
        assert SketchQuery.parse(g,"what comes to for the phone",m).edges[g.find("actions")][p];
        assert SketchQuery.clear("clear the highlights");
        SketchQuery circle=SketchQuery.parse(g,"Can you circle the model?",p);
        assert circle.focus==m && circle.boxes.cardinality()==1;
        SketchQuery cut=SketchQuery.parse(g,"what happens if we remove it",circle.focus);
        assert cut.lost.cardinality()==4 && cut.lost.get(p) && !cut.lost.get(m) && cut.edges[m][g.find("actions")];
        assert g.edges()==9 && g.labels.size()==8;
        SketchQuery bypass=SketchQuery.parse(g,"what if audio fails",m);
        assert bypass.lost.isEmpty() && bypass.answer.contains("Phone");
        assert bypass.edges[g.find("video")][m] && !bypass.edges[g.find("audio")][m];
        SketchQuery source=SketchQuery.parse(g,"what breaks if we lose the user",m);
        assert source.lost.cardinality()==7;
        Sketch cycle=new Sketch().apply("connect red to blue").apply("connect blue to red");
        assert SketchQuery.parse(cycle,"what if red fails",0).answer.contains("No starting input");
        SketchQuery ambiguous=SketchQuery.parse(h,"what happens if we remove order",0);
        assert ambiguous.choices.size()==2;
        ambiguous.choose("web order");assert ambiguous.lost.cardinality()==1 && ambiguous.lost.get(h.find("kitchen"));
        assert SketchQuery.parse(g,"remove the model",p)==null;
        assert SketchQuery.clear("end preview");
        System.out.println("Diagram questions, follow-up, ambiguity, directed paths and cycles passed");
    }
}
