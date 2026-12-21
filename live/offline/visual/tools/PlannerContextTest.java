package com.pocketharness.live;

public final class PlannerContextTest {
    public static void main(String[] args){
        AppGoal query=AppGoal.route("Open Gallery and find Winter",true);
        assert PlannerContext.verifiedLookup(query,"Winter album","digest");
        assert !PlannerContext.verifiedLookup(query,"Winter album","");
        assert !PlannerContext.verifiedLookup(query,"Other album","digest");
        assert !PlannerContext.verifiedLookup(query,"Winter password","digest");
        assert !PlannerContext.verifiedLookup(query,"Open Winter","digest");
        assert !PlannerContext.verifiedLookup(AppGoal.route("Open Gallery and find Winter and put it on a new board",true),"Winter","digest");
        assert RecentTurns.followUp("What did you find?") && RecentTurns.followUp("When does it close?");
        assert !RecentTurns.followUp("What did you find and send it");
        RecentTurns turns=new RecentTurns();
        String scope="go/2/example";
        String[] references={
            "Compare it to the first one","Compare that with the second option","How does it compare?",
            "What did you find?","When does it close?","Tell me more about it","Which one is cheaper?",
            "What about the third one?","And the other one?","Can you clarify the second choice?",
            "Go on","Why that one?","Make it shorter","Repeat that","Explain this"
        };
        for(String text:references) assert RecentTurns.followUp(text):text;
        assert !RecentTurns.followUp("Compare it to the first one and send it");
        assert !RecentTurns.followUp("Compare that with my password");
        String[] corrections={
            "actually after nine","no, after nine","I meant the second one","instead use the library",
            "wait, make it Tuesday","sorry, the other address","actually, compare it to the first one",
            "no, the blue one","I meant Friday","instead the north entrance","actually, after lunch",
            "no, use the first option","wait, the third result","sorry, I meant 7 pm","actually the second one"
        };
        for(String text:corrections){
            assert RecentTurns.correction(text):text;
            turns.clear();
            turns.add(scope,"Which day?","Monday","screen",0);
            turns.add(scope,text,"Revised","screen",1);
            java.util.List<java.util.Map<String,String>> prior=PlannerContext.prior(turns,scope,"screen",2,true);
            assert prior.size()==2 && text.equals(prior.get(1).get("request")):text;
        }
        for(int i=0;i<20;i++){
            turns.clear();
            turns.add(scope,"Which park?","North park","screen",0);
            assert PlannerContext.prior(turns,scope,"screen",1,true).size()==1;
            switch(i%5){
                case 0:assert PlannerContext.prior(turns,scope,"screen",RecentTurns.TTL,true).isEmpty();break;
                case 1:assert PlannerContext.prior(turns,scope,"screen",2,false).isEmpty();break;
                case 2:turns.clear();assert PlannerContext.prior(turns,scope,"screen",2,true).isEmpty();break;
                case 3:assert PlannerContext.prior(turns,"other/2/example","screen",2,true).isEmpty();break;
                default:assert PlannerContext.prior(turns,"go/2/other","screen",2,true).isEmpty();
            }
        }
        turns.clear();
        turns.add(scope,"Where?","Paris","old",0);
        assert PlannerContext.prior(turns,scope,"new",1,true).isEmpty();
        turns.add(scope,"Compose a draft","private body","",2);
        assert PlannerContext.prior(turns,scope,"old",3,true).isEmpty();
        turns.add(scope,"Where?","Rome","",4);
        assert PlannerContext.prior(turns,scope,"new",5,true).size()==1;
        System.out.println("Planner scope, digest and private exchange checks passed");
    }
}
