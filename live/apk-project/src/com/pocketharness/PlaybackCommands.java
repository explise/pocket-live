package com.pocketharness.live;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/** This decoder never delivers dictation, actions or cloud requests. */
final class PlaybackCommands implements AutoCloseable {
    static final int NONE=0, MUTE=1, OFFLINE=2;
    private static final String GRAMMAR="[\"stop speaking\",\"start speaking\",\"do not stop speaking\",\"don't stop speaking\",\"stop sharing\",\"stop sign\",\"[unk]\"]";
    private final Recognizer decoder;
    private final Model model;
    private Recognizer secondary;
    private boolean disabled;
    private static final int NEGATED=-1;
    // Explicit contrary speech vetoes a speculative mute. A privacy command
    // from either stream always wins and is handled immediately.
    private static int decide(int a,int b){
        if(a==OFFLINE || b==OFFLINE)return OFFLINE;
        if(a==NEGATED || b==NEGATED)return NONE;
        return Math.max(a,b);
    }
    private final short[] alternate=new short[800];
    PlaybackCommands(Model model)throws Exception{this.model=model;decoder=new Recognizer(model,16000,GRAMMAR);}
    int accept(short[] data,int n,ReplyEcho ref)throws Exception{
        if(ref==null || disabled || n>alternate.length)return Math.max(NONE,decode(decoder,data,n));
        System.arraycopy(data,0,alternate,0,n);
        ref.direct(data,n);
        int primary=decode(decoder,data,n);
        if(primary==OFFLINE)return OFFLINE;
        try{
            if(secondary==null)secondary=new Recognizer(model,16000,GRAMMAR);
            ref.filter(alternate,n);
            int other=decode(secondary,alternate,n);
            return decide(primary,other);
        }catch(Exception|LinkageError ignored){
            disabled=true;
            return Math.max(NONE,primary);
        }
    }
    private static int decode(Recognizer decoder,short[] data,int n)throws Exception{
        boolean boundary=decoder.acceptWaveForm(data,n);
        String s=new JSONObject(boundary?decoder.getResult():decoder.getPartialResult())
            .optString(boundary?"text":"partial");
        if(s.contains("stop sharing"))return OFFLINE;
        if(s.contains("not stop speaking") || s.contains("don't stop speaking") || s.contains("stop sign") || s.contains("start speaking"))return NEGATED;
        return s.contains("stop speaking")?MUTE:NONE;
    }
    @Override public void close(){try{decoder.close();}finally{if(secondary!=null)secondary.close();}}
}
