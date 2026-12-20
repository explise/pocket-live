package com.pocketharness.live;

import org.json.*;
import java.util.*;

final class SketchCodec {
    static JSONObject encode(Sketch g)throws JSONException{
        JSONArray edges=new JSONArray();
        for(int i=0;i<g.labels.size();i++)for(int j=0;j<g.labels.size();j++)
            if(g.links[i][j])edges.put(new JSONArray().put(i).put(j));
        return new JSONObject().put("nodes",new JSONArray(g.labels)).put("edges",edges).put("focus",g.focus);
    }
    static Sketch read(JSONObject obj)throws JSONException{
        JSONArray labels=obj.getJSONArray("nodes"),edges=obj.getJSONArray("edges");
        int n=labels.length();
        if(n>Sketch.MAX || edges.length()>40)throw new JSONException("size");
        Sketch g=new Sketch();
        Set<String> unique=new HashSet<>();
        for(int i=0;i<n;i++){
            Object label=labels.get(i);
            if(!(label instanceof String))throw new JSONException("label");
            String name=((String)label).trim();
            if(name.isEmpty() || name.length()>38 || name.matches("(?s).*[\\p{Cc}\\p{Cf}].*") ||
                !unique.add(name.toLowerCase(Locale.US)))throw new JSONException("name");
            g.labels.add(name);
        }
        for(int i=0;i<edges.length();i++){
            JSONArray edge=edges.getJSONArray(i);
            if(edge.length()!=2 || !(edge.get(0) instanceof Integer) || !(edge.get(1) instanceof Integer))throw new JSONException("edge");
            int a=edge.getInt(0),b=edge.getInt(1);
            if(a<0 || b<0 || a>=n || b>=n || a==b)throw new JSONException("index");
            g.links[a][b]=true;
        }
        int focus=obj.optInt("focus",n-1);
        g.focus=focus<0 || focus>=n?n-1:focus;
        return g;
    }
}
