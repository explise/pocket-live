package com.pocketharness.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Deterministic navigation recovery checks for AgentTrace. */
public final class TraceRecoveryTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static ScreenBinding.Anchor anchor(String id, String label, int index, String role) {
        int top = index * 120;
        return new ScreenBinding.Anchor(id, label, role, "", 0, top, 300, top + 80,
            role.equals("text") ? "" : label, "android.widget.Button", 0, top, 300, top + 80,
            !role.equals("text"), label);
    }

    private static ScreenBinding screen(String digest, ScreenBinding.Anchor... items) {
        return new ScreenBinding("t", "go", 1, "example / 1", digest, 1, 100, Arrays.asList(items));
    }

    private static ScreenBinding duplicateLabels(String digest) {
        return screen(digest,
            anchor("n1", "Open", 0, "button"),
            anchor("n2", "Open", 1, "button"),
            anchor("n3", "Details", 2, "button"));
    }

    private static void abandonedIsWindowBound() {
        AgentTrace trace=new AgentTrace();
        ScreenBinding parent=screen("parent",anchor("n1","Library",0,"button"),anchor("n2","Details",1,"button"));
        AgentStep open=new AgentStep("tap","n1",""), back=new AgentStep("back","","");
        check(trace.reserve(open,parent),"initial tap");
        trace.executed(open,parent,true);
        trace.observed(true);
        ScreenBinding child=screen("child",anchor("n1","Albums",0,"button"));
        check(trace.reserve(back,child),"return from branch");
        trace.executed(back,child,true);
        trace.observed(true);
        ScreenBinding same=new ScreenBinding("t","go",1,parent.window,"refreshed",2,100,parent.anchors);
        check(trace.triedTap(same,"n1") && !trace.reserve(open,same),"do not re-enter the abandoned branch");
        ScreenBinding other=new ScreenBinding("t","go",1,"example / 2","other",3,100,parent.anchors);
        check(!trace.triedTap(other,"n1") && trace.reserve(open,other),"distinct window with matching labels");
    }

    private static void waitAndBudget() {
        AgentTrace trace = new AgentTrace();
        ScreenBinding list = screen("list", anchor("n1", "Open", 0, "button"));
        AgentStep wait = new AgentStep("wait", "", "");
        trace.executed(wait, list, true);
        trace.observed(false);
        check(trace.waitedWithoutChange(), "unchanged wait is its own history outcome");
        for (int i = 0; i < 2; i++) {
            trace.executed(wait, list, true);
            trace.observed(false);
        }
        check(trace.waitedWithoutChange(), "latest unchanged wait visible");
        check(trace.stalled(), "three unchanged outcomes stall");
        for (int i = 0; i < 10; i++) trace.rejected("retry " + i);
        check(trace.history().size() == 6, "only six outcomes retained");
        check(trace.history().get(5).equals("retry 9"), "newest outcome retained");
        check(AgentTrace.MAX_STEPS == 16, "decision budget unchanged");
    }

    private static void failedDispatchRetry() {
        AgentTrace trace = new AgentTrace();
        ScreenBinding screen = screen("a1", anchor("n1", "Open", 0, "button"));
        AgentStep tap = new AgentStep("tap", "n1", "");
        check(trace.reserve(tap, screen), "first reservation accepted");
        check(trace.triedTap(screen, "n1"), "reserved tap is remembered for this screen");
        check(!trace.reserve(tap, screen), "same control cannot be reserved twice");
        trace.executed(tap, screen, false);
        check(!trace.triedTap(screen, "n1"), "failed dispatch releases reservation for retry");
        check(trace.reserve(tap, screen), "legitimate retry after transient failure accepted");
        trace.executed(tap, screen, true);
        trace.observed(true);
        check(trace.canBack(), "successful tap increases back depth");
        check(trace.history().get(trace.history().size() - 1).contains("screen changed"), "success outcome recorded");
    }

    private static void duplicateLabels() {
        AgentTrace trace = new AgentTrace();
        ScreenBinding screen = duplicateLabels("dup1");
        AgentStep first = new AgentStep("tap", "n1", "");
        AgentStep second = new AgentStep("tap", "n2", "");
        check(trace.reserve(first, screen), "first duplicate-label control allowed");
        check(trace.reserve(second, screen), "second different control with same label allowed");
        check(trace.triedTap(screen, "n1") && trace.triedTap(screen, "n2"), "controls tracked separately");
        check(!trace.reserve(first, screen), "same control still blocked on unchanged screen");
        check(!trace.triedTap(screen, "n3"), "untouched control distinct");
    }

    private static void cosmeticLoopAndRecovery() {
        AgentTrace trace = new AgentTrace();
        AgentStep tap = new AgentStep("tap", "n1", "");
        int attempts = 0;
        for (int i = 0; i < 4; i++) {
            ScreenBinding cosmetic = screen("cosmetic-" + i, anchor("n1", "Open", 0, "button"));
            if (!trace.reserve(tap, cosmetic)) break;
            attempts++;
            trace.executed(tap, cosmetic, true);
            trace.observed(true);
        }
        check(attempts == 3, "repeat taps across changing digests are bounded");
        ScreenBinding blocked = screen("cosmetic-3", anchor("n1", "Open", 0, "button"));
        check(trace.triedTap(blocked, "n1"), "do not offer a tap once the repeat budget is spent");
        check(!trace.reserve(tap, blocked), "fourth cosmetic repeat blocked");
        for (int i = 0; i < 3; i++) trace.rejected("Repeated action blocked");
        check(trace.stalled(), "blocked repeat path reaches stall budget");
        int depthBefore = 0;
        ScreenBinding recovery = screen("cosmetic-3", anchor("n1", "Open", 0, "button"), anchor("n2", "Recover", 1, "button"));
        check(trace.reserve(new AgentStep("tap", "n2", ""), recovery), "different control recovers from loop");
        trace.executed(new AgentStep("tap", "n2", ""), recovery, true);
        trace.observed(true);
        check(!trace.stalled(), "successful recovery resets failure count");
        check(!trace.reserve(tap, screen("cosmetic-4", anchor("n1", "Open", 0, "button"))),
            "reused label still bounded after recovery");
        check(trace.canBack(), "back depth retained across recovery");
        trace.executed(new AgentStep("back", "", ""), recovery, true);
        trace.observed(true);
        check(trace.canBack(), "back depth decremented but still positive after four taps and one back");
    }

    private static void backDepthAndOtherActions() {
        AgentTrace trace = new AgentTrace();
        ScreenBinding screen = screen("b1", anchor("n1", "Open", 0, "button"));
        AgentStep back = new AgentStep("back", "", "");
        trace.executed(back, screen, true);
        trace.observed(true);
        check(!trace.canBack(), "back never goes below zero");
        trace.executed(new AgentStep("scroll", "", "down"), screen, true);
        trace.observed(true);
        AgentStep scroll = new AgentStep("scroll", "", "down");
        check(trace.reserve(scroll, screen), "scroll reserved once per screen");
        check(!trace.reserve(scroll, screen), "same scroll on unchanged screen blocked");
        trace.executed(scroll, screen, false);
        check(trace.reserve(scroll, screen), "failed scroll dispatch retry allowed");
        AgentStep wait = new AgentStep("wait", "", "");
        check(trace.reserve(wait, screen) && trace.reserve(wait, screen), "wait is always reservable");
        trace.clarified();
        check(!trace.stalled(), "clarification resets failures");
        check(trace.history().size() <= 15, "history bounded through interactions");
    }

    private static SpokenPair rejectedPair(ScreenBinding screen,String prior,long now){
        AgentTrace trace=new AgentTrace();
        AppGoal goal=AppGoal.route("Open Gallery and find Winter",true);
        ActionMenu menu=new ActionMenu(goal,screen,trace);
        trace.invalid("invalid",screen(prior));
        assert SpokenPair.recovery(goal,screen,trace,menu,now)==null;
        trace.invalid("invalid",screen);
        SpokenPair result=SpokenPair.recovery(goal,screen,trace,menu,now);
        trace.rejected("third");
        assert trace.stalled() && !trace.needsChoice(screen);
        return result;
    }

    public static void main(String[] args) {
        ScreenBinding pairScreen=screen("same",anchor("n1","Albums",0,"button"),anchor("n2","Photos",1,"button"));
        SpokenPair pair=rejectedPair(pairScreen,"same",10);
        assert pair!=null && pair.select("second")==pairScreen.anchor("n2");
        assert rejectedPair(pairScreen,"changed",10)==null;
        assert rejectedPair(pairScreen,"same",100)==null;
        assert rejectedPair(screen("same",anchor("n1","Albums",0,"button")),"same",10)==null;
        assert rejectedPair(screen("same",anchor("n1","Albums",0,"button"),anchor("n2","Albums",1,"button")),"same",10)==null;
        assert rejectedPair(screen("same",anchor("n1","Albums",0,"button"),anchor("n2","Delete",1,"button")),"same",10)==null;
        assert rejectedPair(screen("same",anchor("n1","Albums",0,"button"),anchor("n2","Photos",1,"button"),
            anchor("n3","Winter",2,"text")),"same",10)==null;

        AgentTrace retry=new AgentTrace();
        AppGoal goal=AppGoal.route("Open Gallery and find Winter",true);
        ScreenBinding old=screen("old",anchor("n1","Photos",0,"button"));
        assert new ActionMenu(goal,old,retry).recovery(retry).isEmpty();
        retry.rejected("private data n1");
        ScreenBinding fresh=screen("new",anchor("n1","Albums",0,"text"),
            anchor("n2","Portraits",1,"button"),anchor("n3","Delete",2,"button"));
        java.util.Map<String,Object> hint=new ActionMenu(goal,fresh,retry).recovery(retry);
        assert hint.get("tap").equals(Arrays.asList("n2"));
        assert !hint.containsKey("back") && !hint.toString().contains("private") && !hint.toString().contains("Portraits");
        retry.executed(new AgentStep("tap","n2",""),fresh,true);
        retry.observed(true);
        assert !retry.retrying();
        retry.rejected("failed");retry.rejected("failed");retry.rejected("failed");
        assert retry.stalled() && new ActionMenu(goal,fresh,retry).recovery(retry).isEmpty();
        waitAndBudget();
        failedDispatchRetry();
        duplicateLabels();
        abandonedIsWindowBound();
        cosmeticLoopAndRecovery();
        backDepthAndOtherActions();
        System.out.println("Navigation recovery, duplicate labels, failed retry and cosmetic-loop bounds passed");
    }
}
