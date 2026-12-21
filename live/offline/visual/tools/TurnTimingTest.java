package com.pocketharness.live;

import java.util.*;
import static com.pocketharness.live.TurnTiming.*;

public final class TurnTimingTest {
    static final class Fake implements Clock {
        long now = 200000000L;
        public long nanos() { return now; }
        void tick(int ms) { now += ms * 1000000L; }
    }
    static volatile int bytes;
    static long benchmark(boolean enabled,int n) {
        TurnTiming.setSink(enabled ? line -> bytes += line.length() : null);
        long start = System.nanoTime();
        for (int i=0;i<n;i++) {
            TurnTiming t = begin(Input.TYPED,Mode.SCRIPTED,Phase.SUBMIT);
            t.mark(Phase.OBSERVED);
            t.request(null);
            t.mark(Phase.FIRST_TOKEN);
            t.mark(Phase.DECISION);
            t.mark(Phase.ACTION);
            t.mark(Phase.VERIFIED);
            t.finish(Outcome.SUCCESS);
        }
        TurnTiming.setSink(null);
        return (System.nanoTime()-start)/n;
    }

    public static void main(String[] args) {
        assert begin(Input.AUDIO,Mode.LIVE,Phase.START)==OFF;
        Fake dispatchClock=new Fake();
        List<String> dispatches=new ArrayList<>();
        TurnTiming trial=new TurnTiming(Input.TYPED,Mode.LOCAL,Phase.SUBMIT,dispatchClock,dispatches::add);
        trial.dispatched("tap",false);
        trial.dispatched("wait",true);
        dispatchClock.tick(7);
        trial.dispatched("tap",true);
        trial.finish(Outcome.UNVERIFIED);
        trial.dispatched("back",true);
        String row=dispatches.get(0);
        assert row.contains("[\"ACTION\",7000000]") && row.indexOf("ACTION")==row.lastIndexOf("ACTION");
        assert !row.contains("[\"VERIFIED\"");
        List<String> local = new ArrayList<>();
        setSink(local::add);
        try {
            TurnTiming audio = submitted(true, Mode.LOCAL, System.nanoTime());
            audio.finish(Outcome.UNVERIFIED);
            audio.finish(Outcome.SUCCESS);
            submitted(false, Mode.LOCAL, System.nanoTime()).finish(Outcome.FAILED);
            assert local.size() == 2;
            assert local.get(0).contains("\"AUDIO\"") && local.get(0).contains("\"START\"");
            assert !local.get(0).contains("SPEECH_END") && local.get(0).contains("UNVERIFIED");
            assert local.get(1).contains("\"TYPED\"") && local.get(1).contains("\"SUBMIT\"");
            assert local.get(1).contains("\"FAILED\"");
            for (String line : local) assert line.contains("\"LOCAL\"");
        } finally {
            setSink(null);
        }
        String[] seeds={"secret-prompt","private-answer","data:image/jpeg;base64,xyz","key-12345",
            "test@example.invalid","555-0100","private-name","private-address","private-url","private-window"};
        List<String> lines=new ArrayList<>();
        for(int i=0;i<30;i++){
            Fake f=new Fake();
            Input input=i%2==0?Input.TYPED:Input.AUDIO;
            Mode mode=i%4<2?Mode.SCRIPTED:Mode.LIVE;
            Phase initial=input==Input.AUDIO?Phase.SPEECH_END:Phase.SUBMIT;
            TurnTiming t=new TurnTiming(input,mode,initial,f,lines::add);
            String seed=seeds[i%10];
            f.tick(i+1);t.mark(Phase.OBSERVED);
            f.tick(2);t.request(i<20?seed:"deepseek-chat");
            Outcome outcome=Outcome.values()[i%3];
            if(outcome!=Outcome.CANCELLED){
                f.tick(3);t.mark(Phase.FIRST_TOKEN);t.mark(Phase.FIRST_TOKEN);
                Map<String,Object> usage=new HashMap<>();
                usage.put("prompt_tokens",seed);
                usage.put(seed,seed);
                if(i%2==0){
                    usage.put("completion_tokens",7);
                    usage.put("prompt_tokens_details",Collections.singletonMap("cached_tokens",0));
                }
                t.usage(usage);
            }
            if(outcome==Outcome.SUCCESS){
                f.tick(4);t.mark(Phase.DECISION);
                f.tick(5);t.mark(Phase.ACTION);
                f.tick(6);t.mark(Phase.VERIFIED);
            }
            f.tick(7);t.finish(outcome);t.finish(Outcome.FAILED);
            assert lines.size()==i+1;
            String line=lines.get(i);
            assert !line.contains(seed) && !line.contains("promptTokens");
            assert line.contains("deepseek-chat")== (i>=20);
            assert line.contains("\"cacheHitTokens\":0")== (i%2==0 && outcome!=Outcome.CANCELLED);
            assert line.contains("\"completionTokens\":7")== (i%2==0 && outcome!=Outcome.CANCELLED);
            String expected="[\""+initial+"\",0],[\"OBSERVED\","+(i+1)+"000000],[\"REQUEST\","+(i+3)+"000000";
            assert line.contains(expected);
            assert line.contains("FIRST_TOKEN")== (outcome!=Outcome.CANCELLED);
            assert line.indexOf("FIRST_TOKEN")==line.lastIndexOf("FIRST_TOKEN");
            if(outcome!=Outcome.CANCELLED)assert line.contains("[\"FIRST_TOKEN\","+(i+6)+"000000]");
            if(outcome==Outcome.SUCCESS)assert line.contains("[\"DECISION\","+(i+10)+"000000],[\"ACTION\","+(i+15)+"000000],[\"VERIFIED\","+(i+21)+"000000]");
            int ms=i+(outcome==Outcome.SUCCESS?28:outcome==Outcome.TIMEOUT?13:10);
            assert line.contains("\"outcome\":\""+outcome+"\",\"elapsedNs\":"+ms+"000000,");
            if(args.length>0 && args[0].equals("--json"))System.out.println(line);
        }
        setSink(line->{throw new IllegalStateException();});
        begin(Input.TYPED,Mode.LOCAL,Phase.SUBMIT).finish(Outcome.FAILED);
        setSink(null);
        System.err.println("30 timing cases and 10 privacy seeds passed");
        if(args.length>0 && args[0].equals("--json")){
            benchmark(false,5000);benchmark(true,5000);
            long off=benchmark(false,50000),on=benchmark(true,50000);
            System.err.println("ns/turn off="+off+" on="+on+" delta="+(on-off));
        }
    }
}
