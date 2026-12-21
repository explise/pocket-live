package com.pocketharness.live;

public final class PlannerRouteTest {
    public static void main(String[] args){
        for(String positive:new String[]{"find the blue folder","take me to History","look for jazz",
                "on this screen, select Jazz","in this app search for rock","tap the library",
                "locate the forecast","view downloads","scroll to the bottom","filter by date"}){
            assert AppGoal.foreground(positive,true)!=null:positive;
            assert AppGoal.foreground(positive,false)==null;
        }
        String[][] requests={
            {"jump to the nearby tab","nearby tab"},{"head to History","History"},
            {"please pull up the menu","menu"},{"bring up filters on this page","filters"},
            {"scroll down to the details","details"},{"scroll up to the library","library"}
        };
        for(String[] request:requests){
            AppGoal goal=AppGoal.foreground(request[0],true);
            assert goal!=null && goal.topic.equals(request[1]):request[0];
            assert AppGoal.foreground(request[0],false)==null;
        }
        for(String negative:new String[]{"what time is it","how do I open settings","do not delete anything",
                "cancel","it","that","again","write a poem","send the message","pay the bill","password settings",
                "open https://x","set an event tomorrow","tap it","select that one","find my password",
                "tap Delete","search for cats in Maps","show the weather","tap the link and buy it",
                "select one or two","tap Send","find anything","search for the bank","find https://x",
                "pull up my phone number","jump to the recipient","head to the bank",
                "bring up the API key","scroll down to something else","jump to the first one",
                "pull up the menu?","jump to the menu and pay","bring up filters in Gallery",
                "head to anywhere","find my passcode","pull up the verification code"})
            assert AppGoal.foreground(negative,true)==null:negative;
        System.out.println("Foreground fallback, consent, ambiguity and exclusion checks passed");
    }
}
