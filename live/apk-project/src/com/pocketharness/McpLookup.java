package com.pocketharness.live;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** One public lookup. Only the user's reviewed argument enters tools/call. */
final class McpLookup implements ToolCatalog.Host {
    static final String VERSION="2025-06-18", LOCAL="public_lookup";
    static final int MAX_BYTES=65536;
    interface Guard {boolean current();}
    private final Guard guard;
    private final URL endpoint;
    private String session;
    private volatile boolean cancelled;
    private volatile HttpsURLConnection active;
    private final long until=System.nanoTime()+30000000000L;
    private Tool selected;
    static final class Tool {
        final String name,pin;
        final int min,max;
        Tool(String name,String pin,int min,int max){this.name=name;this.pin=pin;this.min=min;this.max=max;}
        ToolCatalog catalog(){
            ToolCatalog result=new ToolCatalog();
            result.register(ToolCatalog.tool(LOCAL,"Look up public text with the approved service.",
                new ToolCatalog.Arg[]{new ToolCatalog.Arg("query","string",true,min,max,0)},
                new String[]{"service"},ToolCatalog.Effect.READ,"user_reviewed",null,null,30000,
                "lookup_failed",true,ToolCatalog.SCOPE_LOOKUP));
            return result;
        }
    }
    McpLookup(String address,Guard guard)throws Exception{
        URI uri=new URI(address);
        if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null ||
            uri.getRawQuery()!=null || uri.getRawFragment()!=null || address.length()>512 ||
            !uri.toASCIIString().equals(address))throw new IOException();
        endpoint=uri.toURL();this.guard=guard;
    }
    private void check()throws IOException{
        if(cancelled || !guard.current() || Thread.currentThread().isInterrupted() ||
            System.nanoTime()>until)throw new InterruptedIOException();
    }
    void cancel(){
        cancelled=true;
        HttpsURLConnection pending=active;
        if(pending!=null)new Thread(pending::disconnect).start();
    }
    private static Map<?,?> map(Object x)throws IOException{
        if(!(x instanceof Map))throw new IOException();
        return (Map<?,?>)x;
    }
    private static int length(Object number,int fallback){
        return number==null?fallback:((BigDecimal)number).intValueExact();
    }
    static Tool parseTool(Object raw)throws IOException{
        Map<?,?> tool=map(raw),annotation=map(tool.get("annotations")),schema=map(tool.get("inputSchema"));
        if(!Boolean.TRUE.equals(annotation.get("readOnlyHint")) ||
            Boolean.TRUE.equals(annotation.get("destructiveHint")) ||
            !(tool.get("name") instanceof String) || !((String)tool.get("name")).matches("[a-zA-Z0-9_.-]{1,64}"))
            throw new IOException();
        Map<?,?> props=map(schema.get("properties")),query=map(props.get("query"));
        if(!"object".equals(schema.get("type")) || props.size()!=1 || !"string".equals(query.get("type")) ||
            !Collections.singletonList("query").equals(schema.get("required")) ||
            schema.containsKey("additionalProperties") && !Boolean.FALSE.equals(schema.get("additionalProperties")))
            throw new IOException();
        for(Object key:schema.keySet())if(!Arrays.asList("type","properties","required","additionalProperties","title","$schema","description").contains(key))throw new IOException();
        for(Object key:query.keySet())if(!Arrays.asList("type","title","description","minLength","maxLength").contains(key))throw new IOException();
        int min=Math.max(1,length(query.get("minLength"),1)),max=Math.min(512,length(query.get("maxLength"),512));
        String pin=VisualJson.write(Arrays.asList(tool.get("name"),schema,annotation,tool.get("outputSchema")));
        if(pin.length()>4096 || min>max)throw new IOException();
        return new Tool((String)tool.get("name"),pin,min,max);
    }
    List<Tool> discover()throws Exception{
        Map<?,?> init=rpc(1,"initialize","{\"protocolVersion\":\""+VERSION+"\",\"capabilities\":{},\"clientInfo\":{\"name\":\"Pocket Live\",\"version\":\"1\"}}");
        if(!VERSION.equals(init.get("protocolVersion")) || !(map(init.get("capabilities")).get("tools") instanceof Map))throw new IOException();
        rpc(0,"notifications/initialized","{}");
        Map<?,?> list=rpc(2,"tools/list","{}");
        List<Tool> available=new ArrayList<>();
        Set<String> names=new HashSet<>();
        for(Object raw:(List<?>)list.get("tools")){
            Object name=map(raw).get("name");
            if(!(name instanceof String) || !names.add((String)name))throw new IOException();
            try{available.add(parseTool(raw));}catch(IOException|RuntimeException invalid){}
        }
        return available;
    }
    String lookup(String pin,String query)throws Exception{
        selected=null;
        if(pin==null || pin.isEmpty() || !LookupApproval.validQuery(query))throw new IOException();
        for(Tool tool:discover())if(tool.pin.equals(pin))selected=tool;
        if(selected==null)throw new IOException();
        ToolResult result=selected.catalog().invoke(LOCAL,Collections.singletonMap("query",query),
            Collections.singleton("service"),this,true,"look up");
        check();
        if(!result.verified)throw new IOException();
        return (String)result.outcome;
    }
    public Object run(ToolCatalog.Call call)throws Exception{
        check();
        if(selected==null || !LOCAL.equals(call.tool.name) || call.args.size()!=1 || !LookupApproval.validQuery(call.str("query")))throw new IOException();
        Map<?,?> response=rpc(3,"tools/call","{\"name\":"+VisualJson.quote(selected.name)+",\"arguments\":"+VisualJson.write(call.args)+"}");
        if(response.containsKey("isError") && !Boolean.FALSE.equals(response.get("isError")))throw new IOException();
        List<?> content=(List<?>)response.get("content");
        if(content.size()!=1 || !"text".equals(map(content.get(0)).get("type")))throw new IOException();
        return map(content.get(0)).get("text");
    }
    public boolean verify(ToolCatalog.Call call,Object result)throws Exception{
        check();
        if(!(result instanceof String))return false;
        String text=(String)result;
        return !text.trim().isEmpty() && text.length()<=2000 && !text.matches("(?s).*[\\p{Cf}\\x00-\\x08].*");
    }
    private Map<?,?> rpc(int id,String method,String params)throws Exception{
        check();
        String body="{\"jsonrpc\":\"2.0\","+(id==0?"":"\"id\":"+id+",")+"\"method\":\""+method+"\",\"params\":"+params+"}";
        byte[] data=body.getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection c=(HttpsURLConnection)endpoint.openConnection();
        active=c;
        try{
            c.setUseCaches(false);c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(6500);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(data.length);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Accept","application/json, text/event-stream");
            c.setRequestProperty("Accept-Encoding","identity");
            if(id!=1)c.setRequestProperty("MCP-Protocol-Version",VERSION);
            if(session!=null)c.setRequestProperty("Mcp-Session-Id",session);
            check();
            try(OutputStream out=c.getOutputStream()){check();out.write(data);}
            int status=c.getResponseCode();
            if(id==0 && status==202)return null;
            if(status!=200 || id==0 || c.getContentLength()>MAX_BYTES)throw new IOException();
            if(id==1){
                session=c.getHeaderField("Mcp-Session-Id");
                if(session!=null && !session.matches("[!-~]{1,256}"))throw new IOException();
            }
            String type=String.valueOf(c.getContentType()).split(";")[0].trim();
            boolean events=type.equalsIgnoreCase("text/event-stream");
            if(!events && !type.equalsIgnoreCase("application/json"))throw new IOException();
            try(InputStream in=new BufferedInputStream(c.getInputStream())){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                StringBuilder event=new StringBuilder();
                for(int n=0;n<=MAX_BYTES;n++){
                    if((n&255)==0)check();
                    int b=in.read();
                    if(b<0 && !events)return response(bytes.toString("UTF-8"),id);
                    if(b<0 || n==MAX_BYTES)throw new IOException();
                    if(events && b=='\n'){
                        String line=bytes.toString("UTF-8").trim();bytes.reset();
                        if(line.isEmpty() && event.length()>0)return response(event.toString(),id);
                        if(line.startsWith("data:"))event.append(line.substring(5)).append('\n');
                    }else bytes.write(b);
                }
                throw new IOException();
            }
        }finally{c.disconnect();active=null;}
    }
    static Map<?,?> response(String body,int id)throws Exception{
        Map<?,?> data=map(VisualJson.parse(body,MAX_BYTES,18));
        if(!"2.0".equals(data.get("jsonrpc")) || !BigDecimal.valueOf(id).equals(data.get("id")) ||
            data.containsKey("error") || data.containsKey("method"))throw new IOException();
        return map(data.get("result"));
    }
}
