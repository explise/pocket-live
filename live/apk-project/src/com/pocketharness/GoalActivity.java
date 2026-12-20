package com.pocketharness.live;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.view.*;
import org.vosk.Recognizer;
import org.json.JSONObject;

/** Visible microphone owner. Uses local recognition only, with a closed playback grammar. */
public class GoalActivity extends Activity {
    private LivePanel owner;
    private boolean requested,started;
    static final int END_TALK=3;
    private volatile boolean ended;
    private boolean playback;
    private int ticket;
    private Speech speech;
    private boolean valid(){
        return !ended && owner!=null && owner==HarnessService.live && owner.voiceActivity==this && owner.acceptsVoice(ticket,playback);
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        overridePendingTransition(0,0);
        owner=HarnessService.live;
        playback=getIntent().getBooleanExtra("interrupt",false);
        ticket=getIntent().getIntExtra("ticket",-1);
        if(owner==null || !owner.acceptsVoice(ticket,playback) || owner.id!=getIntent().getLongExtra("session",-1) || owner.voiceActivity!=null){
            ended=true;finish();return;
        }
        owner.voiceActivity=this;
        Window w=getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setWindowAnimations(0);
        if(playback || owner.handsFree()){
            // Keep the current app focused and touchable while the visible Live card
            // exposes the stop control. Do not steal screen evidence from the active app.
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            setContentView(new View(this));
            w.setLayout(1,1);
            return;
        }
        View backdrop=new View(this);
        backdrop.setOnClickListener(v -> complete("Voice paused"));
        backdrop.setContentDescription("Cancel dictation");
        setContentView(backdrop);
        w.setLayout(-1,-1);
    }
    @Override protected void onResume(){
        super.onResume();
        if(!valid()){interrupt("Voice paused");return;}
        if(started)return;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            if(playback){interrupt("Microphone off");return;}
            if(!requested){requested=true;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},4);}
            return;
        }
        if(MicAvailability.busy(this,null)){interrupt("Microphone unavailable");return;}
        started=true;
        if(playback){
            boolean avoidMute=getIntent().getBooleanExtra("avoidMute",false);
            Offline.AUDIO.execute(()->watchPlayback(avoidMute));
            return;
        }
        listen();
    }
    private void listen(){
        if(!valid() || MicAvailability.busy(this,null)){interrupt("Voice paused");return;}
        speech=new Speech(this,new Speech.Listener(){
            public void silence(String reason){
                if(!valid())return;
                if(!owner.waitForSpeech()){complete(reason);return;}
                speech.cancel();
                getWindow().getDecorView().postDelayed(()->{
                    if(valid() && owner.waitForSpeech())listen();
                    else if(valid())interrupt("Voice paused");
                },350);
            }
            public void level(float level){if(valid())owner.voiceLevel(level);}
            public void partial(String s){if(valid())owner.transcript(s);}
            public void status(String s){if(valid())owner.voiceStatus(s);}
            public void failed(String s){complete(s);}
            public void done(String s){
                if(!valid())return;
                owner.transcript(s);
                endVoice();
                owner.voiceFinal();
            }
        });
        speech.start();
    }
    // A small, closed grammar runs only during opted-in playback. Never route
    // playback audio to full transcription, a tool or a provider.
    private static final String CONTROLS="[\"stop speaking\",\"stop listening\",\"stop sharing\","
        +"\"go offline\",\"stop\",\"don't stop speaking\",\"do not stop speaking\","
        +"\"stop sign\",\"start speaking\",\"[unk]\"]";
    private void watchPlayback(boolean avoidMute){
        if(ended)return;
        AudioRecord input=null;
        android.media.audiofx.AcousticEchoCanceler echo=null;
        int command=PlaybackCommands.NONE;
        try(Recognizer recognizer=new Recognizer(Offline.speech(getApplicationContext()),16000,CONTROLS)){
            if(ended)return;
            if(MicAvailability.busy(this,null))throw new IllegalStateException();
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            input=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(min,32000));
            try{
                if(android.media.audiofx.AcousticEchoCanceler.isAvailable()){
                    echo=android.media.audiofx.AcousticEchoCanceler.create(input.getAudioSessionId());
                    if(echo!=null)echo.setEnabled(true);
                }
            }catch(RuntimeException ignored){ /* The restricted grammar works without an echo effect. */ }
            if(ended)return;
            input.startRecording();
            if(input.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            long nextCheck=0;
            short[] chunk=new short[800];
            long deadline=SystemClock.elapsedRealtime()+15000;
            while(!ended && SystemClock.elapsedRealtime()<deadline){
                long now=SystemClock.elapsedRealtime();
                if(now>=nextCheck){
                    if(MicAvailability.busy(this,input))throw new IllegalStateException();
                    nextCheck=now+500;
                }
                int n=input.read(chunk,0,chunk.length);
                if(ended)return;
                if(n<=0)throw new IllegalStateException();
                boolean boundary=recognizer.acceptWaveForm(chunk,n);
                String words=new JSONObject(boundary?recognizer.getResult():recognizer.getPartialResult())
                    .optString(boundary?"text":"partial","").trim();
                if("stop sharing".equals(words) || "go offline".equals(words))command=PlaybackCommands.OFFLINE;
                else if(!avoidMute && "stop speaking".equals(words))command=PlaybackCommands.MUTE;
                else if("stop listening".equals(words) || boundary && "stop".equals(words))command=END_TALK;
                if(command!=PlaybackCommands.NONE)break;
            }
        }catch(Exception|LinkageError unavailable){
            runOnUiThread(()->interrupt("Microphone unavailable"));
            return;
        }
        finally{
            try{if(echo!=null)echo.release();}
            finally{if(input!=null)input.release();}
        }
        int result=command;
        runOnUiThread(()->endControl(result));
    }
    private void endControl(int command){
        if(!valid()){interrupt("Voice paused");return;}
        endVoice();
        owner.interruptPlayback(command);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] result){
        super.onRequestPermissionsResult(code,permissions,result);
        if(code==4 && (result.length==0 || result[0]!=PackageManager.PERMISSION_GRANTED)) complete("Microphone off · Tap to type");
    }
    void finishSpeech(){ if(speech!=null)speech.finish(); }
    void endVoice(){
        if(ended) return;
        ended=true;
        if(speech!=null)speech.cancel();
        if(owner!=null && owner.voiceActivity==this) owner.voiceActivity=null;
        finish();overridePendingTransition(0,0);
    }
    // A lock or a competing window can invalidate valid() before onPause. Always
    // release our recorder, but never cancel a newer activity's session.
    private void interrupt(String reason){
        if(ended)return;
        boolean ours=owner!=null && owner==HarnessService.live && owner.voiceActivity==this;
        endVoice();
        if(ours)owner.voiceInterrupted(reason);
    }
    private void complete(String reason){interrupt(reason);}
    @Override protected void onPause(){
        // A first-time permission dialog pauses the activity before recording starts.
        if(started)interrupt("Voice paused");
        super.onPause();
    }
    @Override protected void onStop(){interrupt("Voice paused");super.onStop();}
    @Override protected void onDestroy(){interrupt("Voice paused");super.onDestroy();}
}
