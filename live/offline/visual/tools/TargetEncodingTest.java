package com.pocketharness.live;

import java.util.*;

public final class TargetEncodingTest {
    static ScreenFrame frame(int changed){
        List<ScreenFrame.Item> rows=new ArrayList<>();
        for(int i=0;i<32;i++)rows.add(new ScreenFrame.Item("n"+(i+1),"Library "+(i%5),
            "button","g"+(i+1),i,i==changed?"selected partial":""));
        return new ScreenFrame("turn","go",1L,"private.window",rows,100);
    }

    public static void main(String[] args) throws Exception {
        ScreenFrame before=frame(-1);
        long[] times=new long[100];
        for(int i=0;i<times.length;i++){
            int index=i%32;
            long start=System.nanoTime();
            ScreenFrame next=frame(index);
            String payload=next.providerItemsJson();
            times[i]=System.nanoTime()-start;
            assert !before.sameSemantics(next) && !before.digest.equals(next.digest);
            assert !payload.contains("private.window") && !payload.contains(next.digest);
            List<?> rows=(List<?>)VisualJson.parse(payload,16384,4);
            Map<?,?> target=(Map<?,?>)rows.get(index);
            assert target.get("id").equals("n"+(index+1));
            assert target.get("state").equals("selected partial");
        }
        try{new ScreenFrame.Item("n1","A","button","",0,"send");throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        Arrays.sort(times);
        System.out.println("100 synthetic 32-item frames, encode p50 "+times[49]/1000+" us p95 "+times[94]/1000+" us");
    }
}
