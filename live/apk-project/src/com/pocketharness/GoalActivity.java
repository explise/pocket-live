package com.pocketharness.live;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.view.*;
import org.vosk.Recognizer;
import org.json.JSONObject;

/** Visible microphone owner. Vosk decodes 16 kHz PCM in memory and never starts a network recognizer. */
public class GoalActivity extends Activity {
    private LivePanel owner;
    private boolean requested,started;
    private boolean ended;
    private Speech speech;
    private boolean valid(){
        return !ended && owner!=null && owner==HarnessService.live && owner.voiceActivity==this && owner.wantsVoice();
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        overridePendingTransition(0,0);
        owner=HarnessService.live;
        if(owner==null || !owner.wantsVoice() || owner.id!=getIntent().getLongExtra("session",-1) || owner.voiceActivity!=null){
            ended=true;finish();return;
        }
        owner.voiceActivity=this;
        Window w=getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setWindowAnimations(0);
        View backdrop=new View(this);
        backdrop.setOnClickListener(v -> complete("Voice paused"));
        backdrop.setContentDescription("Cancel dictation");
        setContentView(backdrop);
        w.setLayout(-1,-1);
    }
    @Override protected void onResume(){
        super.onResume();
        if(!valid() || started) return;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            if(!requested){requested=true;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},4);}
            return;
        }
        started=true;
        speech=new Speech(this,new Speech.Listener(){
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
    private void complete(String reason){ if(valid()){endVoice();owner.voiceDone(reason);} }
    @Override protected void onStop(){ if(started) complete("Voice paused");super.onStop(); }
    @Override protected void onDestroy(){ complete("Voice paused");super.onDestroy(); }
}
