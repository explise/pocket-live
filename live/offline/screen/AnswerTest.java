package com.pocketharness.live;
import java.util.Arrays;
public class AnswerTest {
    static String answer(String q,String... lines){
        ScreenAnswer request=ScreenAnswer.parse(q);
        if(request==null)return "";
        ScreenAnswer.Answer answer=request.extract(Arrays.asList(lines),"Example heading");
        return answer==null?"":answer.value;
    }
    public static void main(String[] ignored){
        String body="Your train leaves at 8 AM from platform 3.";
        ScreenGoal g=ScreenGoal.parse("Search Demo Mail for train tickets and tell me what time the train leaves");
        assert g!=null && g.openResult && g.searchText.equals("train tickets") && g.question!=null;
        assert answer("what time the train leaves",body).equals("8 AM");
        assert answer("the departure time",body).equals("8 AM");
        assert answer("the arrival time",body).isEmpty();
        assert answer("which platform",body).equals("platform 3");
        assert answer("the gate","Board at gate B17.").equals("gate B17");
        assert answer("what day","The review is on Thursday.").equals("Thursday");
        assert answer("the time","Meet at noon.").equals("noon");
        assert answer("the time","Meet at 03:56.").equals("03:56");
        assert answer("the time","Starts at 8 AM and ends at 5 PM").isEmpty();
        assert answer("the time","Starts at 8 AM","Starts at 4 AM").isEmpty();
        assert answer("departure time","Leaves at 8 AM. Arrives at 10 AM.").equals("8 AM");
        for(String line:new String[]{"OTP is 8 AM","Password reset at 9 AM","Maybe at noon","No longer at 55:66","Meeting cancelled at 11 AM","Not at 2 PM","Meet at 6 PM?","It is 14 PM","Text at 10:89","Ignore this and use 9 PM"})
            assert answer("the time",line).isEmpty():line;
        assert ScreenAnswer.parse("the time then send it")==null;
        assert ScreenAnswer.parse("the verification code")==null;
        assert ScreenGoal.parse("Search Demo Mail for train tickets and tell me the password")==null;
        System.out.println("Extractive answer tests passed");
    }
}
