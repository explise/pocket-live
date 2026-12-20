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
        default void level(float value){}
        default void silence(String s){failed(s);}
    }
    private final Activity activity;
    private final Listener listener;
    private volatile boolean ended,stopping;
    private volatile SpeechStream active;
    Speech(Activity activity,Listener listener){this.activity=activity;this.listener=listener;}
    private LocalRecognizer local;
    void start(){
        if(android.os.Build.VERSION.SDK_INT>=33 && !(activity instanceof DraftActivity)){
            local=new LocalRecognizer(activity,listener,()->{
                local=null;
                if(!ended && !stopping)Offline.AUDIO.execute(this::record);
            });
            local.start();
        }else Offline.AUDIO.execute(this::record);
    }
    void cancel(){
        ended=true;
        if(local!=null)local.close();
        SpeechStream stream=active;
        if(stream!=null)stream.cancelRefinement();
    }
    void finish(){stopping=true;if(local!=null)local.finish();}
    private void complete(String s){if(!ended)listener.failed(s);}
    private void record(){
        if(ended)return;
        AudioRecord mic=null;
        try{
            android.content.Context context=activity.getApplicationContext();
            // Run optional model initialization in parallel with the local Vosk load.
            // Draft addresses never enter the secondary recognizer.
            android.content.res.AssetManager assets=activity instanceof DraftActivity?null:context.getAssets();
            StreamingWhisper.prepare(assets);
            org.vosk.Model model=Offline.speech(context);
            if(ended || stopping){activity.runOnUiThread(() -> complete("Voice paused"));return;}
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(64000,min));
            if(ended || stopping){activity.runOnUiThread(() -> complete("Voice paused"));return;}
            if(MicAvailability.busy(activity,null))throw new IllegalStateException();
            // Buffer the first syllables while constructing this turn's fresh recognizer.
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            activity.runOnUiThread(() -> {if(!ended && !stopping)listener.status("Listening · English");});
            try(SpeechStream r=new SpeechStream(model,assets)){
                active=r;
                if(ended)return;
                capture(mic,r);
            }
        }catch(Exception|LinkageError error){
            activity.runOnUiThread(() -> complete("Offline voice unavailable · Tap to type"));
        }finally{
            active=null;
            if(mic!=null)mic.release();
        }
    }
    private void capture(AudioRecord mic,SpeechStream r)throws Exception{
        // 50 ms chunks bound the time spent waiting in read after cancellation.
        short[] samples=new short[800];
        long deadline=SystemClock.elapsedRealtime()+10000;
        long nextCheck=0;
        String last="";
        try{
            while(!ended && !stopping && SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(samples,0,samples.length);
                if(ended)return;
                if(n<=0)throw new IllegalStateException();
                long now=SystemClock.elapsedRealtime();
                if(now>=nextCheck){
                    if(MicAvailability.busy(activity,mic))throw new IllegalStateException();
                    nextCheck=now+1000;
                }
                if(activity instanceof GoalActivity){
                    double power=0;
                    for(int i=0;i<n;i++)power+=(double)samples[i]*samples[i];
                    float amplitude=(float)Math.min(1,Math.sqrt(power/n)/3000);
                    activity.runOnUiThread(()->{if(!ended && !stopping)listener.level(amplitude);});
                }
                if(r.accept(samples,n))break;
                String partial=r.partial();
                if(!partial.isEmpty() && !partial.equals(last)){
                    last=partial;deadline=now+6000;
                    activity.runOnUiThread(() -> {if(!ended && !stopping)listener.partial(partial);});
                }
            }
            if(ended)return;
            if(MicAvailability.busy(activity,mic))throw new IllegalStateException();
            mic.stop();
            String text=r.finish();
            activity.runOnUiThread(() -> {
                if(ended)return;
                if(MicAvailability.busy(activity,null)){complete("Voice paused");return;}
                if(text.isEmpty()){listener.silence("No speech detected · Tap to type");return;}
                listener.done(text);
            });
        }finally{
            java.util.Arrays.fill(samples,(short)0);
        }
    }
}
