package com.pocketharness.live;

import java.util.LinkedHashMap;
import java.util.Map;

/** Decode one complete decision before local validation. No automatic format fallback. */
enum ModelTurn {
    STRICT, FUNCTION;

    Map<?,?> decode(String body) throws VisualJson.Error {
        if(this==STRICT)return object(VisualJson.parse(body,1024,4));
        Map<?,?> envelope=object(VisualJson.parse(body,4096,3));
        if(envelope.size()!=1)throw new VisualJson.Error("multiple decisions");
        Map<?,?> function=object(envelope.get("function"));
        Object name=function.get("name"),args=function.get("arguments");
        if(function.size()!=2 || !(name instanceof String) || !(args instanceof String))
            throw new VisualJson.Error("function");
        Map<?,?> fields=object(VisualJson.parse((String)args,1024,4));
        if(fields.containsKey("tool"))throw new VisualJson.Error("conflicting tool");
        Map<String,Object> action=new LinkedHashMap<>();
        action.put("tool",name);
        for(Map.Entry<?,?> entry:fields.entrySet())action.put((String)entry.getKey(),entry.getValue());
        // Apply the same total size and depth limits as a strict response.
        return STRICT.decode(VisualJson.write(action));
    }

    private static Map<?,?> object(Object value) throws VisualJson.Error {
        if(!(value instanceof Map))throw new VisualJson.Error("single object required");
        return (Map<?,?>)value;
    }
}
