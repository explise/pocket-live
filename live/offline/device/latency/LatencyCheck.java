package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** No commands dispatched. Only timings and a match bit leave the process. */
public final class LatencyCheck extends Instrumentation {
    private String mode;
    private final Bundle result=new Bundle();
    private final CountDownLatch complete=new CountDownLatch(1);
    private Activity host;
    private Speech speech;
    private AlertDialog dialog;
    private long launch,ready;
    private boolean focused;
    private static long now(){return SystemClock.elapsedRealtime();}
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        mode=args==null?null:args.getString("mode");
        start();
    }
    private void measured(String text){
        if(complete.getCount()==0)return;
        if(ready!=0)result.putLong("readyToFinalMs",now()-ready);
        result.putBoolean("matched",text.trim().matches("(?i)open clock[.!?]?"));
        complete.countDown();
    }
    private void fail(String reason){
        if(complete.getCount()==0)return;
        result.putString("failure",reason);
        complete.countDown();
    }
    private void partial(){
        if(ready!=0 && !result.containsKey("readyToPartialMs"))
            result.putLong("readyToPartialMs",now()-ready);
    }
    private boolean playback(String prefix)throws Exception{
        byte[] bytes;
        try(InputStream stream=getTargetContext().getAssets().open("check.pcm")){
            bytes=new byte[stream.available()];
            new java.io.DataInputStream(stream).readFully(bytes);
        }
        launch=now();
        try(SpeechStream decoder=new SpeechStream(Offline.speech(getTargetContext()))){
            ready=now();
            result.putLong(prefix+"startupMs",ready-launch);
            java.nio.ShortBuffer audio=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            short[] frame=new short[800];
            while(audio.hasRemaining()){
                int n=Math.min(frame.length,audio.remaining());
                audio.get(frame,0,n);
                long delay=ready+audio.position()/16-now();
                if(delay>0)SystemClock.sleep(delay);
                if(decoder.accept(frame,n))break;
                if(!decoder.partial().isEmpty() && !result.containsKey(prefix+"readyToPartialMs"))
                    result.putLong(prefix+"readyToPartialMs",now()-ready);
            }
            long duration=audio.position()/16;
            long beforeFinal=now();
            String text=decoder.finish();
            long elapsed=now()-ready;
            result.putLong(prefix+"audioFedMs",duration);
            result.putLong(prefix+"readyToFinalMs",elapsed);
            result.putLong(prefix+"decodeLagMs",Math.max(0,elapsed-duration));
            result.putLong(prefix+"finishMs",now()-beforeFinal);
            boolean ok=text.trim().matches("(?i)open clock[.!?]?");
            result.putBoolean(prefix+"matched",ok);
            return ok;
        }
    }
    private void ask(){
        dialog=new AlertDialog.Builder(host).setTitle("Local microphone test")
           .setMessage("When ready, say “Open Clock”. No commands run. The test saves timing and a match flag only.")
           .setNegativeButton("Cancel",(d,w)->fail("cancelled"))
           .setPositiveButton("Start microphone",null).setOnCancelListener(d->fail("cancelled")).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            v.setEnabled(false);
            dialog.setMessage("Starting microphone…");
            launch=now();
            speech=new Speech(host,new Speech.Listener(){
                public void status(String ignored){
                    result.putString("recognizer",ignored.contains("On device")?"android_local":"vosk");
                    if(ready==0){ready=now();result.putLong("startupMs",ready-launch);}
                    dialog.setMessage("Listening. Say “Open Clock” now.");
                }
                public void partial(String ignored){LatencyCheck.this.partial();}
                public void done(String words){measured(words);}
                public void failed(String ignored){fail("speech_unavailable_or_silent");}
            });
            speech.start();
        });
    }
    private void mic()throws Exception{
        if(Build.HARDWARE.matches("ranchu|goldfish")){fail("requires_hardware");return;}
        Context c=getTargetContext();
        if(c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){fail("grant_mic_in_settings");return;}
        host=startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        runOnMainSync(this::ask);
        long deadline=now()+45000;
        while(!complete.await(100,TimeUnit.MILLISECONDS)){
            runOnMainSync(()->{
                boolean active=dialog.getWindow().getDecorView().hasWindowFocus();
                if(now()>deadline || host.isFinishing() || host.isDestroyed() ||
                   (!active && (focused || speech!=null)) ||
                   host.getSystemService(KeyguardManager.class).isKeyguardLocked()){
                    if(speech!=null)speech.cancel();
                    fail("timeout_or_focus_loss");
                }
                focused|=active;
            });
        }
    }
    // Capability discovery only. Never start listening or download a model here.
    private void support() throws Exception {
        if(Build.VERSION.SDK_INT<33){fail("needs_api_33");return;}
        Context c=getTargetContext();
        android.speech.SpeechRecognizer[] engine=new android.speech.SpeechRecognizer[1];
        try{
            runOnMainSync(()->{
                try{
                    if(!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(c)){fail("no_local_engine");return;}
                    engine[0]=android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
                    Intent request=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,"free_form")
                        .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,"en-US");
                    engine[0].checkRecognitionSupport(request,c.getMainExecutor(),new android.speech.RecognitionSupportCallback(){
                        public void onError(int error){fail("support_error_"+error);}
                        public void onSupportResult(android.speech.RecognitionSupport info){
                            java.util.ArrayList<String> english=new java.util.ArrayList<>();
                            for(String name:info.getInstalledOnDeviceLanguages())
                                if(name.matches("(?i)en([-_][a-z]{2})?"))english.add(name);
                            result.putString("installedEnglish",String.join(",",english));
                            result.putString("selectedEnglish",EnglishLocale.choose(java.util.Locale.getDefault().toLanguageTag(),english));
                            result.putBoolean("matched",!english.isEmpty());
                            complete.countDown();
                        }
                    });
                }catch(RuntimeException unavailable){fail("engine_unavailable");}
            });
            if(!complete.await(7,TimeUnit.SECONDS))fail("support_timeout");
        }finally{
            runOnMainSync(()->{if(engine[0]!=null)engine[0].destroy();});
        }
    }
    @Override public void onStart(){
        try{
            result.putString("source","mic".equals(mode)?"mic":"paced_pcm");
            if("support".equals(mode)){result.putString("source","support");support();}
            else if("mic".equals(mode))mic();
            else if("pcm".equals(mode))playback("");
            else if("pair".equals(mode)){
                boolean cold=playback("");
                boolean warm=playback("warm_");
                result.putBoolean("bothMatched",cold && warm);
            }
            else fail("explicit_mode_required");
        }catch(Exception | LinkageError e){fail(e.getClass().getSimpleName());}
        finally{
            if(host!=null)runOnMainSync(()->{
                if(speech!=null)speech.cancel();
                if(dialog!=null)dialog.dismiss();
                host.finish();
            });
            finish(result.getBoolean("pair".equals(mode)?"bothMatched":"matched")?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
        }
    }
}
