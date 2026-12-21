package com.pocketharness.live;
import java.util.*;
public class McpLookupTest {
    public static final String TOOL="{\"name\":\"hours\",\"annotations\":{\"readOnlyHint\":true},\"inputSchema\":{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\",\"maxLength\":80}},\"required\":[\"query\"]}}";
    public static void main(String[] args)throws Exception{
        McpLookup.Tool tool=McpLookup.parseTool(VisualJson.parse(TOOL,4096,8));
        assert tool.max==80 && tool.catalog().all().size()==1;
        for(String raw:new String[]{TOOL.replace("true","false"),TOOL.replace("query","url"),TOOL.replace("string","number")})
            try{McpLookup.parseTool(VisualJson.parse(raw,4096,8));throw new AssertionError();}catch(java.io.IOException ok){}
        assert !tool.pin.equals(McpLookup.parseTool(VisualJson.parse(TOOL.replace("80","50"),4096,8)).pin);
        for(String address:new String[]{"http://example.org","https://user@example.org","https://example.org/?key=1"})
            try{new McpLookup(address,()->true);throw new AssertionError();}catch(java.io.IOException ok){}
        McpLookup client=new McpLookup("https://example.org/mcp",()->true);
        Map<String,Object> extra=new HashMap<>();extra.put("query","hours");extra.put("url","x");
        for(String name:new String[]{"public_lookup","wrong"})
            assert tool.catalog().invoke(name,extra,Collections.singleton("service"),client,true).status==ToolResult.Status.INVALID;
        try{McpLookup.response("{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{}}",1);throw new AssertionError();}catch(java.io.IOException ok){}
        McpLookup guarded=new McpLookup("https://example.invalid/mcp",()->{
            throw new AssertionError("invalid query reached discovery");
        });
        for(String bad:new String[]{null,""," ","a@b","file://x","https://x","two\nlines","two\u2028lines"}){
            try{guarded.lookup(tool.pin,bad);throw new AssertionError("accepted invalid query");}
            catch(java.io.IOException expected){}
        }
        client.cancel();
        try{client.discover();throw new AssertionError();}catch(java.io.InterruptedIOException ok){}
    }
}
