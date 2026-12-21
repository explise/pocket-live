package com.pocketharness.live;

import java.util.Arrays;
import java.util.Collections;

public final class ExecutionProofTest {
    static ScreenFrame frame(String provider, long revision, String win, String label) {
        return new ScreenFrame("case", provider, revision, win,
            Arrays.asList(new ScreenFrame.Item("n1",label,"row","",0)),1);
    }

    public static void main(String[] args) {
        java.util.List<String> ready=java.util.Arrays.asList("Contacts","Add contact");
        assert LaunchState.match("Contacts","my contacts")==1;
        assert LaunchState.match("My Files","my files")>LaunchState.match("Files","my files");
        assert LaunchState.match("Contacts","my contact")==0;
        assert LaunchState.match("Contacts","my contacts and mail")==0;
        LaunchState state=new LaunchState("people","home / 1");
        assert state.observe("people / 2",ready,false,true,false)==LaunchState.Result.CHECKING;
        assert state.observe("people / 2",ready,false,true,false)==LaunchState.Result.READY;
        assert state.observe("people / 3",java.util.Arrays.asList("Skip","Sign in"),false,true,false)==LaunchState.Result.SETUP;
        assert LaunchState.message(LaunchState.Result.SETUP,"Contacts").equals("Contacts needs setup.");
        assert state.observe("home / 1",ready,false,true,false)==LaunchState.Result.UNVERIFIED;
        assert state.observe("people / 2",ready,false,false,false)==LaunchState.Result.CANCELLED;
        assert state.observe("people / 2",ready,true,true,false)==LaunchState.Result.PERMISSION;
        assert new LaunchState("people","home / 1").observe("people / 2",java.util.Collections.emptyList(),false,true,true)==LaunchState.Result.UNVERIFIED;
        ExecutionProof actions = new ExecutionProof();
        assert actions.reserve("navigate", "app.one", "On Sale");
        assert actions.reserve("lookup", "app.one", "Express");
        assert !actions.reserve("navigate", "app.one", " on   SALE ");
        assert actions.reserve("lookup", "app.two", "Express");
        assert actions.allowCorrection() && !actions.allowCorrection();
        actions.reset();
        assert actions.allowCorrection() && actions.reserve("navigate", "app.one", "On Sale");
        ScreenFrame f = frame("go", 1, "travel / 1", "Express · 08:45");
        assert !ExecutionProof.stable(null, f);
        assert ExecutionProof.stable(f, frame("go", 1, "travel / 1", "Express · 08:45"));
        assert !ExecutionProof.stable(f, frame("direct", 1, "travel / 1", "Express · 08:45"));
        assert !ExecutionProof.stable(f, frame("go", 2, "travel / 1", "Express · 08:45"));
        assert !ExecutionProof.stable(f, frame("go", 1, "travel / 2", "Express · 08:45"));
        ScreenFrame newer = frame("go", 1, "travel / 1", "Express · 09:00");
        assert !ExecutionProof.stable(f, newer);
        assert ExecutionProof.matches(newer, "express").equals(Collections.singletonList("n1=Express · 09:00"));
        assert ExecutionProof.matches(newer, "Coastal").isEmpty();
        assert ExecutionProof.opened("Travel Board", "itinerary", f).contains("not visible");
        assert ExecutionProof.opened("Travel Board", "Express", f).contains("matching label");
        System.out.println("Verified step history, fresh lookup evidence, replay and consent checks passed");
    }
}
