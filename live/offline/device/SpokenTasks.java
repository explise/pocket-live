package com.pocketharness.live;
import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;
import org.vosk.*;

final class SpokenTasks {
    static String recognize(SpeechStream r,short[] pcm)throws Exception{
        short[] chunk=new short[1600];
        for(int off=0;off<pcm.length;off+=chunk.length){
            int len=Math.min(chunk.length,pcm.length-off);
            System.arraycopy(pcm,off,chunk,0,len);
            if(r.accept(chunk,len))break;
        }
        return r.finish();
    }
    static void run(Instrumentation test,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator required");
        Context ctx=test.getTargetContext();
        AudioManager audio=ctx.getSystemService(AudioManager.class);
        int stream=AudioManager.STREAM_MUSIC,initial=audio.getStreamVolume(stream);
        int seed=Math.round(.4f*audio.getStreamMaxVolume(stream));
        if(initial==0 || audio.isVolumeFixed() || seed<2)throw new IllegalStateException("Need audible media");
        Model model=Offline.speech(ctx);
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(test.getContext().getAssets().open("spoken.dat")))){
            int count=in.readInt();
            for(int i=0;i<count;i++){
                int id=in.readInt();
                byte[] bytes=new byte[in.readInt()];
                in.readFully(bytes);
                short[] pcm=new short[bytes.length/2];
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
                long start=System.nanoTime();
                String transcript;
                try(SpeechStream r=new SpeechStream(model)){
                    transcript=recognize(r,pcm);
                }
                long ms=(System.nanoTime()-start)/1000000;
                PhoneCommand command=PhoneCommand.parse(transcript,Calendar.getInstance());
                String kind=command==null?"none":command.kind;
                audio.setStreamVolume(stream,seed,0);
                if(audio.getStreamVolume(stream)!=seed)throw new IllegalStateException("seed");
                if(kind.matches("up|down|volume|increase|decrease|mute|unmute")){
                    test.runOnMainSync(()->PhoneActions.run(ctx,command));
                    SystemClock.sleep(80);
                }
                Bundle row=new Bundle();
                row.putString("clip",id+"|"+seed+"|"+audio.getStreamVolume(stream)+"|"+kind+"|"+ms+"|"+transcript);
                test.sendStatus(1,row);
            }
            checks.putInt("clips",count);
        }finally{audio.setStreamVolume(stream,initial,0);}
    }
}
