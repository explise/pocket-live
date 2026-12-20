#!/usr/bin/env bash
# Compile the real scheduler against a deterministic offline decoder. No APK, model,
# device, shared build directory or network service is involved in this check.
set -euo pipefail
cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
cat > "$work/AssetManager.java" <<'JAVA'
package android.content.res;
public final class AssetManager {
    public int calls;
    public String[] list(String path){calls++;return new String[]{"encoder.onnx"};}
}
JAVA
cat > "$work/StreamingCheck.java" <<'JAVA'
package com.pocketharness.live;
import android.content.res.AssetManager;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
final class Hybrid {static boolean sensitive(String text){return text.contains("sensitive");}}
final class VisualPlanner {
    static boolean offlineCommand(String text){return text.contains("offline");}
    static boolean screenDependent(String text){return text.contains("screen");}
}
final class Whisper {
    static int loaded;
    static volatile CountDownLatch started,release;
    Whisper(AssetManager assets){loaded++;}
    public void close(){}
    String run(short[] pcm,BooleanSupplier closed)throws InterruptedException {
        started.countDown();
        while(!release.await(5,TimeUnit.MILLISECONDS))if(closed.getAsBoolean())return "";
        return "Where would a noise filter go?";
    }
}
public class StreamingCheck {
    static final String BASE="where would a nice filter go";
    static void reset(){
        Whisper.started=new CountDownLatch(1);
        Whisper.release=new CountDownLatch(1);
    }
    public static void main(String[] args)throws Exception{
        try{
            AssetManager assets=new AssetManager();
            short[] pcm=new short[16000];
            Arrays.fill(pcm,0,4800,(short)800);
            assert StreamingWhisper.optional(null)==null;
            reset();
            StreamingWhisper.prepare(assets);
            try(StreamingWhisper s=StreamingWhisper.optional(assets)){
                s.advance(pcm,4800,4800);
                assert s.submitted==0;
                s.advance(pcm,6400,1600);
                assert Whisper.started.await(2,TimeUnit.SECONDS);
                long start=System.nanoTime();
                assert BASE.equals(s.finish(pcm,6400,BASE));
                long waited=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
                assert s.timeouts==1 && waited>=100 && waited<320:waited;
                assert BASE.equals(s.partial(BASE));
                System.out.println("Stalled decode fallback "+waited+" ms");
            }
            Whisper.release.countDown();
            reset();
            try(StreamingWhisper s=StreamingWhisper.optional(assets)){
                s.advance(pcm,4800,4800);
                assert BASE.equals(s.finish(pcm,4800,BASE)) && s.submitted==0;
                s.advance(pcm,6400,1600);
                assert Whisper.started.await(2,TimeUnit.SECONDS);
                Whisper.release.countDown();
                assert "where would a noise filter go".equals(s.finish(pcm,6400,BASE));
                assert s.completed==1 && s.timeouts==0;
                pcm[6400]=700;
                s.advance(pcm,7200,800);
                assert BASE.equals(s.finish(pcm,7200,BASE)) && s.submitted==1;
                assert assets.calls==1 && Whisper.loaded==1;
            }
            assert "stop sharing".equals(StreamingWhisper.select("stop sharing","start sharing"));
            assert BASE.equals(StreamingWhisper.select(BASE,"Where would a new filter go online?"));
            System.out.println("Warm reuse, cached assets, late frames, action guards and no end-only work passed");
            System.exit(0);
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
JAVA
javac --release 8 -d "$work" "$work"/{AssetManager,StreamingCheck}.java apk-project/src/com/pocketharness/{LiveRules,StreamingWhisper}.java
java -ea -cp "$work" com.pocketharness.live.StreamingCheck
