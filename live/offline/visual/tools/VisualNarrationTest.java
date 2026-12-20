package com.pocketharness.live;

import java.util.Arrays;

/** Pure Java narration checks use the same validator and numeric rows as the panel. */
public final class VisualNarrationTest {
    private static String compare(String a,String b,String basis) {
        ScreenFrame frame=new ScreenFrame("turn","go",1L,"shop / 1",Arrays.asList(
            new ScreenFrame.Item("n1",a,"row","",0),new ScreenFrame.Item("n2",b,"row","",1)),1000L);
        String raw="{\"tool\":\"visual\",\"version\":1,\"parts\":["
            +"{\"type\":\"card\",\"title\":\"Results\",\"body\":\"On screen.\"},"
            +"{\"type\":\"compare\",\"basis\":\""+basis+"\",\"ids\":[\"n1\",\"n2\"]}]}";
        VisualPlanner.Outcome result=VisualPlanner.validate(raw,frame);
        assert result.ok():raw;
        return VisualNarration.line(result.plan,result.plan.summary);
    }
    public static void main(String[] args){
        String unit=compare("Pine · 750 ml · $3.00","Cedar · 1 L · $3.50","per_litre");
        assert unit.startsWith("Cedar costs the least at $3.50 per litre.") : unit;
        assert unit.contains("50 cents per litre less than Pine") && !unit.contains("Results") : unit;
        String tie=compare("Oat · 2 x 500 ml · ₹90","Soy · 1 L · ₹90","per_litre");
        assert tie.contains("tie at 90 rupees per litre") && !tie.contains("less than") : tie;
        String time=compare("Blue · 55 min","Red · 1 h 30 min","duration");
        assert time.contains("1 hour 30 minutes") && time.contains("35 minutes longer than Blue") : time;
        VisualPlan choices=VisualPlan.builder().add(new VisualPlan.Question(Arrays.asList(
            new VisualPlan.Choice("n1","Coastal"),new VisualPlan.Choice("n2","Express")))).build();
        String ask=VisualNarration.line(choices,choices.summary);
        assert ask.equals("Which one? 1, Coastal. 2, Express. Say the number.") : ask;
        assert VisualNarration.line(choices,"Offline mode.").equals("Offline mode.");
        assert VisualNarration.line(null,null).isEmpty();
        assert VisualNarration.line(null,new String(new char[500]).replace((char)0,'a')).length()<340;
        System.out.println("Visual narration comparisons, choices, fallback and length checks passed");
    }
}
