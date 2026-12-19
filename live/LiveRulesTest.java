package com.pocketharness.live;
public final class LiveRulesTest {
    public static void main(String[] args) {
        assert LiveRules.local("Open Clock").equals("open clock");
        assert LiveRules.local("scroll down").equals("swipe up");
        assert LiveRules.local("open clock and set a timer").isEmpty();
        assert LiveRules.local("Go back").equals("back");
        assert LiveRules.allowed("click #2",2);
        assert LiveRules.allowed("type hello",0);
        assert LiveRules.allowed("open Clock",0);
        for (String bad:new String[]{"click #0","click #01","click #100","click #","open","open ","open x!","type","type ","click #3","click #-1","open x\nback","type a\nb","call 555","tap 22 34","press enter","swipe left",""}) {
            assert !LiveRules.allowed(bad,2):bad;
        }
        assert LiveRules.local("Please launch Clock.").equals("open clock");
        assert LiveRules.local("Go home!").equals("home");
        assert !LiveRules.finalSpeech(null);
        assert !LiveRules.finalSpeech("   ");
        assert LiveRules.finalSpeech("Go home");
        for (String nav:new String[]{"back","home","swipe up","swipe down"})
            assert LiveRules.allowed(nav,0);
        assert LiveRules.requestedLabel("Select Ocean").equals("Ocean");
        assert LiveRules.requestedLabel("Choose the Forest theme.").equals("Forest");
        assert LiveRules.requestedLabel("Tap on Clock please!").equals("Clock");
        assert LiveRules.requestedLabel("Press the Save button").equals("Save");
        assert LiveRules.requestedLabel("Please tap on Forest").equals("Forest");
        assert LiveRules.requestedLabel("What is Ocean?").isEmpty();
        assert LiveRules.listControls("What can I tap here?");
        assert LiveRules.listControls("List options");
        assert !LiveRules.listControls("List options and click first");
        assert LiveRules.endTalk("Stop listening.");
        assert !LiveRules.endTalk("Stop the timer");
        assert LiveRules.pointLabel("Where is Ocean?").equals("Ocean");
        assert LiveRules.pointLabel("Show me where Forest is").equals("Forest");
        assert LiveRules.pointLabel("  Where is  Ocean ?  ").equals("Ocean");
        for (String command:new String[]{"Open Clock","What is Ocean?","Show me Ocean","Where is ?","Show me where is","","   "})
            assert LiveRules.pointLabel(command).isEmpty():command;
        assert LiveRules.local("open it").isEmpty();
        assert LiveRules.referent(LiveRules.requestedLabel("tap it"));
        LiveContext context=new LiveContext();
        context.enter("app / 1",1);
        context.remember("What is selected?","Ocean",2);
        context.focus("Ocean",10,20,100,200,2);
        context.enter("app / 1",500);
        assert context.matches("Ocean",10,20,100,200);
        assert !context.matches("Ocean",10,21,100,200);
        assert !context.matches("Forest",10,20,100,200);
        assert context.previous().contains("Ocean");
        context.tapped("Ocean",510);
        assert context.recall("What did I just tap?").endsWith("Ocean");
        assert context.recall("What did I just ask?").equals("What is selected?");
        assert context.recall("Repeat your last answer").equals("Ocean");
        assert context.recall("What did I ask you to do next?")==null;
        context.enter("app / 2",600);
        assert !context.recall("What did I just tap?").contains("Ocean");
        assert context.previous().isEmpty() && !context.matches("Ocean",10,20,100,200);
        context.remember("Question","Answer",700);
        context.enter("app / 2",90700);
        assert context.previous().isEmpty();
        assert !LiveRules.manual("Ocean");
        assert !LiveRules.manual("Payment history");
        for (String label:new String[]{"Send message","PAY NOW","Delete","Allow while using"})
            assert LiveRules.manual(label);
        assert LiveRules.systemPrompt("com.android.permissioncontroller / 13");
        assert !LiveRules.systemPrompt("com.pocketharness.screenfixture / 22");
        LiveRules session=new LiveRules();
        int first=session.reset();
        assert session.current(first);
        int replacement=session.reset();
        assert !session.current(first);
        session.reset();
        assert !session.current(replacement);
        System.out.println("LiveRules tests passed");
    }
}
