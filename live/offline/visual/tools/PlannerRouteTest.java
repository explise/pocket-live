package com.pocketharness.live;

public final class PlannerRouteTest {
    public static void main(String[] args){
        for(String positive:new String[]{"find the blue folder","take me to History","look for jazz",
                "on this screen, select Jazz","in this app search for rock","tap the library",
                "locate the forecast","view downloads","scroll to the bottom","filter by date"}){
            assert AppGoal.foreground(positive,true)!=null:positive;
            assert AppGoal.foreground(positive,false)==null;
        }
        for(String negative:new String[]{"what time is it","how do I open settings","do not delete anything",
                "cancel","it","that","again","write a poem","send the message","pay the bill","password settings",
                "open https://x","set an event tomorrow","tap it","select that one","find my password",
                "tap Delete","search for cats in Maps","show the weather","tap the link and buy it",
                "select one or two","tap Send","find anything","search for the bank","find https://x"})
            assert AppGoal.foreground(negative,true)==null:negative;
        System.out.println("Foreground fallback, consent, ambiguity and exclusion checks passed");
    }
}
