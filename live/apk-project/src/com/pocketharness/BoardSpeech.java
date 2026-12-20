package com.pocketharness.live;

import android.content.res.AssetManager;
import java.util.Arrays;
import java.util.concurrent.*;

/** Vosk controls endpointing. A second local decoder may refine a completed diagram phrase. */
final class BoardSpeech implements AutoCloseable {
    private final short[] buffer=new short[160000];
    private int count;
    private boolean overflow;
    private int late,quiet,voiced;
    private Future<String> pending;
    private boolean disabled;
    int completed,timeouts,early;
    private void discard(){
        if(pending!=null){pending.cancel(false);pending=null;}
    }
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private final Future<Whisper> model;
    BoardSpeech(AssetManager assets){
        model=WORK.submit(()->{
            if(!Arrays.asList(assets.list("")).contains("encoder.onnx"))return null;
            return new Whisper(assets);
        });
    }
    void add(short[] data,int n){
        if(overflow || disabled)return;
        if(count+n>buffer.length){overflow=true;return;}
        System.arraycopy(data,0,buffer,count,n);count+=n;
        int peak=0;
        for(int i=0;i<n;i++)peak=Math.max(peak,Math.abs((int)data[i]));
        if(peak>=128){
            voiced+=n;quiet=0;
            discard();
        }else quiet+=n;
        // Start during the endpoint detector's silence. New speech invalidates the draft.
        if(quiet>=3200 && voiced>=3200 && pending==null && model.isDone()){
            schedule();
            if(pending!=null)early++;
        }
    }
    private void schedule(){
        if(disabled || overflow || pending!=null || !model.isDone())return;
        try{
            if(!ready()){disabled=true;return;}
            short[] audio=clip();
            if(audio!=null)pending=WORK.submit(()->model.get().run(audio));
        }catch(Exception|LinkageError failure){disabled=true;}
    }
    void reset(){discard();count=0;quiet=0;voiced=0;overflow=false;}
    short[] clip(){
        if(overflow)return null;
        int start=0,end=count;
        while(start<end && Math.abs((int)buffer[start])<128)start++;
        while(end>start && Math.abs((int)buffer[end-1])<128)end--;
        if(end-start<3200)return null;
        return Arrays.copyOfRange(buffer,Math.max(0,start-1600),Math.min(count,end+4000));
    }
    static boolean immediate(String s){
        return s.isEmpty() || VisualPlanner.offlineCommand(s) || BoardNotes.draftSelection(s)!=null || BoardNotes.stop(s) || Sketch.stopSharing(s) || Hybrid.sensitive(s)
            || Sketch.drawingMode(s) || s.matches("share (?:my )?narration|undo|undo that|scratch that|on do that|skip it|clear highlights")
            || SketchQuery.voiceCommand(s)!=0 || DiagramTour.command(s)!=DiagramTour.Command.NONE;
    }
    static String select(String first,String alternate){
        if(first.matches("go off ?lines?"))return "go offline";
        if(immediate(first))return first;
        String second=Sketch.words(alternate);
        if(second.isEmpty() || second.equals(first) || second.length()>first.length()*2+8 ||
            second.length()*2+8<first.length() || second.matches(".*[\\p{Cc}\\p{Cf}].*"))return first;
        // A second decoder may veto sharing, but may never enable it, export, or invent an edit.
        if(VisualPlanner.offlineCommand(second) || Sketch.stopSharing(second) || Hybrid.sensitive(second))return "go offline";
        if(BoardNotes.draftSelection(second)!=null)return first;
        if(second.matches(".*\\b(?:share|export|save|deep ?seek|delete|remove|undo|done|finish|stop)\\b.*") ||
            Sketch.drawingMode(second) || BoardNotes.stop(second) || SketchQuery.voiceCommand(second)!=0 ||
            DiagramTour.command(second)!=DiagramTour.Command.NONE)return first;
        String[] a=first.split(" "),b=second.split(" ");
        if(Math.abs(a.length-b.length)>2 || b.length<2)return first;
        int same=0;
        for(String word:b)for(String prior:a)if(word.equals(prior)){same++;break;}
        if(same*2<b.length || !a[0].equals(b[0]))return first;
        if(second.matches(".*\\b(?:add|put|place|insert|reverse|rename|move|disconnect|connect|replace)\\b.*")
            && !SketchQuery.conversational(first) && !first.matches(".*\\b(?:add|added|put|place|insert|reverse|rename|move|disconnect|connect|replace)\\b.*"))return first;
        if(SketchQuery.accept(second) && !SketchQuery.accept(first))return first;
        return second;
    }
    boolean ready()throws Exception{return model.get()!=null;}
    String refine(String first){
        try{
            if(first.matches("go off ?lines?"))return "go offline";
            if(disabled || overflow || immediate(first))return first;
            schedule();
            if(pending==null)return first;
            try{
                // After repeated slow decodes, only use work already finished during silence.
                String second=pending.get(late>=3?0:480,TimeUnit.MILLISECONDS);
                completed++;late=0;
                return select(first,second);
            }catch(TimeoutException timeout){timeouts++;late++;return first;}
        }catch(Exception|LinkageError e){disabled=true;return first;}
        finally{reset();}
    }
    public void close(){
        reset();Arrays.fill(buffer,(short)0);
        WORK.execute(()->{try{if(ready())model.get().close();}catch(Exception|LinkageError ignored){}});
    }
}
