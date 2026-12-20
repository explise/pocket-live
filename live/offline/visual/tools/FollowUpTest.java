package com.pocketharness.live;

import java.util.List;
import java.util.Map;

/** Conversational continuity, correction and boundary checks for RecentTurns. */
public final class FollowUpTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void bufferAndBoundaries() {
        RecentTurns turns = new RecentTurns();
        for (int i = 0; i < 5; i++) turns.add("chat", "q" + i, "a" + i, "", i * 1000L);
        List<Map<String, String>> recent = turns.read("chat", "", 5000);
        check(recent.size() == 3, "three-turn retention cap");
        check(recent.get(0).get("request").equals("q2"), "oldest retained first");
        check(recent.get(2).get("answer").equals("a4"), "newest retained last");

        RecentTurns edge = new RecentTurns();
        edge.add("chat", "question", "answer", "", 1000);
        check(edge.read("chat", "", 1000 + RecentTurns.TTL - 1).size() == 1, "just before TTL retained");
        check(edge.read("chat", "", 1000 + RecentTurns.TTL).isEmpty(), "at TTL boundary expired");

        RecentTurns rollback = new RecentTurns();
        rollback.add("chat", "question", "answer", "", 5000);
        check(rollback.read("chat", "", 4999).isEmpty(), "clock rollback fails closed");
        rollback.add("chat", "new", "answer", "", 4998);
        check(rollback.read("chat", "", 4997).isEmpty(), "rollback keeps history empty");
        check(rollback.read("chat", "", 5001).isEmpty(), "history stays empty after catching up");
        rollback.add("chat", "fresh", "reply", "", 5002);
        check(rollback.read("chat", "", 5003).size() == 1, "new turn works after clock recovers");

        RecentTurns providers = new RecentTurns();
        providers.add("go/1/windowA", "q", "a", "", 1000);
        check(providers.read("direct/1/windowA", "", 1001).isEmpty(), "provider switch isolated");
        check(providers.read("go/1/windowA", "", 1002).isEmpty(), "old provider history cleared on switch");
        providers.add("go/1/windowA", "q", "a", "", 1003);
        providers.add("go/1/windowB", "q", "a", "", 1004);
        check(providers.read("go/1/windowB", "", 1005).size() == 1, "different app scope has own history");
        check(providers.read("go/1/windowA", "", 1006).isEmpty(), "window switch clears previous app context");

        RecentTurns digests = new RecentTurns();
        digests.add("chat", "Which option?", "Green", "screenA", 2000);
        check(digests.visual("chat", 2001), "visual digest recorded");
        check(digests.read("chat", "screenA", 2002).size() == 1, "matching digest keeps screen turn");
        check(digests.read("chat", "screenB", 2003).isEmpty(), "different digest excludes screen turn");
        check(digests.read("chat", "", 2004).isEmpty(), "non-visual read excludes visual turn");
        digests.add("chat", "Cloud question", "Cloud answer", "", 2005);
        check(digests.read("chat", "screenB", 2006).size() == 1, "cloud chat survives screen mismatch");
        check(digests.read("chat", "screenB", 2006).get(0).get("answer").equals("Cloud answer"), "cloud turn content");

        RecentTurns app = new RecentTurns();
        app.add("A", "first question", "reply", "", 10);
        app.add("A", "screen question", "visible text", "digest", 20);
        app.transfer("A", "B", 30);
        List<Map<String, String>> moved = app.read("B", "digest", 40);
        check(moved.size() == 1 && moved.get(0).get("answer").equals("reply"), "handoff carries only cloud chat");
        check(!app.visual("B", 41), "screen-derived turn not carried across app handoff");
        app.transfer("B", "", 42);
        check(app.read("B", "", 43).isEmpty(), "empty destination clears history");

