package com.pocketharness.live;

import java.util.*;
import java.nio.charset.StandardCharsets;
import static com.pocketharness.live.TaskHistory.Kind.*;
import static com.pocketharness.live.TaskHistory.Source.*;
import static com.pocketharness.live.TaskHistory.Status.*;

public final class TaskHistoryTest {
    public static void main(String[] args)throws Exception{
        for(int i=0;i<30;i++){
            TaskHistory h=new TaskHistory();
            String city="São Paulo "+i, date="2026-12-"+(i+1),amount="₹"+i+".00";
            String guest=i%2==0?"Alex":"Priya "+i;
            int count=12+i%5;
            for(int j=0;j<count;j++){
                h.add(OUTCOME,"step","result "+j,OBSERVATION,200);
                switch(j){
                    case 0: h.add(FACT,"location",city,USER,200);break;
                    case 1: h.add(FACT,"date",date,USER,200);break;
                    case 2: h.add(FACT,"amount",amount,USER,200);break;
                    case 3: h.add(FACT,"guest1","Alex",USER,200);break;
                    case 4: h.add(FACT,"guest2",guest,USER,200);break;
                    case 5: h.add(FACT,"rule","not outdoors",USER,200);break;
                    case 6: h.add(FACT,"time","after eight",USER,200);break;
                    case 7: h.add(DECISION,"choice","eight thirty",LOCAL,200);break;
                    case 8: h.add(FAILED,"alt","no seats",OBSERVATION,200);break;
                    case 9: h.add(QUESTION,"food","Which meal?",LOCAL,200);break;
                    case 10: h.add(QUESTION,"time","When?",LOCAL,200);break;
                    case 11: h.add(CORRECTION,"time","actually after nine",USER,200);break;
                }
            }
            TaskHistory.Result r=h.reduce(100);
            assert r.status==READY && r.json.getBytes(StandardCharsets.UTF_8).length<=4096;
            assert r.json.equals(h.reduce(100).json);
            Map<String,Object> facts=new HashMap<>();
            List<Object> outcomes=new ArrayList<>();
            for(Object item:(List<?>)VisualJson.parse(r.json,4096,5)){
                Map<?,?> row=(Map<?,?>)item;
                assert row.get("source")!=null && row.get("expires").toString().equals("200");
                if(row.get("kind").equals("OUTCOME"))outcomes.add(row.get("value"));
                else facts.put(row.get("key").toString(),row.get("value"));
            }
            assert outcomes.size()==4;
            for(int j=0;j<4;j++)assert outcomes.get(j).equals("result "+(count-4+j));
            assert city.equals(facts.get("location")) && date.equals(facts.get("date"));
            assert amount.equals(facts.get("amount")) && "not outdoors".equals(facts.get("rule"));
            assert "Alex".equals(facts.get("guest1")) && guest.equals(facts.get("guest2"));
            assert "no seats".equals(facts.get("alt")) && "Which meal?".equals(facts.get("food"));
            assert !facts.containsKey("choice") && "actually after nine".equals(facts.get("time"));
            assert !r.json.contains("eight") && !r.json.contains("When?");
            assert h.reduce(200).json.equals("[]");
        }
        TaskHistory h=new TaskHistory();
        h.add(FACT,"time","eight",USER,200);
        h.add(FACT,"time","nine",USER,100);
        assert h.reduce(100).json.equals("[]");
        h.add(FACT,"location","Paris",null,200);
        assert h.reduce(100).status==CLARIFY;
        h=new TaskHistory();
        h.add(FACT,"name",String.join("",Collections.nCopies(1400,"漢")),USER,200);
        assert h.reduce(100).status==OVERFLOW && h.reduce(100).json.equals("[]");
        // Measure the serialized envelope, including a multibyte value, in UTF-8 bytes.
        h=new TaskHistory();
        h.add(FACT,"note","x",USER,200);
        int overhead=h.reduce(100).json.getBytes(StandardCharsets.UTF_8).length-1;
        String note=String.join("",Collections.nCopies(4096-overhead-3,"x"))+"漢";
        for(int extra=0;extra<=1;extra++){
            h=new TaskHistory();
            h.add(FACT,"note",extra==0?note:note+"x",USER,200);
            TaskHistory.Result result=h.reduce(100);
            if(extra==0) assert result.status==READY && result.json.getBytes(StandardCharsets.UTF_8).length==4096;
            else assert result.status==OVERFLOW && result.json.equals("[]");
        }
        h=new TaskHistory();
        h.add(FACT,"time","eight",USER,200);
        h.add(CORRECTION,"time","nine",USER,100);
        h.add(DECISION,"slot","reserve nine",LOCAL,200);
        assert h.reduce(100).json.equals("[]");
        for(String value:Arrays.asList("password test","approved","target_id x","permission","OTP")){
            h=new TaskHistory();
            h.add(FACT,"name",value,USER,200);
            assert h.reduce(100).status==CLARIFY;
        }
        h=new TaskHistory();
        h.answer("location","Oxford",false,1);
        h.answer("location","London",false,2);
        h.answer("location","actually York",true,3);
        String revised=h.reduce(4).json;
        assert revised.contains("Oxford") && revised.contains("York") && !revised.contains("London");
        Clarifications c=new Clarifications();
        assert c.answer("Which city?", "Oxford");
        assert c.answer("What time?", "after eight");
        assert c.answer("Which time instead?", "actually after nine");
        assert c.contains("Oxford") && c.contains("nine") && !c.contains("eight");
        assert !c.available();
        h=new TaskHistory();
        h.add(FACT,"time","eight",USER,200);
        h.add(FACT,"time","nine",USER,200);
        assert h.reduce(100).status==CLARIFY;
        assert TaskHistory.slot("Which city?","Paris",1).equals("location");
        assert TaskHistory.slot("When?","actually after nine",2).equals("time");
    }
}
