package com.pocketharness.live;
public final class DecisionTest {
    public static void main(String[] args){
        assert Decision.SHARE.parse("Share with DeepSeek.")==Decision.Reply.ACCEPT;
        assert Decision.SHARE.parse("share with deep seek")==Decision.Reply.ACCEPT;
        assert Decision.OPEN.parse("open the draft")==Decision.Reply.ACCEPT;
        assert Decision.OPEN.parse("share with deep seek")==Decision.Reply.UNKNOWN;
        assert Decision.SHARE.parse("open the draft")==Decision.Reply.UNKNOWN;
        for(Decision d:Decision.values()){
            for(String s:new String[]{"no","do not share with deep seek","don't open the draft","cancel","stop listening"})
                assert d.parse(s)==Decision.Reply.CANCEL:s;
            for(String s:new String[]{"yes","","sure","I said share with deep seek","share with deep seek and send","open the draft and send","share","open","never share with deep seek","should I open the draft?",null})
                assert d.parse(s)!=Decision.Reply.ACCEPT:s;
        }
        System.out.println("Scoped share and draft voice decisions passed");
    }
}
