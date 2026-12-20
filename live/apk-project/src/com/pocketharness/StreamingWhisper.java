package com.pocketharness.live;

import android.content.res.AssetManager;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.regex.Pattern;

/**
 * Optional local Whisper prefix decoding. Vosk owns the microphone endpoint.
 * Every pass sees the entire utterance so far. Never act on a prefix, never
 * merge turns, and never let a slow decode hold up audio capture.
 */
final class StreamingWhisper implements AutoCloseable {
    private static final int RATE=16000;
    private static final int QUIET=RATE/10;
    static final long FINAL_WAIT_MS=120;
    private static final ScheduledThreadPoolExecutor WORK=new ScheduledThreadPoolExecutor(1);
    static {WORK.setRemoveOnCancelPolicy(true);}
    // Model and expiry are accessed only by WORK. The mel calculator is stateful.
    private static Whisper model;
    private static ScheduledFuture<?> expiry;
    private static volatile boolean unavailable;
    private static void expireLater(){
        if(expiry!=null)expiry.cancel(false);
        expiry=WORK.schedule(()->{
            try{if(model!=null)model.close();}catch(Exception|LinkageError ignored){}
            model=null;expiry=null;
        },30,TimeUnit.SECONDS);
    }
    private static void warm(AssetManager assets){
        if(unavailable)return;
        try{
            if(model==null)model=new Whisper(assets);
            expireLater();
        }catch(Exception|LinkageError|OutOfMemoryError failure){unavailable=true;}
    }
    // The packaged assets do not change during the lifetime of this process.
    private static volatile Boolean packaged;
    private static boolean present(AssetManager assets){
        if(assets==null || unavailable)return false;
        Boolean found=packaged;
        if(found!=null)return found;
        try{
            boolean exists=Arrays.asList(assets.list("")).contains("encoder.onnx");
            packaged=exists;
            return exists;
        }catch(Exception|LinkageError ignored){return false;}
    }
    static void prepare(AssetManager assets){
        if(present(assets))WORK.execute(()->warm(assets));
    }
    static StreamingWhisper optional(AssetManager assets){
        return present(assets)?new StreamingWhisper(assets):null;
    }

    private final AssetManager assets;
    private volatile boolean closed,decoding;
    private volatile Future<String> pending;
    private int voiced,latestVoice,covered,submittedAt;
    private String preview="";
    int submitted,completed,timeouts;
    private StreamingWhisper(AssetManager assets){
        this.assets=assets;

    }
    private void submit(short[] history,int n){
        if(closed || unavailable || voiced<RATE/5 || latestVoice<=covered)return;
        Future<String> old=pending;
        if(old!=null && !old.isDone())return;
        short[] snapshot=Arrays.copyOf(history,n);
        covered=latestVoice;submittedAt=n;submitted++;
        pending=WORK.submit(()->{
            try{
                if(closed || unavailable)return "";
                if(model==null)warm(assets);
                if(closed || model==null)return "";
                expireLater();
                decoding=true;
                return model.run(snapshot,()->closed);
            }catch(Exception|LinkageError|OutOfMemoryError failure){
                unavailable=true;
                return "";
            }finally{decoding=false;Arrays.fill(snapshot,(short)0);}
        });
        if(closed)pending.cancel(false);
    }

    // Called from the audio thread after appending the latest PCM chunk.
    void advance(short[] history,int n,int added){
        if(closed || unavailable)return;
        for(int i=n-added;i<n;i++){
            if(Math.abs((int)history[i])>=128){
                voiced+=added;latestVoice=n;break;
            }
        }
        // Decode during likely endpoint silence or once per second during long speech.
        if(n-latestVoice>=QUIET || n-submittedAt>=RATE){
            harvest();
            submit(history,n);
        }
    }

    private void harvest(){
        Future<String> pass=pending;
        if(pass==null || !pass.isDone())return;
        pending=null;
        try{
            preview=pass.get();
            if(!preview.isEmpty())completed++;
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(ExecutionException|CancellationException ignored){preview="";}
    }
    String partial(String vosk){
        if(closed || unavailable)return vosk;
        harvest();
        return covered==latestVoice && pending==null?select(vosk,preview):vosk;
    }
    String finish(short[] history,int n,String vosk){
        if(closed || unavailable || !eligible(vosk))return vosk;
        harvest();
        // No new work at the endpoint. Only an already-running decode that covers
        // the last voiced frame can improve the response within the latency budget.
        if(covered!=latestVoice || covered==0)return vosk;
        Future<String> pass=pending;
        if(pass!=null){
            if(!decoding && !pass.isDone())return vosk;
            try{
                pass.get(FINAL_WAIT_MS,TimeUnit.MILLISECONDS);
                harvest();
            }catch(TimeoutException e){timeouts++;close();return vosk;}
            catch(InterruptedException e){Thread.currentThread().interrupt();return vosk;}
            catch(ExecutionException|CancellationException e){return vosk;}
        }
        return closed?vosk:select(vosk,preview);
    }
    @Override public void close(){
        closed=true;
        Future<String> pass=pending;
        if(pass!=null)pass.cancel(false);
        preview="";
    }

    // Never replace an executable command, recipient, number, negation, consent
    // decision or screen-sharing boundary with words from a second model.
    private static final Pattern QUESTION=Pattern.compile(
        "^(?:what|where|when|which|why|who|how|does|is|are) [a-z ]{3,220}$");
    private static final Pattern PROTECTED=Pattern.compile(
        "\\b(?:open|close|send|click|tap|press|set|type|write|draft|email|mail|delete|remove|buy|pay|"
        +"allow|enable|disable|turn|save|move|edit|change|replace|cancel|undo|clear|stop|start|share|"
        +"sharing|online|offline|cloud|deepseek|private|secret|password|code|pin|address|number|"
        +"call|dial|text|export|accept|confirm|approve|submit|agree|decline|reject|skip|do|never|"
        +"not|no|none|without|except|and|then|or|zero|one|two|three|four|five|six|seven|eight|nine|"
        +"paying|payment|transfer|bank|lower|higher|cheaper|cheapest|faster|slower|larger|smaller|"
        +"early|late|earlier|later|earliest|latest|shortest|longest|up|down|left|right|"
        +"ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|"
        +"twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|thousand|million|"
        +"first|second|third|fourth|fifth|last|more|less|before|after)\\b");
    private static boolean eligible(String words){
        return QUESTION.matcher(words).matches() && !PROTECTED.matcher(words).find()
            && !Hybrid.sensitive(words) && !LiveRules.cancelled(words)
            && !VisualPlanner.offlineCommand(words);
    }
    static String select(String first,String second){
        if(second==null || second.isEmpty() || !eligible(first))return first;
        String alternate=second.trim().toLowerCase(Locale.US).replaceFirst("[.?!]$","").replaceAll(" +"," ");
        if(first.equals(alternate) || !eligible(alternate) ||
                VisualPlanner.screenDependent(first)!=VisualPlanner.screenDependent(alternate))return first;
        String[] a=first.split(" "),b=alternate.split(" ");
        if(a.length<4 || a.length!=b.length || !a[0].equals(b[0]) || !a[1].equals(b[1]))return first;
        int changes=0;
        for(int i=2;i<a.length;i++){
            if(a[i].equals(b[i]))continue;
            // Only close word substitutions. Never accept a wholly different phrase.
            if(++changes>1 || a[i].length()<3 || b[i].length()<3 ||
                    a[i].charAt(0)!=b[i].charAt(0) || Math.abs(a[i].length()-b[i].length())>2)return first;
        }
        return alternate;
    }
}
