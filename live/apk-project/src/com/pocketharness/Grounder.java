package com.pocketharness.live;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Local ranking of visible labels. A score never grants authority to click. */
final class Grounder {
    private static final Pattern SEP=Pattern.compile("[^a-z0-9]+");
    private static final Set<String> STOP=new HashSet<>(Arrays.asList(
        "the","a","an","of","to","in","at","on","and","is","for","my","i","me","want","can",
        "you","please","tap","press","click","select","choose","go","open","show","find","button","app","then"));
    static final class Row {
        final String title,detail,role;
        final int l,t,r,b;
        Row(String title,String detail,String role,int l,int t,int r,int b){
            this.title=title;this.detail=detail;this.role=role;
            this.l=l;this.t=t;this.r=r;this.b=b;
        }
    }
    private static String clean(String s){
        return SEP.matcher(s.toLowerCase(Locale.ROOT)).replaceAll(" ").trim().replace("wi fi","wifi");
    }
    private static Set<String> words(String text){
        Set<String> bag=new HashSet<>();
        for(String s:text.split(" ")){
            if(s.isEmpty() || STOP.contains(s))continue;
            if(s.length()>4 && s.endsWith("s") && !s.endsWith("ss"))s=s.substring(0,s.length()-1);
            bag.add(s);
        }
        return bag;
    }
    private static float div(int a,int b){return (float)a/Math.max(b,1);}
    private static int hits(Set<String> q,Set<String> bag){
        int n=0;for(String w:bag)if(q.contains(w))n++;return n;
    }
    static float[][] features(String query,String previous,List<Row> rows){
        String text=clean(query),last=clean(previous);
        Set<String> q=words(text),history=words(last);
        int width=1,height=1;
        Map<String,Integer> counts=new HashMap<>();
        List<Set<String>> labels=new ArrayList<>();
        for(Row r:rows){
            width=Math.max(width,r.r);height=Math.max(height,r.b);
            Set<String> label=words(clean(r.title));labels.add(label);
            for(String token:label)counts.put(token,counts.getOrDefault(token,0)+1);
        }
        float[][] all=new float[rows.size()][];
        for(int i=0;i<rows.size();i++){
            Row r=rows.get(i);
            String title=clean(r.title),detail=clean(r.detail);
            Set<String> a=labels.get(i),b=words(detail);
            int k=hits(q,a),extra=hits(q,b),prefix=0,position=-1;
            float weight=0;
            for(String w:a){
                if(q.contains(w)){
                    weight+=1f/counts.get(w);
                    position=Math.max(position,text.lastIndexOf(w));
                }else if(w.length()>=4)for(String p:q){
                    if(p.length()>=4 && (p.startsWith(w)||w.startsWith(p))){prefix++;break;}
                }
            }
            String role=r.role.toLowerCase(Locale.ROOT);
            all[i]=new float[]{
                text.equals(title)?1:0,!title.isEmpty() && (" "+text+" ").contains(" "+title+" ")?1:0,
                k,div(k,q.size()),div(k,a.size()),div(k,a.size()+q.size()-k),weight,prefix,
                extra,div(extra,b.size()),div(extra,q.size()),div(position,text.length()),
                title.length(),a.size(),detail.length(),q.size(),rows.size(),
                role.contains("button")?1:0,role.contains("image")?1:0,role.contains("layout")?1:0,
                div(r.l+r.r,2*width),div(r.t+r.b,2*height),div(r.r-r.l,width),div(r.b-r.t,height),
                div(i,rows.size()),last.isEmpty()?0:1,(!last.isEmpty() && last.equals(title))?1:0,
                hits(history,a),hits(history,q)
            };
        }
        return all;
    }
    private final int[] col,left,right;
    private final float[] weight;
    private final int[] roots;
    Grounder(InputStream stream)throws IOException{this(stream,0x47523332,29);}
    Grounder(InputStream stream,int magic,int dimensions)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream))){
            if(in.readInt()!=magic)throw new IOException("Grounder version");
            int trees=in.readInt(),nodes=in.readInt();
            if(trees<=0 || trees>256 || nodes<trees || nodes>20000)throw new IOException("Grounder size");
            roots=new int[trees];col=new int[nodes];left=new int[nodes];right=new int[nodes];weight=new float[nodes];
            for(int i=0;i<trees;i++){
                roots[i]=in.readInt();
                if(roots[i]<0 || roots[i]>=nodes)throw new IOException("Grounder root");
            }
            for(int i=0;i<nodes;i++){
                col[i]=in.readInt();left[i]=in.readInt();right[i]=in.readInt();weight[i]=in.readFloat();
                if(col[i]<-1 || col[i]>=dimensions || !Float.isFinite(weight[i]) ||
                    col[i]>=0 && (left[i]<=i || right[i]<=i || left[i]>=nodes || right[i]>=nodes))
                    throw new IOException("Grounder node");
            }
            if(in.read()!=-1)throw new IOException("Unexpected grounder data");
        }
    }
    float score(float[] features){
        float total=0;
        for(int node:roots){
            while(col[node]>=0)node=features[col[node]]<=weight[node]?left[node]:right[node];
            total+=weight[node];
        }
        return total;
    }
}
