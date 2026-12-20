package com.pocketharness.live;
import ai.onnxruntime.*;
import android.content.res.AssetManager;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Whisper implements AutoCloseable {
    final OrtEnvironment env=OrtEnvironment.getEnvironment();
    final OrtSession encoder,decoder;
    final Mel mel;
    final byte[][] tokens=new byte[50257][];
    final boolean[] banned=new boolean[50257];
    Whisper(AssetManager a) throws Exception{
        mel=new Mel(a.open("mel.bin"));
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(a.open("bpe.bin")))){
            for(int i=0;i<tokens.length;i++){
                tokens[i]=new byte[in.readUnsignedShort()];
                in.readFully(tokens[i]);
            }
        }
        try(BufferedReader r=new BufferedReader(new InputStreamReader(a.open("mask.txt")))){
            for(String v:r.readLine().split(" ")){
                int id=Integer.parseInt(v);
                if(id<banned.length)banned[id]=true;
            }
        }
        try(OrtSession.SessionOptions opts=new OrtSession.SessionOptions()){
            opts.setIntraOpNumThreads(2);
            encoder=load(a,"encoder.onnx",opts);
            try{decoder=load(a,"decoder.onnx",opts);}catch(Exception e){encoder.close();throw e;}
        }
    }
    private OrtSession load(AssetManager a,String file,OrtSession.SessionOptions opts) throws Exception{
        try(InputStream in=a.open(file)){
            byte[] raw=new byte[in.available()];
            new DataInputStream(in).readFully(raw);
            return env.createSession(raw,opts);
        }
    }
    String run(short[] samples) throws Exception{
        return run(samples,()->false);
    }
    String run(short[] samples,java.util.function.BooleanSupplier cancelled) throws Exception{
        if(cancelled.getAsBoolean())return "";
        float[] features=mel.features(samples);
        if(cancelled.getAsBoolean())return "";
        ByteArrayOutputStream sentence=new ByteArrayOutputStream();
        try(OnnxTensor input=OnnxTensor.createTensor(env,FloatBuffer.wrap(features),new long[]{1,80,1200});
            OrtSession.Result h=encoder.run(Collections.singletonMap("input_features",input));
            OnnxTensor zero=OnnxTensor.createTensor(env,FloatBuffer.allocate(0),new long[]{1,6,0,64});
            OnnxTensor begin=OnnxTensor.createTensor(env,new boolean[]{false});
            OnnxTensor next=OnnxTensor.createTensor(env,new boolean[]{true})){
            OrtSession.Result initial=null,last=null;
            Map<String,OnnxTensor> inputs=new HashMap<>();
            inputs.put("encoder_hidden_states",(OnnxTensor)h.get(0));
            int token=50362;
            try{
                for(int i=0;i<Math.min(64,Math.round(samples.length/16000f*9)+8);i++){
                    if(cancelled.getAsBoolean())return "";
                    long[] ids=i==0?new long[]{50257,50362}:new long[]{token};
                    try(OnnxTensor x=OnnxTensor.createTensor(env,LongBuffer.wrap(ids),new long[]{1,ids.length})){
                        inputs.put("input_ids",x);
                        inputs.put("use_cache_branch",i==0?begin:next);
                        for(String name:decoder.getInputNames()){
                            if(!name.startsWith("past_key_values."))continue;
                            OrtSession.Result source=name.contains(".encoder.")?initial:last;
                            inputs.put(name,source==null?zero:(OnnxTensor)source.get(name.replace("past_key_values.","present.")).get());
                        }
                        OrtSession.Result output=decoder.run(inputs);
                        if(last!=null&&last!=initial)last.close();
                        last=output;
                        if(i==0)initial=output;
                        FloatBuffer logits=((OnnxTensor)output.get(0)).getFloatBuffer();
                        int offset=i==0?logits.remaining()/2:0;
                        float best=Float.NEGATIVE_INFINITY;
                        token=50256;
                        for(int v=0;v<=50256;v++){
                            if(banned[v] || (i==0&&(v==220||v==50256)))continue;
                            float score=logits.get(offset+v);
                            if(score>best){best=score;token=v;}
                        }
                        if(token==50256)return sentence.toString("UTF-8").trim();
                        sentence.write(tokens[token]);
                    }
                }
            }finally{
                if(last!=null&&last!=initial)last.close();
                if(initial!=null)initial.close();
            }
        }
        return "";
    }
    public void close() throws OrtException{decoder.close();encoder.close();}
}
