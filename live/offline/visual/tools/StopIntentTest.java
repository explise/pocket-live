package com.pocketharness.live;

public final class StopIntentTest {
    private static void yes(String s){assert StopIntent.matches(s):s;}
    private static void no(String s){assert !StopIntent.matches(s):s;}
    public static void main(String[] args){
        for(String s:new String[]{"stop","Stop!"," stop it ","STOP listening","cancel that.","never mind","nevermind","abort","forget it","halt"})yes(s);
        for(String s:new String[]{"","  ","stopwatch","stop the timer","cancel flight","don't stop","actually stop it now",
                "stop, then open maps","the other one"})no(s);
        AgentSession session=new AgentSession(()->1L);
        for(int i=0;i<100;i++){
            AgentSession.Ticket old=session.begin("Search",false);
            if(i%2==0)session.end(old,AgentSession.State.CANCELLED);
            else session.correct(old,"later");
            assert !session.current(old);
            assert !session.end(old,AgentSession.State.COMPLETED);
        }
        for(int i=0;i<20;i++){
            ActionGate.Approval permit=ActionGate.reviewed(1,i+1,"prepare_draft","board","Title",0,100);
            assert permit.consume(1,i+1,"prepare_draft","board","Title",1);
            assert !permit.consume(1,i+1,"prepare_draft","board","Title",2+i);
        }
        System.out.println("Exact stop phrases interrupt before routing passed");
    }
}
