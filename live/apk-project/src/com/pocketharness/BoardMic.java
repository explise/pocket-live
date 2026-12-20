package com.pocketharness.live;

import android.media.*;
import android.os.SystemClock;
import org.vosk.Recognizer;
import org.json.JSONObject;

// A single recorder stays open between utterances so the first syllable of a new note isn't lost.
final class BoardMic {
    private final BoardActivity owner;
    private volatile boolean ended,finish;
    private final boolean diagram;
    BoardMic(BoardActivity a,boolean diagram){owner=a;this.diagram=diagram;}
    void start(){Offline.AUDIO.execute(this::capture);}
    void cancel(){ended=true;}
    void finish(){finish=true;}
    // Playback audio is available only to the restricted stop-command recognizer.
    // An epoch change also invalidates chunks already in flight on the UI thread.
    private volatile int epoch;
    private volatile ReplyEcho reference;
    void hold(boolean value){
        if(value!=((epoch&1)!=0))epoch++;
        if(!value)reference=null;
    }
    boolean held(){return (epoch&1)!=0;}
    private void deliver(int turn,Runnable r){post(()->{if(epoch==turn)r.run();});}
    private void post(Runnable r){owner.runOnUiThread(()->{if(!ended && owner.mic==this)r.run();});}
    private boolean allowMute;
    ReplyEcho startPlayback(String line){
        reference=new ReplyEcho();
        allowMute=!Sketch.words(line).contains("stop speaking");
        hold(true);return reference;
    }
    private static android.media.audiofx.AcousticEchoCanceler echoFilter(AudioRecord mic){
        android.media.audiofx.AcousticEchoCanceler effect=null;
        try{
            if(mic!=null && android.media.audiofx.AcousticEchoCanceler.isAvailable()){
                effect=android.media.audiofx.AcousticEchoCanceler.create(mic.getAudioSessionId());
                if(effect!=null)effect.setEnabled(true);
            }
        }catch(RuntimeException ignored){}
        return effect;
    }
    private void capture(){
        AudioRecord mic=null;
        android.media.audiofx.AcousticEchoCanceler echo=null;
        PlaybackCommands commands=null;
        try(Recognizer decoder=new Recognizer(Offline.speech(owner.getApplicationContext()),16000);
            BoardSpeech speech=diagram?new BoardSpeech(owner.getAssets()):null){
            if(ended)return;
            if(MicAvailability.busy(owner,null))throw new IllegalStateException();
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(64000,min));
            if(ended)return;
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            post(owner::ready);
            short[] data=new short[800];
            long end=SystemClock.elapsedRealtime()+180000,quiet=SystemClock.elapsedRealtime()+18000;
            long nextCheck=0;
            String last="";int seen=epoch,commandTurn=-1;
            while(!ended && !finish && SystemClock.elapsedRealtime()<Math.min(quiet,end)){
                long now=SystemClock.elapsedRealtime();
                if(now>=nextCheck){
                    if(MicAvailability.busy(owner,mic))throw new IllegalStateException();
                    nextCheck=now+500;
                }
                int turn=epoch;
                int n=mic.read(data,0,data.length);
                if(ended)return;
                if(n<=0)throw new IllegalStateException();
                if(turn!=epoch || (turn&1)!=0 || seen!=turn){
                    if(seen!=epoch){
                        decoder.reset();last="";seen=epoch;
                        if(speech!=null)speech.reset();
                        if(commands!=null){commands.close();commands=null;}
                    }
                    if(turn==epoch && (turn&1)!=0){
                        try{
                            if(commandTurn!=turn){
                                commandTurn=turn;
                                if(echo==null)echo=echoFilter(mic);
                                commands=new PlaybackCommands(Offline.speech(owner.getApplicationContext()));
                            }
                            if(commands!=null){
                                int command=commands.accept(data,n,reference);
                                if(command==PlaybackCommands.OFFLINE || command==PlaybackCommands.MUTE && allowMute){
                                    commands.close();commands=null;
                                    deliver(turn,()->owner.interruptSpeech(command));
                                }
                            }
                        }catch(Exception|LinkageError unavailable){
                            if(commands!=null){commands.close();commands=null;}
                        }
                    }
                    quiet=SystemClock.elapsedRealtime()+18000;
                    continue;
                }
                if(speech!=null)speech.add(data,n);
                boolean boundary=decoder.acceptWaveForm(data,n);
                String text=new JSONObject(boundary?decoder.getResult():decoder.getPartialResult())
                    .optString(boundary?"text":"partial").trim();
                if(text.isEmpty()){
                    if(boundary && speech!=null)speech.reset();
                    if(!last.isEmpty()){last="";deliver(turn,owner::discardPreview);}
                    continue;
                }
                if(!boundary && text.equals(last))continue;
                quiet=SystemClock.elapsedRealtime()+18000;
                last=boundary?"":text;
                if(boundary && BoardNotes.stop(text)){post(()->owner.finishSpeech(text));return;}
                if(boundary){
                    String finalText=speech==null?text:speech.refine(text);
                    if(MicAvailability.busy(owner,mic))throw new IllegalStateException();
                    deliver(turn,()->owner.commit(finalText));
                }else deliver(turn,()->owner.partial(text));
            }
            if(ended)return;
            if(MicAvailability.busy(owner,mic))throw new IllegalStateException();
            String rest=held() || seen!=epoch?"":new JSONObject(decoder.getFinalResult()).optString("text").trim();
            post(()->{
                if(BoardNotes.stop(rest)){owner.finishSpeech(rest);return;}
                if(!rest.isEmpty())owner.commit(rest);
                if(finish)owner.finishSpeech("done");else owner.pauseMic(null);
            });
        }catch(Exception|LinkageError e){post(()->owner.pauseMic("Microphone unavailable"));}
        finally{
            if(commands!=null)commands.close();
            if(echo!=null)echo.release();
            if(mic!=null)mic.release();
        }
    }
}
