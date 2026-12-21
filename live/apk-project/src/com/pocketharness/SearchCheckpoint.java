package com.pocketharness.live;

import java.util.*;

/** No saved prompts or answers. Only a public category before the first dispatched effect. */
final class SearchCheckpoint {
    static final long TTL=600000;
    static String category(String topic){
        if(topic==null)return "";
        String value=topic.toLowerCase(Locale.ROOT).replaceFirst("^(?:find|search for|look for|locate) ","")
            .replaceFirst("^the ","");
        return value.matches("weather|forecast|news|sports|music|movies|books|restaurants|cafes|parks|museums|events|videos|hotels|flights|trains|directions")?value:"";
    }
    static Map<String,String> save(String topic,String pkg,String scope,long now){
        String value=category(topic);
        if(value.isEmpty() || pkg==null || pkg.isEmpty() || scope==null || scope.isEmpty() || now<=0)
            throw new IllegalArgumentException("Not a public search");
        Map<String,String> fields=new TreeMap<>();
        fields.put("category",value);
        fields.put("app",pkg);
        fields.put("scope",scope);
        fields.put("issued",Long.toString(now));
        return fields;
    }
    static String restore(Map<String,String> data,String pkg,String scope,long now){
        if(data==null || data.size()!=4 || pkg==null || scope==null || !pkg.equals(data.get("app"))
                || !scope.equals(data.get("scope")))return "";
        try{
            long issued=Long.parseLong(data.get("issued"));
            if(issued<=0 || now<issued || now-issued>=TTL)return "";
            return category(data.get("category"));
        }catch(NumberFormatException e){return "";}
    }
}
