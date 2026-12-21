package com.pocketharness.live;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Drain SSE incrementally. Partial JSON must never reach a tool or a user. */
final class ProviderStream {
    interface Guard { void check() throws Exception; }
    private ProviderStream() {}
    private static IOException invalid(){return new IOException("Incomplete or invalid provider stream");}
    private static Map<?,?> object(Object value) throws IOException {
        if(!(value instanceof Map)) throw invalid();
        return (Map<?,?>)value;
    }

    static String read(InputStream raw,int limit,Guard guard) throws Exception {
        return read(raw,limit,guard,TurnTiming.OFF);
    }

    static String read(InputStream raw,int limit,Guard guard,TurnTiming timing) throws Exception {
        StringBuilder text=new StringBuilder();
        boolean stopped=false;
        long start=System.nanoTime();
        try(InputStream in=new BufferedInputStream(raw)){
            ByteArrayOutputStream line=new ByteArrayOutputStream();
            for(int n=0;n<limit;n++){
                if(line.size()==0 || (n&4095)==0){
                    guard.check();
                    if(System.nanoTime()-start>18_000_000_000L)throw new java.net.SocketTimeoutException();
                }
                int b=in.read();
                if(b<0)throw invalid();
                if(b!='\n'){
                    if(line.size()>=65536)throw invalid();
                    line.write(b);
                    continue;
                }
                String event=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(line.toByteArray())).toString();
                line.reset();
                if(event.endsWith("\r"))event=event.substring(0,event.length()-1);
                if(event.isEmpty() || event.startsWith(":"))continue;
                if(!event.startsWith("data:"))throw invalid();
                String data=event.substring(5).trim();
                if("[DONE]".equals(data)){
                    guard.check();
                    if(!stopped || text.length()==0)throw invalid();
                    return text.toString();
                }
                Map<?,?> root=object(VisualJson.parse(data,65536,12));
                if(root.containsKey("error") || !(root.get("choices") instanceof List))throw invalid();
                List<?> choices=(List<?>)root.get("choices");
                if(root.get("usage") instanceof Map)timing.usage((Map<?,?>)root.get("usage"));
                if(choices.isEmpty() && root.get("usage") instanceof Map)continue;
                if(stopped || choices.size()!=1)throw invalid();
                Map<?,?> choice=object(choices.get(0));
                if(choice.containsKey("index") && !"0".equals(String.valueOf(choice.get("index"))))throw invalid();
                Map<?,?> delta=object(choice.get("delta"));
                if(delta.get("tool_calls")!=null || delta.get("function_call")!=null || delta.get("refusal")!=null)throw invalid();
                Object content=delta.get("content");
                if(content!=null){
                    if(!(content instanceof String) || text.length()+((String)content).length()>16384)throw invalid();
                    if(text.length()==0 && !((String)content).isEmpty())timing.mark(TurnTiming.Phase.FIRST_TOKEN);
                    text.append(content);
                }
                Object finish=choice.get("finish_reason");
                if(finish!=null){
                    if(!"stop".equals(finish))throw invalid();
                    stopped=true;
                }
            }
            throw invalid();
        }
    }
}
