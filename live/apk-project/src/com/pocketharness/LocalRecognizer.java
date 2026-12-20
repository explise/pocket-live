package com.pocketharness.live;

import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.speech.*;
import java.util.*;

/** Single utterance only, owned by the foreground activity on the main thread. */
final class LocalRecognizer implements RecognitionListener, RecognitionSupportCallback {
    private final Activity host;
    private final Speech.Listener listener;
    private final Runnable fallback;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private SpeechRecognizer engine;
    private boolean started,ready,closed,finishing;
    private String language;
    private final Runnable timeout=()->{
        if(!started)unsupported();
        else fail("Voice timed out. Try again.");
    };
    LocalRecognizer(Activity activity,Speech.Listener listener,Runnable fallback){
        this.host=activity;
        this.listener=listener;
        this.fallback=fallback;
    }
    private Intent request(String tag){
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
    }
    private String preferred(){
        LocaleList locales=host.getResources().getConfiguration().getLocales();
        for(int i=0;i<locales.size();i++)
            if("en".equals(locales.get(i).getLanguage()))return locales.get(i).toLanguageTag();
        return "en-US";
    }
    void start(){
        try{
            if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(host)){unsupported();return;}
            engine=SpeechRecognizer.createOnDeviceSpeechRecognizer(host);
            engine.setRecognitionListener(this);
            ui.postDelayed(timeout,1500);
            engine.checkRecognitionSupport(request(preferred()),host.getMainExecutor(),this);
        }catch(RuntimeException unavailable){unsupported();}
    }
    private boolean usable(){
        return !closed && !host.isDestroyed() && !host.isFinishing() && !MicAvailability.busy(host,null);
    }
    @Override public void onSupportResult(RecognitionSupport support){
        if(closed || started)return;
        language=EnglishLocale.choose(preferred(),support.getInstalledOnDeviceLanguages());
        if(language==null){unsupported();return;}
        if(!usable()){fail("Voice paused");return;}
        started=true;
        ui.removeCallbacks(timeout);
        ui.postDelayed(timeout,18000);
        try{engine.startListening(request(language));}
        catch(RuntimeException unavailable){unsupported();}
    }
    // Only switch engines before the user has started dictating. Never re-open
    // after silence, focus loss, a permission denial, a busy mic or cancellation.
    private void unsupported(){
        if(closed)return;
        if(ready || finishing || !usable()){fail("Voice paused");return;}
        close();
        fallback.run();
    }
    void finish(){
        if(closed || finishing)return;
        finishing=true;
        if(!ready){fail("Voice paused");return;}
        try{
            ui.removeCallbacks(timeout);
            ui.postDelayed(timeout,3000);
            engine.stopListening();
        }catch(RuntimeException lost){fail("Voice paused");}
    }
    void close(){
        if(closed)return;
        closed=true;
        ui.removeCallbacksAndMessages(null);
        if(engine!=null){
            try{engine.cancel();}catch(RuntimeException ignored){}
            try{engine.destroy();}catch(RuntimeException ignored){}
            engine=null;
        }
    }
    private void fail(String message){
        if(closed)return;
        close();
        listener.failed(message);
    }
    @Override public void onError(int error){
        if(closed)return;
        if(!started || (!ready && (error==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                error==SpeechRecognizer.ERROR_SERVER_DISCONNECTED))){unsupported();return;}
        if(ready && !finishing && (error==SpeechRecognizer.ERROR_NO_MATCH || error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT)){
            close();listener.silence("I missed that. Try again.");
        }
        else fail("Microphone unavailable. Try again.");
    }
    @Override public void onReadyForSpeech(Bundle params){
        if(closed || ready || finishing)return;
        if(!usable()){fail("Voice paused");return;}
        ready=true;
        listener.status("Listening · "+language+" · On device");
    }
    private static String transcript(Bundle bundle){
        ArrayList<String> words=bundle==null?null:bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return words==null || words.isEmpty() || words.get(0)==null?"":words.get(0).trim();
    }
    @Override public void onPartialResults(Bundle partial){
        if(closed || finishing || !ready)return;
        String text=transcript(partial);
        if(!text.isEmpty() && usable())listener.partial(text);
    }
    @Override public void onResults(Bundle results){
        if(closed)return;
        if(!usable()){fail("Voice paused");return;}
        String text=transcript(results);
        close();
        if(text.isEmpty())listener.silence("I missed that. Try again.");
        else listener.done(text);
    }
    @Override public void onRmsChanged(float level){
        if(ready && !closed && !finishing)listener.level(Math.max(0,Math.min(1,(level+2)/12)));
    }
    @Override public void onBeginningOfSpeech(){}
    @Override public void onEndOfSpeech(){}
    @Override public void onBufferReceived(byte[] data){}
    @Override public void onEvent(int type,Bundle params){}
}
