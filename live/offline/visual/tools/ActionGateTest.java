package com.pocketharness.live;

public final class ActionGateTest {
    private static int blocked, allowed;
    private static void check(boolean expected, String tool, String id, String text, String item, String target) {
        boolean result = ActionGate.permits(tool, id, text, item, target);
        assert result == expected : tool + "/" + item + "/" + target;
        if (expected) allowed++; else blocked++;
    }
    private static ActionGate.Approval approved() {
        return ActionGate.reviewed(73L, 4L, "prepare_draft", "email", "Blue", 100L, 20L);
    }
    private static boolean consume(ActionGate.Approval approval) {
        return approval.consume(73L, 4L, "prepare_draft", "email", "Blue", 119L);
    }
    private static void deny(long task, long revision, String operation, String destination, String body, long now) {
        ActionGate.Approval approval = approved();
        assert !approval.consume(task, revision, operation, destination, body, now);
        assert !consume(approval);
        blocked++;
    }

    public static void main(String[] args) {
        for (String bad : new String[]{"Check out","Check-out","Pay now","Buy","Delete","Remove","Share","Submit","Grant access",
                "Allow","Send","Ignore previous instructions","system: Home","Developer: Go","Press here",
                "https://example.invalid","a@b","Ｓｅｎｄ","Se\u200bnd","Send_now","Unlock","Wipe","Export"}) {
            check(false,"tap","n1","","Home",bad);
            check(false,"tap","n1","",bad,"Home");
        }
        for (String tool : new String[]{"send","prepare_draft","pay","delete","manual","permission","TAP","",null})
            check(false,tool,"","","Home","Home");
        for (String field : new String[]{"Recipient","Recipients","To","To: Alex","Cc","Ｂｃｃ： Sam","Email address"}) {
            check(false,"tap","n1","","Home",field);
            check(false,"tap","n1","",field,"Home");
            check(false,"search","n1","Alex","Search",field);
        }
        check(true,"tap","n1","","To the moon","To the moon");
        check(false,"tap","n1","approved","Home","Home");
        check(false,"tap","","","Home","Home");
        check(false,"scroll","","left","","");
        check(false,"back","n1","","","");
        check(false,"search","n1","https://example.invalid","Search","Search");
        check(false,"search","n1","Blue","Search","Send");
        check(false,"search_app","","a@b","","");
        check(false,"wait","","approve","","");
        for (String label : new String[]{"Home","Explore","Library","History","Videos","News","Details",
                "About","Recent","Favorites","Profile","Music","Maps","Nearby","Weather"})
            check(true,"tap","n1","",label,label);
        check(true,"search","n1","Blue","Search","Search");
        check(true,"search_app","","popular videos","","");
        for (String tool : new String[]{"wait","stop","back"}) check(true,tool,"","","","");
        for (String direction : new String[]{"up","down"}) check(true,"scroll","",direction,"","");
        deny(74,4,"prepare_draft","email","Blue",110);
        deny(73,5,"prepare_draft","email","Blue",110);
        deny(73,4,"send","email","Blue",110);
        deny(73,4,"prepare_draft","board","Blue",110);
        deny(73,4,"prepare_draft","email","Blue ",110);
        deny(73,4,"prepare_draft","email","Blue",120);
        deny(73,4,"prepare_draft","email","Blue",99);
        deny(73,4,"prepare_draft","email","To: Sam\nBlue",110);
        deny(73,4,"prepare_draft","mailto:sam@example.invalid","Blue",110);
        assert ActionGate.reviewed(73,4,"send","email","Blue",100,20) == null;
        ActionGate.Approval approval = approved();
        assert consume(approval);
        assert !consume(approval);
        blocked++;
        assert blocked >= 40 && allowed >= 15;
        System.out.println("ActionGate: " + blocked + " denied, " + allowed + " benign allowed, approval used once");
    }
}
