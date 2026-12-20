package com.pocketharness.live;

import java.util.*;
public class TourTest {
    static void verify(Sketch g){
        DiagramTour t=new DiagramTour(g);
        boolean[][] seen=new boolean[Sketch.MAX][Sketch.MAX];
        BitSet all=new BitSet();
        for(SketchQuery q:t.steps){
            assert !q.spoken().isEmpty() && q.boxes.cardinality()<=4;
            all.or(q.boxes);
            for(int i=0;i<q.edges.length;i++)for(int j=0;j<q.edges.length;j++)if(q.edges[i][j]){
                assert !seen[i][j] && g.links[i][j] && q.boxes.get(i) && q.boxes.get(j);
                seen[i][j]=true;
            }
        }
        assert Arrays.deepEquals(seen,g.links);
        assert all.cardinality()==g.labels.size();
    }
    public static void main(String[] args){
        Random r=new Random(709);
        for(int trial=0;trial<1000;trial++){
            Sketch g=new Sketch();int n=1+r.nextInt(Sketch.MAX);
            for(int i=0;i<n;i++)g.labels.add("Node "+i);
            int m=r.nextInt(41);
            for(int i=0;i<m;i++){int a=r.nextInt(n),b=r.nextInt(n);if(a!=b)g.links[a][b]=true;}
            verify(g);
        }
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model sends actions to the phone").apply("the phone sends feedback to the model");
        DiagramTour t=new DiagramTour(g);verify(g);
        assert t.steps.size()==6 && !t.move(-1);
        assert t.current().answer.equals("User → Audio and Video");
        assert t.move(1) && t.current().answer.equals("Audio and Video → Model");
        assert t.move(4) && t.current().spoken().equals("From Feedback, we loop back to Model.") && !t.move(1);
        assert DiagramTour.command("do not talk me through this diagram")==DiagramTour.Command.NONE;
        System.out.println("Walkthrough coverage, order and navigation passed on 1000 seeded graphs and a feedback loop");
    }
}
