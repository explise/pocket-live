package com.pocketharness.live;

import android.app.Activity;
import android.media.*;
import android.os.SystemClock;

final class Speech {
    interface Listener {
        void partial(String s);
        void status(String s);
        void done(String s);
        void failed(String s);
    }
    private final Activity activity;
    private final Listener listener;
    private volatile boolean ended,stopping;
    private volatile SpeechStream active;
    Speech(Activity activity,Listener listener){this.activity=activity;this.listener=listener;}
    void start(){Offline.AUDIO.execute(this::record);}
    void cancel(){
        ended=true;
        SpeechStream stream=active;
        if(stream!=null)stream.cancelRefinement();
    }
    void finish(){stopping=true;}
    private void complete(String s){if(!ended)listener.failed(s);}
    private void record(){
        if(ended) return;
        AudioRecord mic=null;
        // Draft review keeps the original local recognizer for addresses and handoff.
        try(SpeechStream r=new SpeechStream(Offline.speech(activity.getApplicationContext()),
                activity instanceof DraftActivity?null:activity.getApplicationContext().getAssets())){
            active=r;
            if(ended || stopping){activity.runOnUiThread(() -> complete("Voice paused"));return;}
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(32000,min));
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException();
            activity.runOnUiThread(() -> {if(!ended) listener.status("Listening · English");});
            short[] samples=new short[1600];
            long deadline=SystemClock.elapsedRealtime()+10000;
            String last="";
            while(!ended && !stopping && SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(samples,0,samples.length);
                if(n<=0) throw new IllegalStateException();
                if(r.accept(samples,n))break;
                String partial=r.partial();
                if(!partial.isEmpty() && !partial.equals(last)){
                    last=partial; deadline=SystemClock.elapsedRealtime()+6000;
                    activity.runOnUiThread(() -> {if(!ended) listener.partial(partial);});
                }
            }
            if(ended)return;
            mic.stop();
            String text=r.finish();
            activity.runOnUiThread(() -> {
                if(ended) return;
                if(text.isEmpty()){complete("No speech detected · Tap to type");return;}
                listener.done(text);
            });
        } catch(Exception|LinkageError error){
            activity.runOnUiThread(() -> complete("Offline voice unavailable · Tap to type"));
        } finally {
            active=null;
            if(mic!=null) mic.release();
        }
    }
 }
