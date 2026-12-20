package com.pocketharness.live;
import ai.onnxruntime.*;
import android.content.res.AssetManager;
import java.io.*;
import java.util.*;
import java.nio.*;
import java.text.Normalizer;
import java.util.regex.*;

final class PhoneNet implements AutoCloseable {
    private final OrtEnvironment env=OrtEnvironment.getEnvironment();
    private final OrtSession session;
    private final Map<String,Integer> vocab=new HashMap<>();
    private static final Pattern piece=Pattern.compile("[!-/:-@\\[-`{-~\\p{P}]|[^\\s!-/:-@\\[-`{-~\\p{P}]+");
    PhoneNet(AssetManager assets) throws Exception {
        try (BufferedReader in=new BufferedReader(new InputStreamReader(assets.open("vocab.txt"),"UTF-8"))) {
            String line;
            int index=0;
            while((line=in.readLine())!=null)vocab.put(line,index++);
        }
        try(InputStream in=assets.open("parser.onnx");ByteArrayOutputStream bytes=new ByteArrayOutputStream();OrtSession.SessionOptions opts=new OrtSession.SessionOptions()){
            byte[] tmp=new byte[65536];
            int n;
            while((n=in.read(tmp))!=-1)bytes.write(tmp,0,n);
            opts.setIntraOpNumThreads(2);
            session=env.createSession(bytes.toByteArray(),opts);
        }
    }
    static final class Tokens {
        long[] ids=new long[128];
        final int[] start=new int[128], end=new int[128];
    }
    Tokens encode(String q){
        Tokens tokens=new Tokens();
        long[] ids=tokens.ids;
        Matcher m=piece.matcher(q);
        int n=0;
        ids[n++]=101;
        while(m.find()){
            String word=Normalizer.normalize(m.group().toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{Mn}+","");
            int save=n;
            for(int i=0;i<word.length();){
                int j=word.length();
                Integer id=null;
                for(;j>i;j--){
                    id=vocab.get((i==0?"":"##")+word.substring(i,j));
                    if(id!=null)break;
                }
                if(n>=ids.length-1)throw new IllegalArgumentException("long request");
                if(id==null){n=save;ids[n++]=100;break;}
                ids[n++]=id;
                i=j;
            }
            for(int i=save;i<n;i++){
                tokens.start[i]=m.start();
                tokens.end[i]=m.end();
            }
        }
        ids[n++]=102;
        tokens.ids=Arrays.copyOf(ids,n);
        return tokens;
    }
    float[][] infer(long[] ids) throws Exception {
        try(OnnxTensor x=OnnxTensor.createTensor(env,LongBuffer.wrap(ids),new long[]{1,ids.length});
            OrtSession.Result r=session.run(Collections.singletonMap("ids",x))){
            float[][] out=new float[r.size()][];
            for(int i=0;i<out.length;i++){
                FloatBuffer f=((OnnxTensor)r.get(i)).getFloatBuffer();
                out[i]=new float[f.remaining()];f.get(out[i]);
            }
            return out;
        }
    }
    public void close() throws OrtException{session.close();}
}
