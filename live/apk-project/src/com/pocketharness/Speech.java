package com.pocketharness.live;

import android.app.Activity;
import android.media.*;
import android.os.SystemClock;
import org.vosk.Recognizer;
import org.json.JSONObject;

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
    Speech(Activity activity,Listener listener){this.activity=activity;this.listener=listener;}
    void start(){Offline.AUDIO.execute(this::record);}
    void cancel(){ended=true;}
    void finish(){stopping=true;}
    private void complete(String s){if(!ended)listener.failed(s);}
    private void record(){
        if(ended) return;
        AudioRecord mic=null;
        try(Recognizer r=new Recognizer(Offline.speech(activity.getApplicationContext()),16000)){
            if(ended || stopping){activity.runOnUiThread(() -> complete("Voice paused"));return;}
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(32000,min));
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException();
            activity.runOnUiThread(() -> {if(!ended) listener.status("Listening · English");});
            short[] samples=new short[1600];
            long deadline=SystemClock.elapsedRealtime()+10000;
            String last="",result="";
            while(!ended && !stopping && SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(samples,0,samples.length);
                if(n<=0) throw new IllegalStateException();
                if(r.acceptWaveForm(samples,n)){
                    result=new JSONObject(r.getResult()).optString("text").trim();
                    if(!result.isEmpty()) break;
                } else {
                    String partial=new JSONObject(r.getPartialResult()).optString("partial").trim();
                    if(!partial.isEmpty() && !partial.equals(last)){
                        last=partial; deadline=SystemClock.elapsedRealtime()+6000;
                        activity.runOnUiThread(() -> {if(!ended) listener.partial(partial);});
                    }
                }
            }
            if(ended) return;
            if(result.isEmpty()) result=new JSONObject(r.getFinalResult()).optString("text").trim();
            String text=result;
            activity.runOnUiThread(() -> {
                if(ended) return;
                if(text.isEmpty()){complete("No speech detected · Tap to type");return;}
                listener.done(text);
            });
        } catch(Exception|LinkageError error){
            activity.runOnUiThread(() -> complete("Offline voice unavailable · Tap to type"));
        } finally {
            if(mic!=null) mic.release();
        }
    }
 }
