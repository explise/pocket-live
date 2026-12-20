package com.pocketharness.live;

import java.io.*;
import java.nio.charset.StandardCharsets;

public final class ProviderStreamTest {
    static ByteArrayInputStream bytes(String s){return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));}
    static String event(String delta,String reason){
        return "data: {\"choices\":[{\"index\":0,\"delta\":{"+delta+"},\"finish_reason\":"+reason+"}]}\r\n\r\n";
    }
    static void reject(String s,int limit)throws Exception{
        try{
            ProviderStream.read(bytes(s),limit,()->{});
            throw new AssertionError("Invalid stream accepted");
        } catch(IOException | VisualJson.Error expected){}
    }
    public static void main(String[] args)throws Exception{
        if(args.length==1 && args[0].equals("--check-plan")){
            String text=ProviderStream.read(System.in,524288,()->{});
            Object plan=VisualJson.parse(text,16384,10);
            if(!(plan instanceof java.util.Map))throw new AssertionError();
            java.util.Map<?,?> fields=(java.util.Map<?,?>)plan;
            if(!"navigate".equals(fields.get("tool")) || !"Settings".equals(fields.get("app")) ||
                    !"Display".equals(fields.get("page")) || fields.size()!=3)throw new AssertionError("Unexpected plan");
            System.out.println("Verified streamed Settings navigation plan");
            return;
        }
        String first=event("\"role\":\"assistant\"","null")+event("\"content\":\"Hel\"","null");
        String last=event("\"content\":\"lo 🌍\"","\"stop\"");
        String end="data: [DONE]\n\n";
        String valid=": keep-alive\n\n"+first+last+end;
        if(!"Hello 🌍".equals(ProviderStream.read(bytes(valid),2048,()->{})))throw new AssertionError();
        reject(valid,32);
        reject(first+end,2048);
        reject(first+last,2048);
        reject(first+last+last+end,2048);
        reject(valid.replace("stop","length"),2048);
        reject(valid.replace("\"content\":\"Hel\"","\"tool_calls\":[]"),2048);
        reject(valid.replace("\"Hel\"","\"a\",\"content\":\"b\""),2048);
        reject("data: not-json\n\n"+valid,2048);
        reject(valid.replace("\"index\":0","\"index\":1"),2048);
        try{
            int[] calls={0};
            ProviderStream.read(bytes(valid),2048,()->{if(++calls[0]>3)throw new InterruptedIOException();});
            throw new AssertionError("Cancellation ignored");
        }catch(InterruptedIOException expected){}
        System.out.println("Provider stream assembly, cancellation and malformed response checks passed");
    }
}