        RecentTurns reset = new RecentTurns();
        reset.add("chat", "q", "a", "", 100);
        check(RecentTurns.clearCommand("Clear conversation."), "clear command recognized");
        check(RecentTurns.clearCommand("forget this conversation"), "forget phrase recognized");
        check(RecentTurns.clearCommand("new chat"), "new chat recognized");
        check(!RecentTurns.clearCommand("Clear the draft"), "unrelated clear not reset");
        reset.clear();
        check(reset.read("chat", "", 101).isEmpty(), "clear erases turns");
    }

    private static void typedSpokenCorrections() {
        RecentTurns turns = new RecentTurns();
        turns.add("chat", "Name a planet", "Saturn", "", 1000);
        check(RecentTurns.correction("No, I meant Mars"), "typed-like correction recognized");
        check(RecentTurns.followUp("No, I meant Mars"), "correction is follow-up");
        turns.add("chat", "No, I meant Mars", "Mars", "", 2000);
        check(RecentTurns.correction("Actually the other one"), "actually the other one is a correction");
        check(RecentTurns.followUp("Actually the other one"), "actually the other one is follow-up");
        check(RecentTurns.correction("No, the second image"), "no the second image is correction");
        check(RecentTurns.followUp("No, the second image"), "no the second image is follow-up");
        check(!RecentTurns.correction("What about that one?"), "what about question is follow-up, not correction");
        check(RecentTurns.followUp("What about that one?"), "what about that one is follow-up");
        check(RecentTurns.followUp("What about that one?") && turns.read("chat", "", 3000).size() == 2,
            "corrections keep conversation continuity");
        check(RecentTurns.followUp("the second one"), "ordinal choice is follow-up");
        check(RecentTurns.followUp("second image"), "short image reference is follow-up");
    }

    private static void independentCommands() {
        for (String command : new String[]{"Open Camera", "Open Clock and tap Timer", "Play jazz", "Set an alarm for 7 AM",
                "Search for coffee", "Clear conversation.", "Translate this message", "New chat", "What is my battery level?"}) {
            check(!RecentTurns.correction(command), "independent command is not a correction: " + command);
            check(!RecentTurns.followUp(command), "independent command is not a follow-up: " + command);
        }
        for (String command : new String[]{"Actually open Camera", "No, open Settings", "Wait, play music",
                "Actually set a timer for 5 minutes", "Sorry, search for jazz"}) {
            check(!RecentTurns.correction(command), "prefixed independent command is not correction: " + command);
            check(!RecentTurns.followUp(command), "prefixed independent command is not follow-up: " + command);
        }
        check(!RecentTurns.correction("No, stop listening"), "stop is not a correction");
        check(!RecentTurns.followUp("No, stop listening"), "stop is not a follow-up");
        check(!RecentTurns.correction("Actually my OTP is 112233"), "private code is not correction");
        check(!RecentTurns.followUp("Actually my OTP is 112233"), "private code is not follow-up");
    }

    private static void pictureReferences() {
        check(RecentTurns.pictureReference("No, the second one").equals("tap the second picture"), "second one baseline");
        check(RecentTurns.pictureReference("No, the second image").equals("tap the second picture"), "second image");
        check(RecentTurns.pictureReference("Actually the 2nd photo").equals("tap the 2nd picture"), "digit ordinal photo");
        check(RecentTurns.pictureReference("no, actually the third one.").equals("tap the third picture"), "stacked correction");
        check(RecentTurns.pictureReference("Please tap the last picture").equals("tap the last picture"), "please tap last");
        check(RecentTurns.pictureReference("choose the first thumbnail").equals("tap the first picture"), "choose thumbnail");
        check(RecentTurns.pictureReference("do not tap the second one").isEmpty(), "negative picture reference rejected");
        check(RecentTurns.pictureReference("that one").isEmpty(), "ambiguous that one not resolved");
        check(RecentTurns.pictureReference("the other one").isEmpty(), "other one needs prior selection");
        check(RecentTurns.pictureReference("no, email me at a@example.test").isEmpty(), "private reference rejected");
        check(RecentTurns.pictureReference("").isEmpty(), "empty reference");
        check(RecentTurns.pictureReference(null).isEmpty(), "null reference");
    }

    private static void privateExclusions() {
        RecentTurns turns = new RecentTurns();
        turns.add("chat", "Hello", "Hi", "", 1000);
        check(turns.read("chat", "", 1001).size() == 1, "ordinary turn stored");
        turns.add("chat", "Contact me", "name@example.com", "", 1002);
        check(turns.read("chat", "", 1003).isEmpty(), "private answer clears history");
        turns.add("chat", "My OTP is 123456", "Okay", "", 1004);
        check(turns.read("chat", "", 1005).isEmpty(), "private request clears history");
        turns.add("chat", "Visit https://example.test", "Okay", "", 1006);
        check(turns.read("chat", "", 1007).isEmpty(), "URL clears history");
        turns.add("chat", "Hello", "Hi", "", 1008);
        turns.clear();
        check(turns.read("chat", "", 1009).isEmpty(), "explicit clear removes private restart");
    }

    public static void main(String[] args) {
        bufferAndBoundaries();
        typedSpokenCorrections();
        independentCommands();
        pictureReferences();
        privateExclusions();
        System.out.println("Follow-up routing, corrections, boundaries, rollback and exclusions passed");
    }
}
