package com.pocketharness.live;
import java.util.*;
public class TimeConditionTest {
    static TimeCondition.Outcome run(String op,String time){
        TimeCondition c=TimeCondition.parse("If the pickup time is "+op+", draft a text saying I’ll be late.");
        return c.evaluate(VisibleValue.find(c.query,Arrays.asList("Pickup • "+time)));
    }
    public static void main(String[] args){
        String t="Today • Time 6:30 PM";
        assert run("after six this evening",t)==TimeCondition.Outcome.MATCH;
        assert run("before 6 pm",t)==TimeCondition.Outcome.NO;
        assert run("before 6:30 pm",t)==TimeCondition.Outcome.NO;
        assert run("after 6:30 pm",t)==TimeCondition.Outcome.NO;
        assert run("before 19:00",t)==TimeCondition.Outcome.MATCH;
        for(String s:new String[]{"Time 6:30 PM","Today Time 7:00","Today Time 19:00 • 21:00","Today Time 7:00 PM UTC"})
            assert run("after 6 pm",s)==TimeCondition.Outcome.UNKNOWN;
        assert run("after six",t)==TimeCondition.Outcome.UNKNOWN;
        assert run("after 6 pm","Today Time 5:55 PM")==TimeCondition.Outcome.NO;
    }
}
