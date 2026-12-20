package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import static com.pocketharness.live.ToolSchema.*;

/** Parses model output into proposals only. No device access or dispatch. */
final class Decoder {
    private final PhoneNet net;
    Decoder(PhoneNet net){this.net=net;}

    static final class Call {
        final String name;
        final Map<String,Object> args=new LinkedHashMap<>();
        Call(String name){this.name=name;}
        Call put(String k,Object v){if(v!=null)args.put(k,v);return this;}
        JSONObject json() throws JSONException{
            return new JSONObject().put("name",name).put("arguments",new JSONObject(args));
        }
    }

    static int best(float[] arr,int offset,int n){
        int i=0;
        for(int j=1;j<n;j++)if(arr[offset+j]>arr[offset+i])i=j;
        return i;
    }
    // The null slot uses [CLS]. All other spans must be ordered and inside the text.
    private static String span(String q,PhoneNet.Tokens t,float[] logits,int slot,boolean required){
        int n=t.ids.length,offset=2*slot*n;
        float score=required?Float.NEGATIVE_INFINITY:logits[offset]+logits[offset+n];
        int left=0,right=0,prefix=1;
        for(int i=1;i<n-1;i++){
            if(logits[offset+i]>logits[offset+prefix])prefix=i;
            float sum=logits[offset+prefix]+logits[offset+n+i];
            if(sum>score){
                left=prefix;right=i;score=sum;
            }
        }
        return left==0?null:q.substring(t.start[left],t.end[right]);
    }
    private static Call decodeOne(String q,PhoneNet.Tokens t,float[][] p,int index,int count){
        Call a=new Call(names[index]);
        List<String> must=Arrays.asList(required[index]);
        for(int i=0;i<cats.length;i++){
            Object[] row=cats[i];
            if(row[0].equals(a.name))a.put((String)row[1],row[2+best(p[2],6*i,row.length-2)]);
        }
        for(int i=0;i<slots.length;i++){
            if(!slots[i][0].equals(a.name))continue;
            String key=slots[i][1];
            String text=span(q,t,p[3],i,must.contains(key));
            if(text!=null)a.put(key,Values.convert(key,text));
        }
        if(!a.args.keySet().containsAll(must))return null;
        return Formats.apply(q,a,count);
    }

    private static final Pattern separator=Pattern.compile("(?:[,.!?;]\\s+|\\s+)(?:(?:and then|and also|and|then|also|after that|plus|&|followed by)\\s+)?",Pattern.CASE_INSENSITIVE);
    private static final class Cut {
        int start,end;
        float score;
        Cut(int a,int b,float v){start=a;end=b;score=v;}
    }
    private static List<String> divide(String q,PhoneNet.Tokens t,float[] logits,int count){
        List<Cut> cuts=new ArrayList<>();
        Matcher m=separator.matcher(q);
        while(m.find()){
            if(m.group().trim().isEmpty())continue;
            int next=-1,k=0;
            float sum=0;
            for(int j=1;j<t.ids.length-1;j++){
                if(t.start[j]>=m.start()&&t.end[j]<=m.end()){
                    sum+=logits[3*j+1]-logits[3*j];
                    next=j+1;k++;
                }
            }
            if(k==0||next>=t.ids.length-1)continue;
            float score=sum/k+0.5f*(logits[3*next+2]-logits[3*next]);
            cuts.add(new Cut(m.start(),m.end(),score));
        }
        if(cuts.size()<count-1)return Collections.emptyList();
        cuts.sort((a,b)->Float.compare(b.score,a.score));
        cuts=cuts.subList(0,count-1);
        cuts.sort(Comparator.comparingInt(a->a.start));
        List<String> pieces=new ArrayList<>();
        int start=0;
        for(Cut cut:cuts){
            pieces.add(q.substring(start,cut.start).trim());
            start=cut.end;
        }
        pieces.add(q.substring(start).trim());
        return pieces.contains("")?Collections.emptyList():pieces;
    }
    List<Call> parse(String q) throws Exception {
        if(q.length()>512)return Collections.emptyList();
        Matcher note=Pattern.compile("(?i)^(?:please )?(?:note down|write down|jot down|take a note|make a note|note:|note to self:?)[: ,]+(.+)$").matcher(q.trim());
        if(note.matches()&&Repair.containsMarker(note.group(1))&&!note.group(1).matches("(?i).*\\b(?:and then|then|also)\\b.*") &&
            !note.group(1).matches("(?i).*\\band (?:turn|call|start|set|open|play|show|search|text|remind|send)\\b.*"))
            return Collections.singletonList(new Call("take_note").put("content",note.group(1)));
        return parse(Repair.resolve(q),true);
    }
    private List<Call> parse(String q,boolean split) throws Exception {
        if(q.isEmpty()||q.length()>512||Formats.negative(q))return Collections.emptyList();
        PhoneNet.Tokens tokens;
        try{tokens=net.encode(q);}catch(IllegalArgumentException e){return Collections.emptyList();}
        if(tokens.ids.length>64)return Collections.emptyList();
        List<Call> repeated=Formats.repeated(q);
        if(repeated!=null)return repeated;
        float[][] p=net.infer(tokens.ids);
        int count=best(p[1],0,4);
        if(count==0&&p[0][names.length]<-2&&p[0][best(p[0],0,names.length)]>1)count=1;
        if(split)count=Gate.route(q,p,count);
        List<Call> calls=new ArrayList<>();
        if(count>1&&split){
            for(String part:divide(q,tokens,p[4],count)){
                List<Call> plan=parse(part,false);
                if(plan.size()!=1)break;
                calls.add(plan.get(0));
            }
            if(calls.size()==count)return Formats.scope(q,calls);
            calls.clear();
        }
        for(int j=0;j<count;j++){
            int index=best(p[0],0,names.length);
            p[0][index]=Float.NEGATIVE_INFINITY;
            Call call=decodeOne(q,tokens,p,index,count);
            if(call==null)return Collections.emptyList();
            calls.add(call);
        }
        return Formats.scope(q,calls);
    }
}
