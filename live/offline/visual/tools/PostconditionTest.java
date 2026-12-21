package com.pocketharness.live;

import java.util.Arrays;
import java.util.Collections;

public final class PostconditionTest {
    private static ScreenBinding.Anchor a(String id,String label,boolean clickable){
        return new ScreenBinding.Anchor(id,label,"text","",0,0,100,30,label,"TextView",0,0,100,30,clickable,"");
    }
    private static ScreenBinding s(String digest,ScreenBinding.Anchor... anchors){
        return new ScreenBinding("t","go",1,"app / 1",digest,1,100,Arrays.asList(anchors));
    }
    public static void main(String[] args){
        ScreenBinding before=s("a",a("n1","Aurora",true));
        ScreenBinding after=s("b",a("n1","Aurora",false));
        assert Postcondition.destination(before,after,"Aurora")==Postcondition.Verdict.VERIFIED;
        assert Postcondition.destination(before,before,"Aurora")==Postcondition.Verdict.PENDING;
        assert Postcondition.destination(before,s("c",a("n1","Other",false)),"Aurora")==Postcondition.Verdict.FAILED;
        assert Postcondition.destination(before,s("d",a("n1","Aurora",false),a("n2","Aurora",true)),"Aurora")==Postcondition.Verdict.AMBIGUOUS;
        assert Postcondition.destination(before,s("e",a("n1","Aurora",false),a("n2","Aurora",false)),"Aurora")==Postcondition.Verdict.AMBIGUOUS;
        ScreenBinding already=s("p",a("n1","Aurora",false));
        assert Postcondition.destination(already,s("q",a("n1","Aurora",false)),"Aurora")==Postcondition.Verdict.AMBIGUOUS;
        ScreenBinding otherWindow=new ScreenBinding("t","go",1,"app / 2","x",1,100,
            Collections.singletonList(a("n1","Aurora",false)));
        assert Postcondition.destination(already,otherWindow,"Aurora")==Postcondition.Verdict.VERIFIED;
        assert Postcondition.destination(null,after,"Aurora")==Postcondition.Verdict.FAILED;
        AppGoal lookup=AppGoal.route("Open Gallery and find Aurora",true);
        assert lookup.exactLookup("aurora") && !lookup.exactLookup("Aurora forecast");
        assert !AppGoal.route("Open Gallery and find Aurora and then leave",true).exactLookup("Aurora");
        assert !AppGoal.route("Open Gallery and find Aurora and draft an email about it",true).exactLookup("Aurora");
        assert !AppGoal.route("Open YouTube and play Aurora",true).exactLookup("Aurora");
        AgentStep exact=lookup.visibleLookup(after);
        assert exact!=null && exact.tool.equals("finish") && exact.dispatchable(lookup,after,new AgentTrace());
        assert lookup.visibleLookup(before)==null;
        AppGoal lookUp=AppGoal.route("Open Gallery and look up Aurora",true);
        assert lookUp.visibleLookup(after).dispatchable(lookUp,after,new AgentTrace());
        assert lookUp.visibleLookup(before)==null;
        assert lookUp.visibleLookup(s("duplicates",a("n1","Aurora",false),a("n2","Aurora",false)))==null;
        assert AppGoal.route("Open Gallery and look up Aurora and leave",true).visibleLookup(after)==null;
        assert AppGoal.foreground("Locate Aurora",true).visibleLookup(after)!=null;
        assert AppGoal.foreground("Tap find Aurora",true).visibleLookup(after)==null;
        assert AppGoal.foreground("Tap Aurora",true).visibleLookup(after)==null;
        assert lookup.visibleLookup(s("partial",a("n1","Aurora forecast",false)))==null;
        assert lookup.visibleLookup(s("mixed",a("n1","Aurora",false),a("n2","aurora",true)))==null;
        assert lookup.visibleLookup(new ScreenBinding("t","go",1,"app / 1","d",1,100,after.anchors,false,false,false,true))==null;
        assert AppGoal.route("Open Gallery and find Aurora and put it on a new board",true).visibleLookup(after)==null;
        assert AppGoal.route("Open YouTube and play Aurora",true).visibleLookup(after)==null;
        assert AppGoal.route("Open Gallery and find Aurora then open Maps",true).visibleLookup(after)==null;
        assert lookup.clarifications.answer("Which album?", "Winter");
        assert !lookup.exactLookup("Aurora") && lookup.visibleLookup(after)==null;
        ScreenBinding.Anchor field=new ScreenBinding.Anchor("n1","Aurora","search","",0,0,100,30,
            "Aurora","EditText",0,0,100,30,false,"");
        assert Postcondition.destination(before,s("field",field),"Aurora")!=Postcondition.Verdict.VERIFIED;
        AgentTrace trace=new AgentTrace();
        AgentStep tap=new AgentStep("tap","n1",""),back=new AgentStep("back","","");
        assert trace.reserve(tap,before);
        trace.executed(tap,before,true);
        trace.observed(true);
        assert trace.reserve(back,after);
        trace.executed(back,after,true);
        trace.observed(false);
        assert trace.canBack() && !trace.reserve(back,after);
        System.out.println("Destination postcondition verification passed");
    }
}
