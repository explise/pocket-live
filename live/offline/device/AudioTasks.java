package com.pocketharness.live;
import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

final class AudioTasks {
    private static EditText find(View view){
        if(view instanceof EditText)return (EditText)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                EditText child=find(group.getChildAt(i));
                if(child!=null)return child;
            }
        }
        return null;
    }
    static boolean run(Instrumentation test, Bundle checks){
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator required");
        Context ctx=test.getTargetContext();
        AudioManager audio=ctx.getSystemService(AudioManager.class);
        int music=AudioManager.STREAM_MUSIC, ring=AudioManager.STREAM_RING, alarm=AudioManager.STREAM_ALARM;
        int original=audio.getStreamVolume(music), max=audio.getStreamMaxVolume(music);
        int r=audio.getStreamVolume(ring),a=audio.getStreamVolume(alarm);
        if(original==0 || audio.isStreamMute(music) || audio.isVolumeFixed() || max<8)throw new IllegalStateException("Need adjustable, audible media");
        Activity activity=test.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        test.waitForIdleSync();
        EditText editor=find(activity.getWindow().getDecorView());
        boolean ok=true;
        int seed=Math.round(.4f*max), delta=Math.round(.2f*max);
        String[] tasks={"Mute","Mute the music","Can you mute my media volume please","Unmute","Unmute the audio",
            "Turn the music up","Raise the volume","Turn down the sound","Make it quieter","Lower the volume by twenty percent",
            "Increase media volume by 20%","Set volume to fifty percent","Turn the volume down to 20 percent",
            "Set media volume to 40 percent","Volume up","Volume down","Do not mute","Mute my microphone",
            "Mute notifications","Turn the ringer down","Set volume to 150 percent","Volume down then open Settings",
            "Mute for ten minutes","Do not unmute the music","Set volume to 90 percent actually cancel"};
        int[] targets={0,0,0,seed,seed,seed+1,seed+1,seed-1,seed-1,seed-delta,seed+delta,Math.round(.5f*max),
            delta,seed,seed+1,seed-1,seed,seed,seed,seed,seed,seed,seed,0,seed};
        try{
            int passed=0;
            for(int i=0;i<tasks.length;i++){
                String task=tasks[i];
                boolean muted=i==3||i==4||i==23;
                audio.setStreamVolume(music,i==13?seed+2:seed,0);
                if(muted)audio.adjustStreamVolume(music,AudioManager.ADJUST_MUTE,0);
                SystemClock.sleep(80);
                if(audio.isStreamMute(music)!=muted || audio.getStreamVolume(music)!=(muted?0:i==13?seed+2:seed))
                    throw new IllegalStateException("Could not prepare "+task);
                long t=SystemClock.elapsedRealtime();
                test.runOnMainSync(()->{editor.setText(task);editor.onEditorAction(EditorInfo.IME_ACTION_GO);});
                boolean[] ready={false};
                do {
                    SystemClock.sleep(12);
                    test.runOnMainSync(()->ready[0]=editor.isEnabled());
                }while(!ready[0] && SystemClock.elapsedRealtime()-t<4000);
                long elapsed=SystemClock.elapsedRealtime()-t;
                SystemClock.sleep(120);
                int actual=audio.getStreamVolume(music);
                boolean match=ready[0] && actual==targets[i] && audio.isStreamMute(music)==(actual==0)
                    && audio.getStreamVolume(ring)==r && audio.getStreamVolume(alarm)==a;
                Bundle row=new Bundle();
                row.putString("task",task+"|"+targets[i]+"|"+actual+"|"+match+"|"+elapsed);
                test.sendStatus(1,row);
                if(match)passed++;
                ok&=match;
            }
            checks.putInt("passed",passed);
            checks.putInt("total",tasks.length);
        }finally{
            audio.setStreamVolume(music,original,0);
            test.runOnMainSync(activity::finish);
        }
        return ok;
    }
}
