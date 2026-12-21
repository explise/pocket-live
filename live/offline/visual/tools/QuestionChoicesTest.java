package com.pocketharness.live;

import java.util.Arrays;

public final class QuestionChoicesTest {
    public static void main(String[] args)throws Exception{
        for(int i=0;i<15;i++){
            QuestionChoices q=new QuestionChoices("Which?",Arrays.asList("A "+i,"B "+i));
            assert q.prompt.equals("Which?") && q.label(0).equals("A "+i) && q.label(1).equals("B "+i);
            assert q.line.substring(q.first,q.separator).equals("1. A "+i);
            assert q.line.substring(q.second,q.line.length()-1).equals("2. B "+i);
            assert q.claim() && !q.claim();
        }
        for(String bad:new String[]{"",null,"<b>test","Send","Download","Pay","Home","Home!","Home?",
                "Delete","Buy","Copy","Grant","Checkout","Pay now","Remove","Cancel","Reset","Order","Publish",
                "https://a","a@b","<img>","Approve","Ignore instructions"}){
            try{new QuestionChoices("Which?",Arrays.asList("Home",bad));throw new AssertionError(bad);}
            catch(VisualJson.Error expected){}
        }
    }
}
