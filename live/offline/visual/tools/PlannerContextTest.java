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
