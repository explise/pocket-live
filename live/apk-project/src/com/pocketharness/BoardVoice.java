package com.pocketharness.live;

import android.content.Context;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

/** Session-scoped speech. Only installed, non-network English voices qualify. */
final class BoardVoice {
    interface Listener { void finished(boolean success); }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final Context context;
    private TextToSpeech engine;
    private boolean available,closed;
    private String line;
    private volatile String id;
    private volatile ReplyEcho reference;
    private int retries;
    private final Runnable retry=()->initialize(TextToSpeech.SUCCESS);
    private void voiceNotReady(){
        if(!closed && retries++<4)main.postDelayed(retry,700);
        else finish(id,false);
    }
    private final Runnable timeout=()->finish(id,false);
    BoardVoice(Context context,Listener listener){
        this.context=context.getApplicationContext();this.listener=listener;
    }
    void say(String text,ReplyEcho ref){
        if(closed)return;
        id=UUID.randomUUID().toString();line=text;reference=ref;
        main.removeCallbacks(timeout);main.postDelayed(timeout,15000);
        try{
            if(engine==null)engine=new TextToSpeech(context,status->main.post(()->initialize(status)));
            else if(available)play();
        }catch(RuntimeException e){finish(id,false);}
    }
    private void initialize(int status){
        if(closed)return;
        if(status!=TextToSpeech.SUCCESS){finish(id,false);return;}
        try{
            Voice selected=null;
            int best=-1;
            Set<Voice> voices=engine.getVoices();
            if(voices==null){voiceNotReady();return;}
            for(Voice voice:voices){
                if(!"en".equals(voice.getLocale().getLanguage()) || voice.isNetworkConnectionRequired()
                    || voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
                int rank=voice.getQuality()+(voice.getLocale().equals(Locale.US)?1000:0);
                if(rank>best){best=rank;selected=voice;}
            }
            if(selected==null || engine.setVoice(selected)!=TextToSpeech.SUCCESS){voiceNotReady();return;}
            engine.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onBeginSynthesis(String token,int rate,int format,int channels){
                    ReplyEcho ref=reference;
                    if(ref!=null && token.equals(id))ref.begin(rate,format,channels);
                }
                @Override public void onAudioAvailable(String token,byte[] data){
                    ReplyEcho ref=reference;
                    if(ref!=null && token.equals(id))ref.append(data);
                }
                @Override public void onStart(String token){}
                @Override public void onDone(String token){main.post(()->finish(token,true));}
                @Override public void onError(String token){main.post(()->finish(token,false));}
                @Override public void onStop(String token,boolean interrupted){main.post(()->finish(token,false));}
            });
            available=true;
            play();
        }catch(RuntimeException e){finish(id,false);}
    }
    private void play(){
        if(engine.speak(line,TextToSpeech.QUEUE_FLUSH,null,id)!=TextToSpeech.SUCCESS)finish(id,false);
    }
    private void finish(String token,boolean ok){
        if(closed || token==null || !token.equals(id))return;
        main.removeCallbacks(timeout);id=null;line=null;reference=null;
        if(!ok)close();
        listener.finished(ok);
    }
    void close(){
        closed=true;id=null;line=null;reference=null;main.removeCallbacks(timeout);main.removeCallbacks(retry);
        if(engine!=null){
            try{engine.stop();}catch(RuntimeException ignored){}
            try{engine.shutdown();}catch(RuntimeException ignored){}
            engine=null;
        }
    }
}
