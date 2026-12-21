package com.pocketharness.live;

/** Lives only as long as one settings-to-app journey. */
final class FlowProgress {
    private enum State { PENDING, UNVERIFIED, COMPLETED }
    private State first=State.PENDING, second=State.PENDING;
    private boolean paused, invalid;
    final String setting, app;
    FlowProgress(SwitchGoal goal,String app){
        setting=goal.label+" "+goal.state();
        this.app=app;
    }
    void observedSetting(boolean matches){
        if(!invalid)first=matches?State.COMPLETED:State.UNVERIFIED;
    }
    void launched(){
        if(!invalid && first==State.COMPLETED)second=State.UNVERIFIED;
    }
    void observedApp(){
        if(!invalid && first==State.COMPLETED && second==State.UNVERIFIED)second=State.COMPLETED;
    }
    void cancel(){invalid=true;}
    boolean complete(){return second==State.COMPLETED;}
    boolean pause(){return paused=!invalid && !complete();}
    boolean resume(boolean unlocked,boolean permitted){
        if(!unlocked || !permitted)cancel();
        if(invalid || !paused || complete())return false;
        paused=false;
        first=State.UNVERIFIED;
        return true;
    }
    String summary(){
        return "1. "+setting+" · "+word(first)+"\n2. Open "+app+" · "+word(second);
    }
    String remaining(){
        if(complete())return "Both steps completed.";
        if(first!=State.COMPLETED)return "Check "+setting+" before opening "+app+".";
        return second==State.PENDING?"Open "+app+".":"Check whether "+app+" opened.";
    }
    private static String word(State state){return state.name().toLowerCase(java.util.Locale.US);}
}
