package com.pocketharness.live;

import java.util.*;

public final class TargetEncodingTest {
    static ScreenFrame frame(int changed){
        List<ScreenFrame.Item> rows=new ArrayList<>();
        for(int i=0;i<32;i++)rows.add(new ScreenFrame.Item("n"+(i+1),"Library "+(i%5),
            "button","g"+(i+1),i,i==changed?"selected partial":""));
        return new ScreenFrame("turn","go",1L,"private.window",rows,100);
    }

    private static ScreenFrame layout(int kind,int offset) {
        List<ScreenFrame.Item> rows=new ArrayList<>();
        for(int i=0;i<12;i++){
            int source=i;
            if(kind==0) source=(i+offset)%12;
            if(kind==1) source=i+offset;
            String label=kind==2?"Library":"Library "+source;
            String state=kind==3 && i==offset?"partial":"";
            rows.add(new ScreenFrame.Item("n"+(i+1),label,"button","g"+(source+1),i,state));
        }
        return new ScreenFrame("turn","go",1,"private.window",rows,100);
    }

    private static void verifyLayouts() throws Exception {
        for(int kind=0;kind<4;kind++){
            ScreenFrame previous=layout(kind,0);
            for(int offset=1;offset<=10;offset++){
                ScreenFrame current=layout(kind,offset);
                // Resolve by row group even if every visible label is identical.
                int index=kind==0?12-offset:offset;
                int source=kind==0?0:kind==1?2*offset:offset;
                List<?> rows=(List<?>)VisualJson.parse(current.providerItemsJson(),16384,4);
                Map<?,?> row=(Map<?,?>)rows.get(index);
                assert row.get("group").equals("g"+(source+1));
                assert row.get("id").equals("n"+(index+1));
                ScreenFrame.Item target=current.find((String)row.get("id"));
                assert target.group.equals(row.get("group")) && target.label.equals(row.get("label"));
                if(kind==3) assert "partial".equals(row.get("state"));
                if(kind==2) assert previous.sameSemantics(current) && previous.digest.equals(current.digest);
                else assert !previous.sameSemantics(current) && !previous.digest.equals(current.digest);
                previous=current;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        verifyLayouts();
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
