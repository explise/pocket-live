package com.pocketharness.live;

import android.content.Context;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

/** One reusable English voice per session. Never fall back to an online voice. */
final class BoardVoice {
    interface Listener {
        default void started(String line) {}
        void finished(boolean success);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final Context context;
    private TextToSpeech engine;
    private boolean available,closed,started;
    private String line;
    private volatile String id;
    private volatile ReplyEcho reference;
    private int retries, generation;
    private final Runnable retry=()->initialize(TextToSpeech.SUCCESS);
    private final Runnable timeout=()->finish(id,false);
    BoardVoice(Context context,Listener listener){
        this.context=context.getApplicationContext();this.listener=listener;
    }
    void say(String text,ReplyEcho ref){
        if(closed)return;
        stop();
        line=text;reference=ref;id=UUID.randomUUID().toString();
        main.postDelayed(timeout,5000);
        try{
            if(engine==null){
                int ticket=++generation;
                engine=new TextToSpeech(context,status->main.post(()->{
                    if(ticket==generation)initialize(status);
                }));
            }
            else if(available)play();
        }catch(RuntimeException | LinkageError e){finish(id,false);}
    }
    // Prefer installed voices matching the user's English accent, then quality and low latency.
    private static Voice offlineVoice(Set<Voice> voices){
        Locale locale=Locale.getDefault();
        if(!"en".equals(locale.getLanguage()))locale=Locale.US;
        Voice selected=null;
        int best=Integer.MIN_VALUE;
        if(voices!=null)for(Voice voice:voices){
            if(voice==null || !"en".equals(voice.getLocale().getLanguage()) || voice.isNetworkConnectionRequired()
                    || (voice.getFeatures()!=null && voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))continue;
            int score=voice.getQuality()*4-voice.getLatency()
                +(voice.getLocale().getCountry().equals(locale.getCountry())?300:0);
            if(score>best || (score==best && selected!=null && voice.getName().compareTo(selected.getName())<0)){
                selected=voice;best=score;
            }
        }
        return selected;
    }
    private void initialize(int status){
        if(closed || available)return;
        if(status!=TextToSpeech.SUCCESS){unavailable();return;}
        try{
            Voice selected=offlineVoice(engine.getVoices());
            if(selected==null || engine.setVoice(selected)!=TextToSpeech.SUCCESS){
                if(retries++<3)main.postDelayed(retry,400);
                else unavailable();
                return;
            }
            engine.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onBeginSynthesis(String token,int rate,int format,int channels){
                    ReplyEcho ref=reference;
                    if(ref!=null && token.equals(id))ref.begin(rate,format,channels);
                }
                @Override public void onAudioAvailable(String token,byte[] data){
                    ReplyEcho ref=reference;
                    if(ref!=null && token.equals(id))ref.append(data);
                }
                @Override public void onStart(String token){
                    main.post(()->{
                        if(!token.equals(id) || closed || started)return;
                        started=true;
                        main.removeCallbacks(timeout);
                        main.postDelayed(timeout,Math.min(40000,6000+line.length()*105L));
                        listener.started(line);
                    });
                }
                @Override public void onDone(String token){main.post(()->finish(token,true));}
                @Override public void onError(String token){main.post(()->finish(token,false));}
                @Override public void onStop(String token,boolean interrupted){main.post(()->finish(token,false));}
            });
            available=true;
            if(id!=null)play();
        }catch(RuntimeException | LinkageError e){unavailable();}
    }
    private void unavailable(){
        if(id!=null)finish(id,false);
        else release();
    }
    private void play(){
        if(engine.speak(line,TextToSpeech.QUEUE_FLUSH,null,id)!=TextToSpeech.SUCCESS)finish(id,false);
    }
    private void finish(String token,boolean ok){
        if(closed || token==null || !token.equals(id))return;
        main.removeCallbacks(timeout);id=null;line=null;reference=null;started=false;
        if(!ok)release();
        listener.finished(ok);
    }
    // Invalidate first, so queued callbacks cannot resume listening after an interruption.
    void stop(){
        boolean playing=id!=null;
        id=null;line=null;reference=null;started=false;
        main.removeCallbacks(timeout);
        if(playing && engine!=null)try{engine.stop();}catch(RuntimeException ignored){}
    }
    private void release(){
        main.removeCallbacks(retry);generation++;retries=0;available=false;
        if(engine!=null){
            try{engine.stop();}catch(RuntimeException ignored){}
            try{engine.shutdown();}catch(RuntimeException ignored){}
            engine=null;
        }
    }
    void close(){
        closed=true;stop();release();
    }
}
