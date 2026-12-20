package com.pocketharness.live;

import java.io.IOException;
import org.json.*;
import org.vosk.*;

/** The same streaming decoder is used for the microphone and recorded test inputs. */
final class SpeechStream implements AutoCloseable {
    private final Model model;
    private final Recognizer recognizer;
    // A short optional second pass must never operate on a truncated command.
    private final short[] history;
    final StreamingWhisper whisper;
    private int used;
    private boolean overflow;
    private String finalText="";
    private String partial="";

    SpeechStream(Model model)throws IOException {
        this(model,null);
    }
    SpeechStream(Model model,android.content.res.AssetManager assets)throws IOException {
        this.model=model;
        recognizer=new Recognizer(model,16000);
        whisper=StreamingWhisper.optional(assets);
        history=new short[(whisper==null?6:10)*16000];
    }
    boolean accept(short[] samples,int count)throws JSONException{
        if(!overflow && count<=history.length-used){
            System.arraycopy(samples,0,history,used,count);
            used+=count;
            if(whisper!=null)whisper.advance(history,used,count);
        }else if(!overflow){
            overflow=true;
            cancelRefinement();
        }
        if(recognizer.acceptWaveForm(samples,count)){
            finalText=new JSONObject(recognizer.getResult()).optString("text").trim();
            return !finalText.isEmpty();
        }
        partial=new JSONObject(recognizer.getPartialResult()).optString("partial").trim();
        return false;
    }
    String partial(){return whisper==null?partial:whisper.partial(partial);}
    void cancelRefinement(){if(whisper!=null)whisper.close();}
    String finish()throws JSONException{
        if(finalText.isEmpty())finalText=new JSONObject(recognizer.getFinalResult()).optString("text").trim();
        if(overflow || used==0)return finalText;
        if(whisper!=null)finalText=whisper.finish(history,used,finalText);
        if(used>6*16000 || !AudioEvidence.needsCheck(finalText))return finalText;
        try{
            AudioGrammar.Result candidate=AudioGrammar.check(model,history,used);
            return AudioEvidence.resolve(finalText,candidate.words,candidate.confidence);
        }catch(Exception | LinkageError unavailable){
            return finalText;
        }
    }
    public void close(){
        cancelRefinement();
        java.util.Arrays.fill(history,(short)0);
        recognizer.close();
    }
}
