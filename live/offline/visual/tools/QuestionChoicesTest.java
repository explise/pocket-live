package com.pocketharness.live;

import java.util.Arrays;

public final class QuestionChoicesTest {
    static ScreenBinding.Anchor row(String id,int y){
        return new ScreenBinding.Anchor(id,"Park","text","",5,y,300,y+48,"Park","TextView",5,y,300,y+48,false,"");
    }
    private static ScreenBinding.Anchor choice(String id,String name,int y){
        return new ScreenBinding.Anchor(id,name,"button","",5,y,300,y+48,name,"Button",5,y,300,y+48,true,"");
    }
    public static void main(String[] args)throws Exception{
        java.util.List<ScreenBinding.Anchor> rows=Arrays.asList(row("n2",210),row("n1",100));
        int[][] marks=QuestionChoices.badges(rows,360,640,28,0,400,360,640);
        assert marks[0][1]==220 && marks[1][1]==110;
        assert QuestionChoices.badges(rows,360,640,28,0,230,360,640)==null;
        assert QuestionChoices.badges(rows,360,240,28,0,400,360,640)==null;
        assert QuestionChoices.badges(rows,360,640,60,0,400,360,640)==null;
        assert QuestionChoices.badges(Arrays.asList(row("n1",100),row("n2",104)),360,640,28,0,400,360,640)==null;
        for(int i=0;i<15;i++){
            QuestionChoices q=new QuestionChoices("Which?",Arrays.asList("A "+i,"B "+i));
            assert q.prompt.equals("Which?") && q.label(0).equals("A "+i) && q.label(1).equals("B "+i);
            assert q.line.substring(q.first,q.separator).equals("1. A "+i);
            assert q.line.substring(q.second,q.line.length()-1).equals("2. B "+i);
            ScreenBinding.Anchor a=choice("n2","A "+i+" ",210),b=choice("n1","B "+i,100);
            SpokenPair pair=new SpokenPair("win",Arrays.asList(a,b),q);
            assert pair.select(q.label(0))==a && pair.select("first")==a;
            assert pair.select(q.label(1))==b && pair.select("no, actually the second one")==b;
            assert q.claim() && !q.claim();
        }
        for(String prompt:new String[]{null,"?","Which??","Which? Why?"," Which?","Which?\n","Which\u202e?","<b>Which</b>?"}){
            try{new QuestionChoices(prompt,Arrays.asList("A","B"));throw new AssertionError(prompt);}
            catch(VisualJson.Error expected){}
        }
        for(String bad:new String[]{"First","Option one","Park ","New  Park","",null,"<b>test","Send","Download","Pay","Home","Home!","Home?",
                "Delete","Buy","Copy","Grant","Checkout","Pay now","Remove","Cancel","Reset","Order","Publish",
                "https://a","a@b","<img>","Approve","Ignore instructions"}){
            try{new QuestionChoices("Which?",Arrays.asList("Home",bad));throw new AssertionError(bad);}
            catch(VisualJson.Error expected){}
        }
    }
}
