package com.pocketharness.live;

import org.json.*;

/** The model can select existing marks and display prose. There is no action dispatch. */
final class DiagramAnswer {
    static JSONObject input(Sketch graph,SketchQuery selection,String question)throws JSONException{
        if(graph.labels.isEmpty() || !Hybrid.diagramAllowed(question) || Hybrid.sensitive(graph.labels.toString()))
            throw new SecurityException();
        JSONObject current=SketchCodec.encode(graph);
        JSONArray arrows=new JSONArray();
        for(int a=0;a<graph.labels.size();a++)for(int b=0;b<graph.labels.size();b++)if(graph.links[a][b])
            arrows.put(graph.labels.get(a)+" ("+a+") -> "+graph.labels.get(b)+" ("+b+")");
        current.put("arrows",arrows).put("focus",-1);
        JSONArray nodes=new JSONArray();
        if(selection!=null && selection.graph==graph){
            current.put("focus",selection.focus);
            for(int i=selection.boxes.nextSetBit(0);i>=0;i=selection.boxes.nextSetBit(i+1))nodes.put(i);
        }
        return new JSONObject().put("current",current).put("question",question).put("selected",nodes);
    }
    private static int index(JSONArray values,int position,int size)throws JSONException{
        Object value=values.get(position);
        if(!(value instanceof Integer) || (int)value<0 || (int)value>=size)throw new JSONException("index");
        return (int)value;
    }
    private static int endpoint(Sketch graph,JSONArray edge,int pos)throws JSONException{
        if(!(edge.get(pos) instanceof String))throw new JSONException("endpoint");
        String name=edge.getString(pos).trim();
        int found=-1;
        for(int i=0;i<graph.labels.size();i++){
            String label=graph.labels.get(i);
            if(name.equalsIgnoreCase(label) || name.equalsIgnoreCase(label+" ("+i+")")){
                if(found>=0)throw new JSONException("ambiguous endpoint");
                found=i;
            }
        }
        if(found<0)throw new JSONException("missing endpoint");
        return found;
    }
    static SketchQuery suggestion(Sketch graph,String question,String raw)throws JSONException{
        JSONTokener tokens=new JSONTokener(raw);
        JSONObject reply=new JSONObject(tokens);
        if(tokens.nextClean()!=0 || reply.length()!=3 || !reply.has("label") || !reply.has("edge") ||
            !(reply.get("reason") instanceof String))throw new JSONException("shape");
        String reason=reply.getString("reason").trim();
        if(reason.isEmpty() || reason.length()>160 || Hybrid.sensitive(reason) ||
            reason.matches("(?is).*(?:[\\p{Cc}\\p{Cf}]|://|www\\.|[<>{}]).*"))throw new JSONException("reason");
        if(reply.isNull("label") && reply.isNull("edge"))return SketchQuery.explanation(graph,graph.focus,reason);
        if(!(reply.get("label") instanceof String))throw new JSONException("label");
        String label=reply.getString("label").trim();
        if(!label.matches("[A-Za-z][A-Za-z0-9 -]{0,31}") || Hybrid.sensitive(label))throw new JSONException("name");
        String requested=SketchQuery.requestedName(question);
        if(!requested.isEmpty() && (label.equalsIgnoreCase(requested) ||
            label.toLowerCase(java.util.Locale.US).startsWith(requested.toLowerCase(java.util.Locale.US)+" ")))label=requested;
        JSONArray edge=reply.getJSONArray("edge");
        if(edge.length()!=2)throw new JSONException("edge");
        SketchEdit edit=SketchEdit.insertion(graph,endpoint(graph,edge,0),endpoint(graph,edge,1),label);
        if(edit==null)throw new JSONException("insertion");
        return SketchQuery.proposed(edit,reason);
    }
    static SketchQuery decode(Sketch graph,int focus,String raw)throws JSONException{
        JSONTokener tokens=new JSONTokener(raw);
        JSONObject reply=new JSONObject(tokens);
        if(tokens.nextClean()!=0 || reply.length()!=3 || !(reply.get("answer") instanceof String))
            throw new JSONException("shape");
        String text=reply.getString("answer").trim();
        if(text.isEmpty() || text.length()>180 || Hybrid.sensitive(text) ||
            text.matches("(?is).*(?:[\\p{Cc}\\p{Cf}]|://|www\\.|[<>{}]).*"))throw new JSONException("text");
        JSONArray nodes=reply.getJSONArray("nodes"),edges=reply.getJSONArray("edges");
        int size=graph.labels.size();
        if(nodes.length()>8 || edges.length()>10)throw new JSONException("size");
        SketchQuery result=SketchQuery.explanation(graph,focus,text);
        for(int i=0;i<nodes.length();i++){
            int n=index(nodes,i,size);
            if(result.boxes.get(n))throw new JSONException("duplicate");
            result.boxes.set(n);
            if(i==0)result.focus=n;
        }
        for(int i=0;i<edges.length();i++){
            JSONArray edge=edges.getJSONArray(i);
            int a=index(edge,0,size),b=index(edge,1,size);
            if(edge.length()!=2 || !graph.links[a][b] || !result.boxes.get(a) ||
                !result.boxes.get(b) || result.edges[a][b])throw new JSONException("edge");
            result.edges[a][b]=true;
        }
        return result;
    }
}
