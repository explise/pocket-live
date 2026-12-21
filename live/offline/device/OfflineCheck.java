package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.Calendar;

/** In-process Android smoke tests. No microphone, live clock changes or external intents. */
public class OfflineCheck extends Instrumentation {
    private void exportChecks(Context ctx,Bundle checks)throws Exception{
        SharedPreferences local=ctx.getSharedPreferences("whiteboards",0);
        if(!Build.HARDWARE.matches("ranchu|goldfish") || !local.getAll().isEmpty())
            throw new IllegalStateException("Empty emulator required");
        for(String line:new String[]{"do not export this diagram","export this diagram later","save this diagram","share this diagram"})
            if(DiagramExport.requested(line))throw new AssertionError(line);
        String graph;
        try(java.io.BufferedReader file=new java.io.BufferedReader(new java.io.InputStreamReader(getContext().getAssets().open("export.json")))){
            graph=file.readLine();
        }
        String board=new org.json.JSONObject().put("diagram",new org.json.JSONObject(graph))
            .put("notes",new org.json.JSONArray().put("PRIVATE_TRANSCRIPT_DO_NOT_EXPORT").put("The customer picks up lunch."))
            .put("title","Lunch rush").toString();
        Sketch loop=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model sends actions to the computer").apply("the computer sends feedback to the model");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(ctx.getExternalFilesDir(null),"feedback.excalidraw"))){
            out.write(ExcalidrawScene.bytes(loop));
        }
        checks.putString("feedbackGraph",SketchCodec.encode(loop).toString());
        local.edit().putString("latest","board-export").putString("board-export",board).commit();
        BoardActivity a=openBoard("show my notes",false);
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("export62.dat"))){
            for(int i=0;i<6;i++){
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                StringBuilder text=new StringBuilder();
                try(org.vosk.Recognizer r=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int offset=0;offset<pcm.length;offset+=3200){
                        int n=Math.min(3200,pcm.length-offset);
                        if(r.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,offset,offset+n),n))
                            text.append(new org.json.JSONObject(r.getResult()).optString("text"));
                    }
                    text.append(new org.json.JSONObject(r.getFinalResult()).optString("text"));
                }
                String line=text.toString();
                if(!DiagramExport.requested(line))throw new AssertionError(line);
                checks.putString("exportVoice"+i,line);
                if(i<2){
                    runOnMainSync(()->a.commit(line));Thread.sleep(1000);
                    boardShot("export62_"+i);
                }
            }
            if(!board.equals(local.getString("board-export",null)))throw new AssertionError("Board changed");
        }finally{runOnMainSync(a::finish);}
    }
    private void diagramChecks(Context ctx,Bundle checks)throws Exception{
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model sends actions to the computer").apply("the computer sends feedback to the model");
        Sketch saved=SketchCodec.read(new org.json.JSONObject(SketchCodec.encode(g).toString()));
        if(!g.labels.equals(saved.labels) || g.edges()!=saved.edges() || g.focus!=saved.focus)throw new AssertionError("diagram roundtrip");
        for(String bad:new String[]{"{\"nodes\":[\"A\"],\"edges\":[[0,1]]}","{\"nodes\":[\"A\",\"a\"],\"edges\":[]}","{\"nodes\":[\"A\"],\"edges\":[[0,0]]}","{\"nodes\":[\"A\",\"B\"],\"edges\":[[0,1.5]]}"}){
            try{SketchCodec.read(new org.json.JSONObject(bad));throw new AssertionError("Invalid graph");}catch(org.json.JSONException expected){}
        }
        if(!Hybrid.diagramAllowed("actually instead of a text the customer gets a buzzer") ||
            Hybrid.allowed("actually instead of a text the customer gets a buzzer") ||
            Hybrid.diagramAllowed("stop sharing") || Hybrid.diagramAllowed("my password is red") ||
            Hybrid.diagramAllowed("please go offline") || Hybrid.diagramAllowed("don't share this"))
            throw new AssertionError("diagram consent boundary");
        checks.putBoolean("diagramBoundaries",true);
        checks.putBoolean("diagramRoundTrip",true);
        if(java.util.Arrays.asList(getContext().getAssets().list("")).contains("export.json"))exportChecks(ctx,checks);
        if(java.util.Arrays.asList(getContext().getAssets().list("")).contains("cafe.txt")){
            SharedPreferences local=ctx.getSharedPreferences("whiteboards",0);
            String id=local.getString("latest",null);
            if(id==null)throw new AssertionError("Missing café board");
            Sketch g2=SketchCodec.read(new org.json.JSONObject(local.getString(id,"{}")).getJSONObject("diagram"));
            checks.putString("cafeDiagram",SketchCodec.encode(g2).toString());
            String names=g2.labels.toString().toLowerCase(java.util.Locale.US);
            if(!names.contains("buzz") || names.contains("attack") || names.contains("text message") || g2.edges()<4)
                throw new AssertionError("Missing revision");
            BoardActivity restored=openBoard("show my notes",false);
            boardShot("restored59");
            runOnMainSync(restored::finish);
        }
        checks.putBoolean("invalidGraphsRejected",true);
        if(!java.util.Arrays.asList(getContext().getAssets().list("")).contains("diagrams.json"))return;
        java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(getContext().getAssets().open("diagrams.json"),"UTF-8"));
        org.json.JSONArray responses=new org.json.JSONArray(reader.readLine());reader.close();
        for(int i=0;i<responses.length();i++){
            Sketch reply=SketchCodec.read(responses.getJSONObject(i));
            if(reply.labels.size()<2 || reply.edges()==0)throw new AssertionError("Missing diagram");
        }
        checks.putInt("parsedModelGraphs",responses.length());
        SharedPreferences prefs=ctx.getSharedPreferences("whiteboards",0);
        String last=prefs.getString("latest",null);
        if(last==null)throw new AssertionError("no board");
        Sketch recorded=SketchCodec.read(new org.json.JSONObject(prefs.getString(last,"{}")).getJSONObject("diagram"));
        checks.putString("speechDiagram",SketchCodec.encode(recorded).toString());
        if(recorded.edges()!=8 || recorded.find("phone")<0 || recorded.find("computer")>=0)throw new AssertionError("bad recorded graph");
        BoardActivity a=openBoard("show my notes",false);
        boardShot("restored58");
        runOnMainSync(a::finish);
    }
    private BoardActivity openBoard(String command,boolean spoken)throws Exception{
        ActivityMonitor monitor=addMonitor(BoardActivity.class.getName(),null,false);
        try{
            runOnMainSync(()->{
                if(!BoardActivity.launch(getTargetContext(),command,spoken))throw new AssertionError(command);
            });
            BoardActivity a=(BoardActivity)waitForMonitorWithTimeout(monitor,5000);
            if(a==null)throw new AssertionError("No activity "+command);
            waitForIdleSync();
            return a;
        }finally{removeMonitor(monitor);}
    }
    private void boardShot(String name)throws Exception{
        waitForIdleSync();Thread.sleep(480);
        android.graphics.Bitmap shot=getUiAutomation().takeScreenshot();
        try(java.io.FileOutputStream sink=new java.io.FileOutputStream(new java.io.File(getTargetContext().getExternalFilesDir(null),name+".png"))){
            shot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,sink);
        }
        shot.recycle();
    }
    private void boards(Bundle checks)throws Exception{
        if(!android.os.Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator required");
        SharedPreferences prefs=getTargetContext().getSharedPreferences("whiteboards",0);
        if(!prefs.getAll().isEmpty())throw new IllegalStateException("Fresh emulator required");
        BoardActivity a=openBoard("create a board called weekend plans",true);
        runOnMainSync(()->{a.commit("buy train tickets");a.finish();});waitForIdleSync();
        String first=prefs.getString("latest",null);
        BoardActivity b=openBoard("start a new whiteboard called weekend plans",true);
        runOnMainSync(()->{b.commit("book the cabin");b.finish();});waitForIdleSync();
        String second=prefs.getString("latest",null),original=prefs.getString(second,"");
        if(first.equals(second))throw new AssertionError("overwrote first board");
        BoardActivity c=openBoard("resume my weekend plans board",true);
        boardShot("which56");
        runOnMainSync(()->c.commit("number five"));
        if(prefs.getAll().size()!=3)throw new AssertionError("bad choice created a board");
        runOnMainSync(()->{c.commit("the second one");c.commit("pack a raincoat");});
        boardShot("resume56");
        if(!prefs.getString(first,"").contains("Pack a raincoat") || !prefs.getString(second,"").equals(original))throw new AssertionError("wrong board");
        runOnMainSync(c::finish);waitForIdleSync();
        BoardActivity d=openBoard("show my garden board",false);
        if(d.mic!=null)throw new AssertionError("typed search opened mic");
        boardShot("missing56");
        runOnMainSync(()->{d.commit("weekend plans");d.commit("number one");});
        boardShot("show56");
        if(d.mic!=null || prefs.getAll().size()!=3 || !prefs.getString(second,"").equals(original))throw new AssertionError("unexpected edits");
        runOnMainSync(d::finish);
        checks.putBoolean("duplicateResume",true);
        checks.putBoolean("missingRetry",true);
    }
    private void assertBoard(SharedPreferences data,String id,String labels,int notes)throws Exception{
        org.json.JSONObject board=new org.json.JSONObject(data.getString(id,"{}"));
        Sketch g=SketchCodec.read(board.getJSONObject("diagram"));
        if(!g.labels.toString().equals(labels) || board.getJSONArray("notes").length()!=notes)
            throw new AssertionError(labels+" expected, got "+board);
        for(int i=1;i<g.labels.size();i++)if(!g.links[i-1][i])throw new AssertionError("Missing link "+i);
    }
    private void mixedAudio(Context ctx,SharedPreferences data,Bundle checks)throws Exception{
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("mixed63.dat"))){
            for(int voice=0;voice<3;voice++){
                java.util.List<String> lines=new java.util.ArrayList<>();
                try(org.vosk.Recognizer decoder=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int i=0;i<8;i++){
                        byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                        for(int offset=0;offset<pcm.length;offset+=3200){
                            int n=Math.min(3200,pcm.length-offset);
                            if(decoder.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,offset,offset+n),n)){
                                String line=new org.json.JSONObject(decoder.getResult()).optString("text").trim();
                                if(!line.isEmpty())lines.add(line);
                            }
                        }
                    }
                    String rest=new org.json.JSONObject(decoder.getFinalResult()).optString("text").trim();
                    if(!rest.isEmpty())lines.add(rest);
                }
                checks.putString("audio"+voice,lines.toString());
                if(lines.size()!=8 || !BoardNotes.finishBoard(lines.get(7)) || SketchEdit.parse(new Sketch(),lines.get(5))==null)
                    throw new AssertionError(lines.toString());
                BoardActivity a=openBoard("start a diagram",true);
                String id=data.getString("latest",null);
                runOnMainSync(()->{
                    a.commit("draw with deep seek");a.commit("share narration");
                    for(String line:lines)if(BoardNotes.stop(line))a.finishSpeech(line);else a.commit(line);
                });
                Thread.sleep(4000);waitForIdleSync();
                assertBoard(data,id,"[Counter, Grill, "+BoardNotes.clean(lines.get(4))+"]",5);
                runOnMainSync(a::finish);waitForIdleSync();
            }
        }
    }
    private void directTurns(SharedPreferences data,Bundle checks)throws Exception{
        BoardActivity a=openBoard("start a diagram",true);
        String id=data.getString("latest",null);
        runOnMainSync(()->{a.commit("draw with deep seek");a.commit("share narration");});
        String[] lines={"The user sends audio and video to the model","The model produces text and actions",
            "Actions go to the phone","The phone sends feedback to the model"};
        int[] edges={4,6,7,9};
        for(int i=0;i<4;i++){
            String line=lines[i];
            long[] elapsed=new long[1];
            runOnMainSync(()->{
                long t=System.nanoTime();a.commit(line);
                elapsed[0]=(System.nanoTime()-t)/1000;
            });
            Sketch g=SketchCodec.read(new org.json.JSONObject(data.getString(id,"{}")).getJSONObject("diagram"));
            if(g.edges()!=edges[i])throw new AssertionError("not immediate "+line+g.labels);
            checks.putLong("commitUs"+i,elapsed[0]);
            checks.putString("graph"+i,SketchCodec.encode(g).toString());
            waitForIdleSync();Thread.sleep(430);
        }
        boardShot("direct64");
        String[] changes={"Sometimes the user wants a human to check the actions before the phone gets them",
            "Actually make that check required for every action"};
        for(int i=0;i<2;i++){
            String line=changes[i];
            runOnMainSync(()->a.commit(line));Thread.sleep(1750);waitForIdleSync();
            Sketch g=SketchCodec.read(new org.json.JSONObject(data.getString(id,"{}")).getJSONObject("diagram"));
            if(g.labels.size()!=9 || g.edges()!=11-i || !g.links[5][8] || !g.links[8][6] ||
                !g.links[7][2] || g.links[5][6]!=(i==0))throw new AssertionError("review "+i+g.labels);
            checks.putString("review"+i,SketchCodec.encode(g).toString());
            boardShot(i==0?"optional64":"required64");
        }
        runOnMainSync(()->{a.commit("undo");a.commit("undo");});
        runOnMainSync(()->{a.commit("undo");a.finishSpeech("done");a.finish();});
        if(SketchCodec.read(new org.json.JSONObject(data.getString(id,"{}")).getJSONObject("diagram")).edges()!=7)
            throw new AssertionError("Undo");
        waitForIdleSync();
        BoardActivity b=openBoard("start a diagram",true);
        String key=data.getString("latest",null);
        runOnMainSync(()->{
            b.commit("draw with deep seek");b.commit("share narration");
            b.commit("orders");b.commit("orders go to kitchen");b.commit("rename kitchen to grill");
            b.commit("grill produces lunch");b.finishSpeech("done");
        });
        Thread.sleep(2100);waitForIdleSync();
        assertBoard(data,key,"[Orders, Grill, Lunch]",4);
        checks.putBoolean("queuedLocalAfterRemote",true);
        runOnMainSync(b::finish);
    }
    private void mixedTurns(SharedPreferences data,Bundle checks)throws Exception{
        for(String scenario:new String[]{"mixed","choose","sensitive","history"}){
            BoardActivity a=openBoard("start a diagram",true);
            String id=data.getString("latest",null);
            runOnMainSync(()->{
                a.commit("draw with deep seek");a.commit("share narration");
                if(scenario.equals("choose")){
                    a.commit("online order");a.commit("phone order");
                    a.commit("rename order to counter");a.commit("pickup");
                    return;
                }
                a.commit("orders");
                a.commit(scenario.equals("sensitive")?"rename orders to secret":"rename orders to counter");
                a.commit("kitchen");
                if(!scenario.equals("sensitive")){
                    a.commit("rename kitchen to grill");a.commit("pickup");
                    a.commit("rename pickup to delivery");a.commit("undo that");
                }
                if(!scenario.equals("history"))a.finishSpeech("done");
            });
            if(scenario.equals("choose")){
                Thread.sleep(3200);waitForIdleSync();
                assertBoard(data,id,"[Online order, Phone order]",3);
                boardShot("queuedChoice63");
                runOnMainSync(()->{a.commit("the phone one");a.finishSpeech("done");});
                Thread.sleep(1600);waitForIdleSync();
                assertBoard(data,id,"[Online order, Counter, Pickup]",4);
            }else if(scenario.equals("sensitive")){
                Thread.sleep(2500);waitForIdleSync();
                assertBoard(data,id,"[Secret]",3);
            }else{
                Thread.sleep(3900);waitForIdleSync();
                assertBoard(data,id,"[Counter, Grill, Pickup]",5);
                String notes=new org.json.JSONObject(data.getString(id,"{}")).getJSONArray("notes").toString();
                if(!notes.equalsIgnoreCase("[\"orders\",\"rename orders to counter\",\"kitchen\",\"rename kitchen to grill\",\"pickup\"]"))
                    throw new AssertionError(notes);
                if(scenario.equals("history")){
                    int left=5;
                    for(String expected:new String[]{"[Counter, Grill]","[Counter, Kitchen]","[Counter]","[Orders]","[]"}){
                        runOnMainSync(()->a.commit("undo"));assertBoard(data,id,expected,--left);
                    }
                }else boardShot("mixed63");
            }
            runOnMainSync(a::finish);waitForIdleSync();checks.putBoolean("queue_"+scenario,true);
        }
    }
    // Run with BOARD_SPEECH=1 for real Whisper prefixes. A standard build must
    // still decode the same in-memory audio without requiring Whisper assets.
    private void streamSpeech(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        String original="where would a nice filter go";
        String refined="where would a noise filter go";
        require(refined.equals(StreamingWhisper.select(original,"Where would a noise filter go?")),"question refinement");
        for(String[] pair:new String[][]{
                {"go offline","go online"},{"stop sharing","start sharing"},
                {"draft an email from note two","draft an email from note three"},
                {"sam at example dot test","pam at example dot test"},
                {"open draft in demo mail","open draft in gmail"},
                {"which price is lower","which price is higher"},
                {"what time is the meeting","what time is the payment"},
                {"where is my password stored","where is my email stored"},
                {"how does this thing work","how does this thing stop"},
                {"what are my next steps","what are my next steps now"},
                {"which one is better","which two is better"},
                {"what time is it now","what time is it 9"},
                {"what should i not do","what should i now do"},
                {"","open mail"}})
            require(pair[0].equals(StreamingWhisper.select(pair[0],pair[1])),"unsafe refinement: "+pair[0]);
        checks.putBoolean("selectionGuards",true);
        boolean packaged=java.util.Arrays.asList(ctx.getAssets().list("")).contains("encoder.onnx");
        checks.putBoolean("whisperPackaged",packaged);
        java.util.ArrayList<byte[]> clips=new java.util.ArrayList<>();
        try(java.io.DataInputStream in=new java.io.DataInputStream(ctx.getAssets().open("check.pcm"))){
            byte[] bytes=new byte[in.available()];in.readFully(bytes);clips.add(bytes);
        }
        if(java.util.Arrays.asList(getContext().getAssets().list("")).contains("speech74.dat")){
            try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("speech74.dat"))){
                for(int i=0;i<5 && in.available()>0;i++){
                    byte[] group=new byte[in.readInt()];in.readFully(group);
                    byte[] goal=new byte[in.readInt()];in.readFully(goal);
                    byte[] clip=new byte[in.readInt()];in.readFully(clip);
                    if(i==0 || i==4)clips.add(clip);
                }
            }
        }
        org.vosk.Model vosk=Offline.speech(ctx);
        int previews=0,passes=0,timeouts=0,partials=0;
        for(byte[] clip:clips){
            short[] pcm=new short[clip.length/2];
            java.nio.ByteBuffer.wrap(clip).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            try(SpeechStream stream=new SpeechStream(vosk,ctx.getAssets())){
                require((stream.whisper!=null)==packaged,"wrong engine");
                for(int pos=0;pos<pcm.length;pos+=1600){
                    int end=Math.min(pos+1600,pcm.length);
                    if(stream.accept(java.util.Arrays.copyOfRange(pcm,pos,end),end-pos))break;
                    if(!stream.partial().isEmpty())partials++;
                }
                if(packaged){
                    // Instrumentation alone waits for a real prefix result, even on slow emulators.
                    long limit=SystemClock.elapsedRealtime()+15000;
                    while(stream.whisper.completed==0 && SystemClock.elapsedRealtime()<limit){
                        stream.partial();
                        SystemClock.sleep(25);
                    }
                    require(stream.whisper.completed>0,"missing prefix");
                    previews+=stream.whisper.completed;
                }
                String text=stream.finish();
                require(!text.isEmpty(),"missing final transcript");
                if(clip==clips.get(0))require(text.contains("clock"),"open clock control");
                if(packaged){
                    passes+=stream.whisper.submitted;
                    timeouts+=stream.whisper.timeouts;
                }
            }
        }
        if(packaged){
            try(StreamingWhisper stream=StreamingWhisper.optional(ctx.getAssets())){
                require(stream!=null,"model unavailable");
                short[] test=new short[16000];java.util.Arrays.fill(test,(short)500);
                stream.advance(test,test.length,test.length);
                require(stream.submitted==1,"prefix scheduling");
                stream.close();
                require(original.equals(stream.finish(test,test.length,original)) && original.equals(stream.partial(original)),"cancelled result");
                checks.putBoolean("cancelledPrefix",true);
            }
        }
        checks.putInt("clips",clips.size());checks.putInt("partials",partials);
        checks.putInt("prefixResults",previews);checks.putInt("passes",passes);
        checks.putInt("timeouts",timeouts);
    }
    // Decode the same full clips with each local engine, without BoardSpeech routing.
    private void compareSpeech(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        org.vosk.Model model=Offline.speech(ctx);
        try(Whisper whisper=new Whisper(ctx.getAssets());
            java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("speech74.dat"))){
            int count=0;
            while(in.available()>0){
                byte[] group=new byte[in.readInt()];in.readFully(group);
                byte[] expected=new byte[in.readInt()];in.readFully(expected);
                byte[] bytes=new byte[in.readInt()];in.readFully(bytes);
                short[] pcm=new short[bytes.length/2];
                java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
                long start=SystemClock.elapsedRealtime();
                StringBuilder line=new StringBuilder();
                try(org.vosk.Recognizer r=new org.vosk.Recognizer(model,16000)){
                    for(int pos=0;pos<pcm.length;pos+=1600){
                        int end=Math.min(pcm.length,pos+1600);
                        if(r.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,pos,end),end-pos))
                            line.append(new org.json.JSONObject(r.getResult()).optString("text")).append(' ');
                    }
                    line.append(new org.json.JSONObject(r.getFinalResult()).optString("text"));
                }
                long mid=SystemClock.elapsedRealtime();
                String result=whisper.run(pcm);
                Bundle sample=new Bundle();
                sample.putString("speech74",new org.json.JSONObject().put("group",new String(group,"UTF-8"))
                    .put("goal",Sketch.words(new String(expected,"UTF-8"))).put("vosk",line.toString().trim())
                    .put("result",result).put("ms",SystemClock.elapsedRealtime()-mid).put("voskMs",mid-start)
                    .put("index",count++).toString());
                sendStatus(1,sample);
            }
            checks.putInt("clips",count);
        }
    }
    private void speech74(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        String[][] fixed={{"do not add it there","add it there"},{"go offline","go online"},{"stop sharing","start sharing"},
            {"share my notes","share narration"},{"add the arrow","add it there"},{"undo that","and do that"}};
        for(String[] pair:fixed)if(!pair[0].equals(BoardSpeech.select(pair[0],pair[1])))throw new AssertionError(pair[0]);
        long start=SystemClock.elapsedRealtime();
        try(BoardSpeech speech=new BoardSpeech(ctx.getAssets());
            java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("speech74.dat"))){
            if(!speech.ready())throw new AssertionError("Missing recognizer");
            checks.putLong("loadMs",SystemClock.elapsedRealtime()-start);
            org.vosk.Model model=Offline.speech(ctx);
            try(org.vosk.Recognizer r=new org.vosk.Recognizer(model,16000)){
            for(int i=0;i<90;i++){
                byte[] group=new byte[in.readInt()];in.readFully(group);
                byte[] expected=new byte[in.readInt()];in.readFully(expected);
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                String first="",result="";
                long ms=0;
                speech.reset();
                r.reset();
                {
                    java.nio.ShortBuffer audio=java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                    short[] chunk=new short[800];
                    while(audio.hasRemaining()){
                        int n=Math.min(audio.remaining(),chunk.length);
                        audio.get(chunk,0,n);
                        long frameStart=SystemClock.elapsedRealtime();
                        speech.add(chunk,n);
                        boolean end=r.acceptWaveForm(chunk,n);
                        if(!end && audio.hasRemaining()){
                            if(audio.remaining()<25500 && first.isEmpty()){
                                long remaining=n/16-(SystemClock.elapsedRealtime()-frameStart);
                                if(remaining>0)Thread.sleep(remaining);
                            }
                            continue;
                        }
                        String text=new org.json.JSONObject(end?r.getResult():r.getFinalResult()).optString("text");
                        if(text.isEmpty()){speech.reset();continue;}
                        long t=SystemClock.elapsedRealtime();
                        String output=speech.refine(text);
                        ms+=SystemClock.elapsedRealtime()-t;
                        first=(first+" "+text).trim();result=(result+" "+output).trim();
                    }
                }
                Bundle sample=new Bundle();
                sample.putString("speech74",new org.json.JSONObject().put("group",new String(group,"UTF-8"))
                    .put("goal",Sketch.words(new String(expected,"UTF-8"))).put("vosk",first)
                    .put("result",result).put("ms",ms).put("index",i).toString());
                sendStatus(1,sample);
            }
            }
            checks.putInt("completed",speech.completed);
            checks.putInt("timeouts",speech.timeouts);
            checks.putInt("early",speech.early);
            checks.putInt("clips",90);
        }
    }
    private void suggestions(Context ctx,SharedPreferences data,Bundle checks)throws Exception{
        if(!data.getAll().isEmpty())throw new IllegalStateException("Fresh board required");
        String[] prompt={"where should we add a human check","call it safety review","add it there","undo that","where would a noise filter go","skip it"};
        String[] line=new String[18];
        int exact=0;
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("suggest73.dat"))){
            for(int i=0;i<line.length;i++){
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                StringBuilder text=new StringBuilder();
                try(org.vosk.Recognizer r=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int k=0;k<pcm.length;k+=1600){
                        int n=Math.min(1600,pcm.length-k);
                        if(r.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,k,k+n),n))
                            text.append(new org.json.JSONObject(r.getResult()).optString("text"));
                    }
                    text.append(new org.json.JSONObject(r.getFinalResult()).optString("text"));
                }
                line[i]=text.toString();
                if(line[i].equals(prompt[i%6]))exact++;
                else checks.putString("heard"+i,line[i]);
            }
        }
        checks.putInt("exact",exact);
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model produces text and actions").apply("actions go to the phone")
            .apply("the phone sends feedback to the model");
        String key="board-suggest";
        String stored=new org.json.JSONObject().put("diagram",SketchCodec.encode(g))
            .put("title","How it works").put("notes",new org.json.JSONArray().put("Model receives two inputs")).toString();
        data.edit().putString("latest",key).putString(key,stored).commit();
        BoardActivity a=openBoard("show my notes",false);
        try{
            runOnMainSync(()->{a.commit("draw with deep seek");a.commit("share narration");a.commit("where should we add the model");});
            if(!hasText(a,"already on this board"))throw new AssertionError("Duplicate");
            runOnMainSync(()->a.commit("add it there"));
            if(!stored.equals(data.getString(key,null)))throw new AssertionError("Stale accept");
            for(int i=0;i<line.length;i++){
                String phrase=line[i];int j=i%6;
                String before=data.getString(key,null);
                runOnMainSync(()->a.commit(phrase));
                Thread.sleep(j==0 || j==4?1200:440);waitForIdleSync();
                if(i<6)boardShot("proposal73_"+i);
                String after=data.getString(key,null);
                if(j!=2 && j!=3 && !before.equals(after))throw new AssertionError("Saved draft "+i);
                if(j==0 && !(hasText(a,"Actions → Human check → Phone") || hasText(a,"Actions → Human Review → Phone")))throw new AssertionError("Preview "+i);
                if(j==1 && !hasText(a,"Actions → Safety review → Phone"))throw new AssertionError("Rename "+i);
                if(j==4 && !(hasText(a,"Audio → Audio filter → Model") || hasText(a,"Audio → Noise filter → Model")))throw new AssertionError("Alternative "+i);
                if(j==5 && !hasText(a,"Skipped"))throw new AssertionError("Dismiss "+i);
                org.json.JSONObject obj=new org.json.JSONObject(after);
                Sketch saved=SketchCodec.read(obj.getJSONObject("diagram"));
                if(j==2){
                    if(saved.labels.size()!=9 || !saved.labels.get(8).equals("Safety review") ||
                       !saved.links[5][8] || !saved.links[8][6] || saved.links[5][6] || saved.edges()!=10 ||
                       obj.getJSONArray("notes").length()!=2)throw new AssertionError("Accept "+i);
                }else if(!saved.labels.equals(g.labels) || !java.util.Arrays.deepEquals(g.links,saved.links) ||
                         obj.getJSONArray("notes").length()!=1)throw new AssertionError("Changed graph "+i);
            }
            runOnMainSync(()->{a.commit("add it there");a.commit(prompt[0]);});
            Thread.sleep(150);
            runOnMainSync(()->a.commit("go offline"));Thread.sleep(850);
            runOnMainSync(()->a.commit("add it there"));
            if(hasText(a,"DeepSeek preview") || !hasText(a,"Ask where to add"))throw new AssertionError("Stale proposal");
            checks.putInt("voiceSteps",18);
            runOnMainSync(()->{a.commit("draw with deep seek");a.commit("share narration");a.commit(prompt[0]);});
            Thread.sleep(1200);
            runOnMainSync(()->a.commit("move it before the model"));
            if(!hasText(a,"Name both ends"))throw new AssertionError("Ambiguous destination");
            runOnMainSync(()->a.commit("move it between video and model"));
            if(!hasText(a,"Video → Human check → Model"))throw new AssertionError("Move");
            runOnMainSync(()->{a.commit("call it visual check");a.commit("add it there");});
            Sketch moved=SketchCodec.read(new org.json.JSONObject(data.getString(key,null)).getJSONObject("diagram"));
            if(!moved.links[3][8] || moved.links[3][2] || !moved.links[8][2] || !moved.labels.get(8).equals("Visual check"))throw new AssertionError("Move edit");
            checks.putBoolean("moved",true);
        }finally{runOnMainSync(a::finish);}
    }
    private void explanations(SharedPreferences data,Bundle checks)throws Exception{
        if(!data.getAll().isEmpty())throw new IllegalStateException("Fresh board required");
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model produces text and actions").apply("actions go to the phone")
            .apply("the phone sends feedback to the model");
        g.links[5][6]=false;g.node("human check");g.links[5][8]=true;g.links[8][6]=true;g.focus=8;
        if(!g.labels.toString().equals("[User, Audio, Model, Video, Text, Actions, Phone, Feedback, Human check]"))
            throw new AssertionError(g.labels);
        String stored=new org.json.JSONObject().put("diagram",SketchCodec.encode(g))
            .put("title","How it works").put("notes",new org.json.JSONArray().put("Model receives two inputs")).toString();
        data.edit().putString("latest","board-explain").putString("board-explain",stored).commit();
        String[] bad={"{answer:'ok',nodes:[9],edges:[]}","{answer:'ok',nodes:[2,7],edges:[[2,7]]}",
            "{answer:'ok',nodes:[2],edges:[[7,2]]}","{answer:'ok',nodes:[],edges:[],action:'tap'}",
            "{answer:'https://example.org',nodes:[],edges:[]}","{answer:'ok',nodes:['2'],edges:[]}",
            "{answer:'ok',nodes:[2,2],edges:[]}","{answer:'ok',nodes:[],edges:[]} extra"};
        for(String raw:bad){
            try{DiagramAnswer.decode(g,0,raw);throw new AssertionError(raw);}
            catch(org.json.JSONException expected){}
        }
        checks.putInt("invalidAnswersRejected",bad.length);
        SketchQuery selected=SketchQuery.parse(g,"circle the model",8);
        org.json.JSONObject input=DiagramAnswer.input(g,selected,"why is it important");
        if(input.getJSONObject("current").getInt("focus")!=2 || !input.getJSONArray("selected").toString().equals("[2]"))
            throw new AssertionError("Wrong context");
        BoardActivity a=openBoard("show my notes",false);
        String[] q={"Why does feedback go back to the model?","Where could a bad action be caught?",
            "Can the model bypass the human check?","How long does the phone take to respond?",
            "Explain how video influences the phone","Which box handles payments?"};
        String[] expected={"forming a loop","could be caught","route to Text","doesn't say how long","Video goes to","No box is shown"};
        try{
            runOnMainSync(()->a.commit(q[0]));
            if(!hasText(a,"For explanations"))throw new AssertionError("Offline");
            runOnMainSync(()->{a.commit("draw with deep seek");a.commit("share narration");a.commit("why is my password here");});
            if(!hasText(a,"kept on device"))throw new AssertionError("Sensitive question");
            for(int i=0;i<q.length;i++){
                String line=q[i];
                runOnMainSync(()->a.commit(line));Thread.sleep(1150);waitForIdleSync();
                if(i==1 || i==4)boardShot("answer72_"+i);
                if(!hasText(a,"DeepSeek  ·  ") || !hasText(a,expected[i]))throw new AssertionError(line);
            }
            checks.putInt("answers",q.length);
            runOnMainSync(()->a.commit("why missing"));Thread.sleep(1150);
            if(!hasText(a,"verify the answer"))throw new AssertionError("Malformed answer");
            runOnMainSync(()->a.commit(q[0]));Thread.sleep(175);
            runOnMainSync(()->a.commit("circle the phone"));Thread.sleep(950);
            if(!hasText(a,"Circled Phone"))throw new AssertionError("Stale answer");
            runOnMainSync(()->a.commit(q[1]));Thread.sleep(175);
            runOnMainSync(()->a.commit("go offline"));Thread.sleep(950);
            if(hasText(a,expected[1]) || !hasText(a,"On device"))throw new AssertionError("After opt out");
            if(!stored.equals(data.getString("board-explain",null)))throw new AssertionError("Board changed");
            checks.putBoolean("readOnlyAndCancellation",true);
        }finally{runOnMainSync(a::finish);}
    }
    private void delayTests(Bundle checks)throws Exception{
        Context ctx=getTargetContext();
        String version=ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0).versionName;
        if(!version.endsWith("-delaytest") || !Build.HARDWARE.matches("ranchu|goldfish"))
            throw new IllegalStateException("Only for delayed test fixture");
        SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
        SharedPreferences config=Hybrid.prefs(ctx);
        if(config.contains(GoCredential.SLOT))throw new IllegalStateException("Fresh test app required");
        GoCredential.save(config,"test-only-credential".getBytes("US-ASCII"),false);
        config.edit().putBoolean("hybrid_enabled",true).commit();
        try{
            if("suggest".equals(pace)){suggestions(ctx,data,checks);return;}
            if("explain".equals(pace)){explanations(data,checks);return;}
            if(directOnly){directTurns(data,checks);return;}
            if(mixedOnly){
                mixedAudio(ctx,data,checks);
                mixedTurns(data,checks);
                return;
            }
            for(String scenario:new String[]{"done","undo","stop","go offline","cancel","leave","fail","slow"}){
                BoardActivity activity=openBoard("start a diagram",true);
                String id=data.getString("latest",null);
                runOnMainSync(()->{
                    activity.commit("draw with deep seek");
                    activity.commit("share narration");
                    activity.commit(scenario.matches("fail|slow")?scenario:"orders");
                    if(scenario.matches("done|undo|stop|cancel")){
                        activity.commit("kitchen");activity.commit("pickup");
                    }
                    if(scenario.equals("undo"))activity.commit("undo that");
                    if(scenario.equals("leave"))activity.finish();
                    else if(scenario.equals("go offline"))activity.commit(scenario);
                    else activity.finishSpeech(scenario.equals("stop")?"stop":"done");
                });
                if(!scenario.matches("leave|go offline") && activity.mic!=null)throw new AssertionError("Microphone still running");
                if(scenario.equals("done")){
                    boardShot("pending60");
                    runOnMainSync(()->activity.commit("ignore after done"));
                }
                if(scenario.equals("cancel")){
                    runOnMainSync(()->{
                        java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();
                        activity.getWindow().getDecorView().findViewsWithText(views,"Cancel",android.view.View.FIND_VIEWS_WITH_TEXT);
                        if(views.isEmpty())throw new AssertionError("Missing cancel");
                        views.get(0).performClick();
                    });
                }
                Thread.sleep(scenario.equals("slow")?14000:scenario.equals("done")?3300:scenario.equals("undo")?2450:1500);
                waitForIdleSync();
                org.json.JSONObject stored=new org.json.JSONObject(data.getString(id,"{}"));
                Sketch g=SketchCodec.read(stored.getJSONObject("diagram"));
                int expected=scenario.equals("done")?3:scenario.equals("undo")?2:0;
                if(g.labels.size()!=expected || g.edges()!=Math.max(0,expected-1))throw new AssertionError(scenario+" "+g.labels);
                if(expected>0 && stored.getJSONArray("notes").length()!=expected)throw new AssertionError("Notes after Done");
                if(scenario.equals("done"))boardShot("done60");
                if(scenario.equals("slow"))boardShot("timeout60");
                if(!scenario.equals("leave"))runOnMainSync(activity::finish);
                waitForIdleSync();checks.putString(scenario,g.labels.toString());
            }
        }finally{config.edit().remove(GoCredential.SLOT).remove("hybrid_enabled").commit();}
    }
    private void speakTurn(BoardActivity a,String text,Bundle checks,String key)throws Exception{
        long started=SystemClock.elapsedRealtime();
        runOnMainSync(()->a.commit(text));
        if(a.mic==null || !a.mic.held())throw new AssertionError("Mic open during answer "+text);
        runOnMainSync(()->a.commit("add unwanted echo"));
        if(key.matches("answer|followUp|once"))boardShot(key+"67");
        while(a.mic!=null && a.mic.held() && SystemClock.elapsedRealtime()-started<17500)Thread.sleep(75);
        waitForIdleSync();
        if(a.mic==null || a.mic.held())throw new AssertionError("No handoff");
        java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();
        runOnMainSync(()->a.getWindow().getDecorView().findViewsWithText(views,"Ask another question",android.view.View.FIND_VIEWS_WITH_TEXT));
        checks.putLong(key+"Ms",SystemClock.elapsedRealtime()-started);
        if(views.isEmpty()){boardShot("voiceFailure67");throw new AssertionError("No successful TTS completion "+key);}
    }
    private void interruptTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        StringBuilder seen=new StringBuilder();
        String tag=pace.equals("interrupt")?"68":pace.equals("rooms")?"69":"69b";
        java.util.ArrayList<Long> us=new java.util.ArrayList<>();
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("interrupt"+tag+".dat"))){
            java.io.BufferedReader names=new java.io.BufferedReader(new java.io.InputStreamReader(getContext().getAssets().open("mixes"+tag+".txt")));
            for(int i=0;i<96;i++){
                String kind=names.readLine().replace("echo_","").split("_")[0];
                if(!kind.matches("inputs|outputs|path"))kind="path";
                ReplyEcho ref=new ReplyEcho();ref.begin(24000,2,1);
                try(java.io.InputStream audio=getContext().getAssets().open(kind+"-24000-2-1.pcm")){
                    byte[] chunk=new byte[4096];int length;
                    while((length=audio.read(chunk))>0)ref.append(java.util.Arrays.copyOf(chunk,length));
                }
                in.readBoolean();
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                short[] samples=new short[800];
                int event=0;
                try(PlaybackCommands gate=new PlaybackCommands(Offline.speech(ctx))){
                    for(int k=0;k<pcm.length && event==0;k+=1600){
                        int n=Math.min(800,(pcm.length-k)/2);
                        java.nio.ByteBuffer.wrap(pcm,k,n*2).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples,0,n);
                        long started=System.nanoTime();
                        event=gate.accept(samples,n,ref);
                        us.add((System.nanoTime()-started)/1000);
                    }
                }
                seen.append(event);
            }
        }
        java.util.Collections.sort(us);
        checks.putLong("p95us",us.get(us.size()*95/100));
        checks.putLong("p99us",us.get(us.size()*99/100));
        checks.putString("events",seen.toString());
    }
    private void overlapTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish") ||
            !ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0).versionName.endsWith("-overlaptest"))
            throw new AssertionError("Fixture only");
        BoardActivity a=openBoard("start a diagram",true);
        try{
            Thread.sleep(2000);
            SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
            String id=data.getString("latest",null);
            runOnMainSync(()->{
                a.commit("the user sends audio and video to the model");
                a.commit("the model sends actions to the phone");
            });
            String original=data.getString(id,"{}");
            speakTurn(a,"speak answers",checks,"enable");
            long start=SystemClock.elapsedRealtime();
            runOnMainSync(()->a.commit("show the path from the user to the phone"));
            boardShot("during68");
            while(a.mic!=null && a.mic.held() && SystemClock.elapsedRealtime()-start<11000)Thread.sleep(50);
            checks.putLong("resumeMs",SystemClock.elapsedRealtime()-start);
            boardShot("resumed68");
            Thread.sleep(4100);
            boardShot("follow68");
            java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();
            runOnMainSync(()->a.getWindow().getDecorView().findViewsWithText(views,"Audio, Video → Model",android.view.View.FIND_VIEWS_WITH_TEXT));
            if(views.isEmpty() || a.mic==null || a.mic.held() || !original.equals(data.getString(id,"{}")))
                throw new AssertionError("Follow-up failed or board changed");
            runOnMainSync(()->a.commit("what comes after it"));
            if(a.mic.held())throw new AssertionError("Reply did not mute");
            checks.putBoolean("interruptedAndFollowedUp",true);
        }finally{runOnMainSync(a::finish);}
    }
    private void speakerTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        BoardActivity a=openBoard("start a diagram",true);
        try{
            Thread.sleep(1700);waitForIdleSync();
            SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
            String id=data.getString("latest",null);
            runOnMainSync(()->{
                a.commit("the user sends audio and video to the model");
                a.commit("the model sends actions to the phone");
            });
            String original=data.getString(id,"{}");
            speakTurn(a,"speak answers",checks,"enable");
            speakTurn(a,"what feeds into the model",checks,"answer");
            speakTurn(a,"what comes after it",checks,"followUp");
            runOnMainSync(()->{a.commit("stop speaking");a.commit("show the path from the user to the phone");});
            if(a.mic.held())throw new AssertionError("Mute failed");
            speakTurn(a,"read that allowed",checks,"once");
            runOnMainSync(()->a.commit("what comes before the phone"));
            if(a.mic.held())throw new AssertionError("One shot persisted");
            if(!original.equals(data.getString(id,"{}")))throw new AssertionError("Echo saved");
            checks.putBoolean("echoIgnoredAndResumed",true);
            runOnMainSync(()->{a.commit("read that aloud");a.pauseMic(null);});
            Thread.sleep(550);
            if(a.mic!=null)throw new AssertionError("Stale callback");
        }finally{runOnMainSync(a::finish);}
    }
    private boolean hasText(BoardActivity a,String answer){
        java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();
        runOnMainSync(()->a.getWindow().getDecorView().findViewsWithText(views,answer,android.view.View.FIND_VIEWS_WITH_TEXT));
        return !views.isEmpty();
    }
    private void tourTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        int score=0;
        String[] line=new String[8];
        String[] expected={"START","NEXT","BACK","REPEAT","RESUME","EXIT","TALK","START"};
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("tour70.dat"))){
            for(int i=0;i<24;i++){
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                StringBuilder text=new StringBuilder();
                try(org.vosk.Recognizer r=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int k=0;k<pcm.length;k+=1600){
                        int n=Math.min(1600,pcm.length-k);
                        if(r.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,k,k+n),n))
                            text.append(new org.json.JSONObject(r.getResult()).optString("text"));
                    }
                    text.append(new org.json.JSONObject(r.getFinalResult()).optString("text"));
                }
                String heard=text.toString();
                if(i<8)line[i]=heard;
                if(DiagramTour.command(heard).name().equals(expected[i%8]) ||
                    i%8==5 && heard.equals("and the walk through"))score++;
                else checks.putString("miss"+i,heard);
            }
        }
        checks.putInt("tourCommands",score);
        BoardActivity a=openBoard("start a diagram",true);
        try{
            Thread.sleep(600);
            SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
            String id=data.getString("latest",null);
            runOnMainSync(()->{
                a.commit("title How it works");
                a.commit("the user sends audio and video to the model");
                a.commit("the model sends actions to the phone");
                a.commit("the phone sends feedback to the model");
            });
            String original=data.getString(id,"{}");
            String[] expectedStep={"STEP 1 OF 6","STEP 2 OF 6","STEP 1 OF 6","STEP 1 OF 6","STEP 2 OF 6","Walkthrough ended"};
            for(int i=0;i<6;i++){
                String command=line[i];runOnMainSync(()->a.commit(command));waitForIdleSync();
                if(!hasText(a,expectedStep[i]))throw new AssertionError(command+" "+expectedStep[i]);
            }
            boardShot("tour70_0");
            runOnMainSync(()->a.commit(line[6]));
            long start=SystemClock.elapsedRealtime();
            for(int step=1;step<=6;step++){
                while(!hasText(a,"STEP "+step+" OF 6") && SystemClock.elapsedRealtime()-start<35000)Thread.sleep(100);
                if(!hasText(a,"STEP "+step+" OF 6") || a.mic==null || !a.mic.held())
                    throw new AssertionError("Not speaking step "+step);
                checks.putLong("step"+step,SystemClock.elapsedRealtime()-start);
                boardShot("tour70_"+step);
            }
            while(a.mic!=null && a.mic.held() && SystemClock.elapsedRealtime()-start<40000)Thread.sleep(100);
            if(!hasText(a,"Walkthrough finished"))throw new AssertionError("Did not finish");
            runOnMainSync(()->{a.commit(line[6]);a.interruptSpeech(PlaybackCommands.MUTE);});
            Thread.sleep(3300);
            if(a.mic==null || a.mic.held() || !hasText(a,"STEP 1 OF 6"))throw new AssertionError("Advanced after stop");
            runOnMainSync(()->a.commit(line[1]));
            if(!hasText(a,"STEP 2 OF 6") || a.mic.held())throw new AssertionError("Manual resume");
            if(!original.equals(data.getString(id,"")))throw new AssertionError("Board changed");
            checks.putBoolean("tourCompletedAndInterrupted",true);
        }finally{runOnMainSync(a::finish);}
    }
    private void questionTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
        if(!data.getAll().isEmpty())throw new IllegalStateException("Fresh app required");
        Sketch g=new Sketch().apply("the user sends audio and video to the model")
            .apply("the model produces text and actions").apply("actions go to the phone")
            .apply("the phone sends feedback to the model");
        String stored=new org.json.JSONObject().put("diagram",SketchCodec.encode(g))
            .put("title","How it works").put("notes",new org.json.JSONArray().put("Model receives two inputs")).toString();
        data.edit().putString("latest","board-questions").putString("board-questions",stored).commit();
        BoardActivity a=openBoard("show my notes",false);
        String[] expected={"Audio, Video, Feedback → Model","Model → Text, Actions","4 steps","4 boxes in feedback loops","Highlights cleared","Actions → Phone"};
        int total=0;
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("questions66.dat"))){
            for(int i=0;i<30;i++){
                byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                StringBuilder text=new StringBuilder();
                try(org.vosk.Recognizer decoder=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int offset=0;offset<pcm.length;offset+=1600){
                        int n=Math.min(1600,pcm.length-offset);
                        if(decoder.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,offset,offset+n),n))
                            text.append(new org.json.JSONObject(decoder.getResult()).optString("text"));
                    }
                    text.append(new org.json.JSONObject(decoder.getFinalResult()).optString("text"));
                }
                String line=text.toString(),answer=i<18?expected[i%6]:new String[]{"Circled Model","Without Model, no input reaches","Without Audio, other inputs","Highlights cleared"}[(i-18)%4];
                if(i>=18)checks.putString("heard"+i,line);
                java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();
                runOnMainSync(()->{
                    a.commit(line);
                    a.getWindow().getDecorView().findViewsWithText(views,answer,android.view.View.FIND_VIEWS_WITH_TEXT);
                });
                if(i<6)boardShot("question66_"+i);
                if(i>=18 && i<22)boardShot("heard71_"+i);
                if(views.isEmpty())checks.putString("miss"+i,line);else total++;
            }
            runOnMainSync(()->a.commit("what comes somewhere near the model"));
            String[] prompts={"circle the model","what happens if we remove it","what if audio fails","end preview"};
            String[] wanted={"Circled Model","Without Model, no input reaches","Without Audio, other inputs","Highlights cleared"};
            for(int k=0;k<prompts.length;k++){
                String prompt=prompts[k],match=wanted[k];
                java.util.ArrayList<android.view.View> hits=new java.util.ArrayList<>();
                runOnMainSync(()->{
                    a.commit(prompt);
                    a.getWindow().getDecorView().findViewsWithText(hits,match,android.view.View.FIND_VIEWS_WITH_TEXT);
                });
                boardShot("preview71_"+k);
                if(hits.isEmpty())throw new AssertionError(prompt);
            }
            checks.putInt("previewChecks",4);
            checks.putInt("answers",total);
            if(!stored.equals(data.getString("board-questions",null)))throw new AssertionError("Board mutated");
            if(total!=30)throw new AssertionError("Question mismatch");
            checks.putBoolean("questionsReadOnly",true);
        }finally{runOnMainSync(a::finish);}
    }
    private void previewTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Emulator only");
        BoardActivity a=openBoard("start a diagram",true);
        SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
        String id=data.getString("latest",null);
        try{
            runOnMainSync(()->{
                a.commit("the user sends audio and video to the model");
                a.partial("the model sends actions to the computer");
            });
            boardShot("draft65");
            String original=data.getString(id,"{}");
            if(original.contains("Computer") || original.contains("actions"))throw new AssertionError(original);
            runOnMainSync(a::discardPreview);
            boardShot("withdraw65");
            if(!original.equals(data.getString(id,"{}")))throw new AssertionError("Draft changed board");
            runOnMainSync(()->{
                a.partial("the model sends actions to the computer");
                a.commit("the model sends actions to the phone");
                a.finishSpeech("done");
            });
            boardShot("confirmed65");
            String stored=data.getString(id,"{}");
            Sketch g=SketchCodec.read(new org.json.JSONObject(stored).getJSONObject("diagram"));
            if(g.edges()!=6 || g.find("phone")<0 || stored.toLowerCase().contains("computer"))throw new AssertionError(stored);
            checks.putBoolean("previewDiscardAndRevision",true);
        }finally{runOnMainSync(a::finish);}
    }
    private String pace;
    private void paceTest(Context ctx,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish") ||
            !ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0).versionName.endsWith("-pacetest") ||
            !pace.matches("af_heart|am_michael|af_bella"))throw new AssertionError("Isolated test build required");
        SharedPreferences config=Hybrid.prefs(ctx);
        if(config.contains(GoCredential.SLOT))throw new IllegalStateException("Fresh fixture required");
        GoCredential.save(config,"test-only-credential".getBytes("US-ASCII"),false);
        config.edit().putBoolean("hybrid_enabled",true).commit();
        try{
            Intent intent=new Intent(ctx,BoardActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("mode","CREATE").putExtra("diagram",true).putExtra("voice",pace);
            BoardActivity a=(BoardActivity)startActivitySync(intent);
            long limit=SystemClock.elapsedRealtime()+22000;
            Thread.sleep(750);
            while(a.mic!=null && SystemClock.elapsedRealtime()<limit){Thread.sleep(180);waitForIdleSync();}
            if(a.mic!=null)throw new AssertionError("Did not finish");
            SharedPreferences data=ctx.getSharedPreferences("whiteboards",0);
            String value=data.getString(data.getString("latest",""),"{}");
            checks.putString("board",value);
            runOnMainSync(a::finish);
        }finally{config.edit().remove(GoCredential.SLOT).remove("hybrid_enabled").commit();}
    }
    private boolean directOnly,mixedOnly,timingTasks,boardTasks,audioTasks,spokenTasks;
    @Override public void onCreate(Bundle options){super.onCreate(options);pace=options==null?null:options.getString("pace");mixedOnly=options!=null && "Mixed".equals(options.getString("timingTasks"));directOnly=options!=null && "Direct".equals(options.getString("timingTasks"));timingTasks=directOnly || mixedOnly || options!=null && "LiveTest".equals(options.getString("timingTasks"));boardTasks=options!=null && "LiveTest".equals(options.getString("boardTasks"));spokenTasks=options!=null&&"LiveTest".equals(options.getString("spokenTasks"));audioTasks=options!=null && "LiveTest".equals(options.getString("audioTasks"));start();}
    // Optional fixture in the test APK only. Exercise routing without calling startActivity.
    private void replayNames(Context ctx,Bundle checks)throws Exception{
        if(!java.util.Arrays.asList(getContext().getAssets().list("")).contains("names.dat"))return;
        int success=0,complete=0;
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("names.dat"))){
            for(int v=0;v<5;v++){
                int score=0;
                StringBuilder transcripts=new StringBuilder();
                for(int i=0;i<7;i++){
                    byte[] pcm=new byte[in.readInt()];in.readFully(pcm);
                    short[] samples=new short[pcm.length/2];
                    java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
                    String line;
                    if(i==3 || i==4){
                        try(org.vosk.Recognizer r=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                            line="";
                            for(int offset=0;offset<pcm.length;offset+=3200){
                                int n=Math.min(3200,pcm.length-offset);
                                if(r.acceptWaveForm(java.util.Arrays.copyOfRange(pcm,offset,offset+n),n))
                                    line+=new org.json.JSONObject(r.getResult()).optString("text");
                            }
                            line+=new org.json.JSONObject(r.getFinalResult()).optString("text");
                        }
                    }else try(SpeechStream r=new SpeechStream(Offline.speech(ctx))){
                        line=SpokenTasks.recognize(r,samples);
                    }
                    BoardLookup b=BoardLookup.parse(line,true);
                    boolean ok=i==3?Ordinal.index(line,2)==1:i==4?BoardNotes.clean(line).equals("Pack a raincoat"):
                        b!=null && b.title.equals(i>=5?"Camping trip":"Weekend plans") && b.list==(i>=5)
                        && b.create==(i==0 || i==5) && b.listen==(i!=2) && BoardNotes.request(line)==BoardNotes.Request.NONE;
                    if(ok)score++;
                    transcripts.append(ok?" + ":" ! ").append(line);
                }
                checks.putString("names"+v,score+"/7"+transcripts);
                success+=score;if(score==7)complete++;
            }
        }
        checks.putInt("namesExact",success);checks.putInt("namesComplete",complete);
    }
    private void replayBoard(Context ctx,Bundle checks)throws Exception{
        if(!java.util.Arrays.asList(getContext().getAssets().list("")).contains("board.dat"))return;
        boolean fresh=java.util.Arrays.asList(getContext().getAssets().list("")).contains("fresh.txt");
        java.util.List<String> expected=fresh?
            java.util.Arrays.asList("Bring the maps on Monday","Pack the bags on Friday","Pick up coffee","Check the weather","Call home"):
            java.util.Arrays.asList("Call the team on Thursday","Book a flight on Tuesday","Pack the camera","Bring water","Charge the phone");
        int complete=0;
        try(java.io.DataInputStream in=new java.io.DataInputStream(getContext().getAssets().open("board.dat"))){
            for(int voice=0;voice<5;voice++){
                BoardNotes board=new BoardNotes();
                boolean interim=true;
                StringBuilder log=new StringBuilder();
                try(org.vosk.Recognizer decoder=new org.vosk.Recognizer(Offline.speech(ctx),16000)){
                    for(int i=0;i<6;i++){
                        int left=in.readInt();
                        byte[] chunk=new byte[3200];
                        while(left>0){
                            int n=Math.min(chunk.length,left);
                            in.readFully(chunk,0,n);left-=n;
                            if(decoder.acceptWaveForm(chunk,n)){
                                String line=new org.json.JSONObject(decoder.getResult()).optString("text");
                                if(!line.isEmpty()){
                                    String result=board.accept(line);
                                    if(i==1)interim&=board.choices.cardinality()==2;
                                    if(i==2)interim&=board.notes.equals(expected.subList(0,2));
                                    if(i==4)interim&=board.notes.size()==5 && board.notes.get(4).equals(fresh?"Call home after lunch":"Charge the laptop");
                                    log.append(line).append(" -> ").append(result).append(" / ");
                                }
                            }
                        }
                    }
                }
                boolean ok=interim && board.notes.equals(expected)
                    && log.toString().contains(" -> choose") && log.toString().contains(" -> undo")
                    && log.toString().split(" -> edit",-1).length==3;
                if(ok)complete++;
                checks.putString("boardVoice"+voice,ok+" "+log+board.notes);
            }
        }
        checks.putInt("boardComplete",complete);
    }
    private void replay(Context ctx,Bundle checks)throws Exception{
        if(!java.util.Arrays.asList(getContext().getAssets().list("")).contains("routes.txt"))return;
        java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(getContext().getAssets().open("routes.txt"),"UTF-8"));
        String line;
        int i=0;
        while((line=reader.readLine())!=null){
            long start=System.nanoTime();
            PhoneCommand p=PhoneCommand.parse(line,Calendar.getInstance());
            String kind="none",method="none",value="";
            if(p!=null){
                method="direct";
                kind=p.kind;
                if(p.clock!=null)kind=p.clock.hour>=0?"alarm":p.clock.seconds>0?"timer":"clarify";
                value=p.value;
            }else if(!LiveRules.local(line).startsWith("open ")){
                LiveReply suggestion=PlanCard.suggest(ctx,line);
                if(suggestion!=null && suggestion.suggestions.length>0){
                    method="draft";
                    PhoneCommand d=PhoneCommand.parse(suggestion.suggestions[0],Calendar.getInstance());
                    kind=d==null?"invalid":d.kind;
                    if(d!=null)value=d.value;
                }else if(suggestion!=null)method="clarify";
            }else method="open";
            Bundle b=new Bundle();
            b.putString("route",i+++"|"+method+"|"+kind+"|"+(System.nanoTime()-start)+"|"+value);
            sendStatus(1,b);
        }
        reader.close();
        checks.putInt("replayed",i);
    }
    private void require(boolean ok,String msg){
        if(!ok)throw new AssertionError(msg);
    }
    private void switchChecks(Context ctx)throws Exception{
        StepModel policy=new StepModel(ctx.getAssets().open("steps.bin"));
        String window="com.android.settings / 1";
        for(boolean on:new boolean[]{false,true}){
            ScreenGoal goal=ScreenGoal.parse("Turn Bluetooth "+(on?"on":"off"));
            SwitchStep step=new SwitchStep(goal.setting);
            AccessibleScreen screen=new AccessibleScreen(window);
            HarnessService.Node row=new HarnessService.Node();
            row.role="android.widget.LinearLayout";row.label="Use Bluetooth";
            row.switchControl=row.checkable=true;row.checked=!on;
            screen.buttons.add(row);
            ScreenVector v=new ScreenVector(window,screen,goal,0);
            require(new ScreenVector("other / 1",screen,goal,0).settingRows.isEmpty(),"other app");
            screen.buttons.add(row);
            ScreenVector duplicate=new ScreenVector(window,screen,goal,0);
            require("recover".equals(step.evaluate(policy,duplicate,true)),"ambiguous switch");
            screen.buttons.remove(1);
            SwitchStep moved=new SwitchStep(goal.setting);
            require(moved.stale(window),"stale read");
            require("recover".equals(moved.evaluate(policy,new ScreenVector("com.android.settings / 2",screen,goal,0),false)),"window changed");
            require(moved.stale(window) && !moved.stale(window),"refresh limit");
            require("observe".equals(step.evaluate(policy,v,false)),"first frame");
            require("observe".equals(step.evaluate(policy,v,false)),"second frame");
            require("press".equals(step.evaluate(policy,v,false)),"stable target");
            step.record();
            require(!step.stale(window),"no retry after dispatch");
            for(int i=0;i<8;i++)require("observe".equals(step.evaluate(policy,v,false)),"repeated press");
            require("recover".equals(step.evaluate(policy,v,true)),"timeout");
            row.checked=on;
            for(int i=0;i<3;i++)require("observe".equals(step.evaluate(policy,v,false)),"verify stability");
            require("verified".equals(step.evaluate(policy,v,false)),"confirmed state");
            step=new SwitchStep(goal.setting);
            for(int i=0;i<2;i++)require("observe".equals(step.evaluate(policy,v,false)),"already set");
            require("verified".equals(step.evaluate(policy,v,false)),"no-op");
            row.switchControl=row.checkable=false;
            row.label="Connection preferences";row.detail="Bluetooth, Android Auto";
            v=new ScreenVector(window,screen,goal,0);
            for(int i=0;i<2;i++)step.evaluate(policy,v,false);
            require("press".equals(step.evaluate(policy,v,false)),"nested link");
            step.record();
            for(int i=0;i<6;i++)require("observe".equals(step.evaluate(policy,v,false)),"navigation loop");
        }
    }
    // Emulator-only. Feed final transcripts through the real review listener and inspect
    // the external offline editor separately with UIAutomator. No contact access.
    private void draftRegression(Context context,Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish") ||
                !"dev.pocket.demomail".equals(new MailComposer.Editors(context).named("Demo Mail")))
            throw new IllegalStateException("Disposable emulator with Demo Mail required");
        ActivityMonitor monitor=addMonitor(DraftActivity.class.getName(),null,false);
        try{
            runOnMainSync(()->DraftActivity.launchReview(context,"Jo","Old train","Old ticket"));
            DraftActivity old=(DraftActivity)monitor.waitForActivityWithTimeout(10000);
            if(old==null)throw new AssertionError("First review did not open");
            waitForIdleSync();
            removeMonitor(monitor);
            monitor=addMonitor(DraftActivity.class.getName(),null,false);
            BoardNotes notes=new BoardNotes();
            notes.notes.add("Unrelated first note");notes.notes.add("Ship the demo Friday");
            runOnMainSync(()->BoardActivity.reviewNotes(context,"draft an email from note to",notes,true));
            DraftActivity fresh=(DraftActivity)monitor.waitForActivityWithTimeout(10000);
            if(fresh==null)throw new AssertionError("Second review timed out");
            if(fresh==old)throw new AssertionError("Stale draft reused");
            waitForIdleSync();
            java.lang.reflect.Field mic=DraftActivity.class.getDeclaredField("reviewVoice");
            java.lang.reflect.Field listener=Speech.class.getDeclaredField("listener");
            mic.setAccessible(true);listener.setAccessible(true);
            android.widget.EditText body=fresh.findViewById(3);
            android.widget.EditText to=fresh.findViewById(1);
            if(!"Ship the demo Friday".equals(body.getText().toString()) || to.length()!=0)
                throw new AssertionError("Stale review fields");
            checks.putBoolean("freshDraft",true);
            boolean chooser="draftChoice".equals(pace);
            MailComposer.Editors editors=new MailComposer.Editors(context);
            if(chooser && (editors.preferred!=null || editors.labels.size()<2))
                throw new AssertionError("Chooser test needs at least two mail apps and no default");
            for(String words:new String[]{"jo at example dot test","actually change it to sam at example dot test",
                    chooser?"open draft":"open draft in Missing Mail",chooser?"demo mail":"open draft in demo mail"}){
                Speech capture=(Speech)mic.get(fresh);
                if(capture==null)throw new AssertionError("Voice inactive before "+words);
                Speech.Listener callback=(Speech.Listener)listener.get(capture);
                runOnMainSync(()->callback.done(words));
                if(!words.startsWith("jo") && !"sam@example.test".equals(to.getText().toString()))
                    throw new AssertionError("Correction lost");
                if((words.contains("Missing") || words.equals("open draft")) && fresh.isFinishing())throw new AssertionError("Unknown app opened");
            }
            if(!fresh.isFinishing())throw new AssertionError("Failed to open named editor");
            checks.putBoolean("namedEditorRequested",true);
        }finally{removeMonitor(monitor);}
    }
    // Real microphone Activity lifecycle, synthetic final words, no provider access.
    private void backgroundVoiceOwner(LivePanel panel,LiveRules.Conversation session,String phase)throws Exception{
        GoalActivity owner=panel.voiceActivity;
        if(owner==null)throw new AssertionError("No "+phase+" microphone owner");
        boolean[] moved={false};
        runOnMainSync(()->moved[0]=owner.moveTaskToBack(true));
        if(!moved[0])throw new AssertionError("Could not background "+phase);
        for(int i=0;i<60 && panel.voiceActivity==owner;i++){SystemClock.sleep(75);waitForIdleSync();}
        if(panel.voiceActivity!=null || panel.wantsVoice() || session.active())
            throw new AssertionError("Backgrounded "+phase+" still active");
        // Simulate late callbacks from the old speaker and recorder after onPause.
        runOnMainSync(()->{
            panel.visualSpeechFinished();
            panel.transcript("keep listening");
            panel.voiceFinal();
        });
        SystemClock.sleep(800);waitForIdleSync();
        if(panel.voiceActivity!=null || panel.wantsVoice() || session.active())
            throw new AssertionError("Late callback reopened "+phase);
    }
    private void barSession(Bundle checks){
        if(!Build.HARDWARE.matches("ranchu|goldfish") || Hybrid.enabled(getTargetContext()))
            throw new IllegalStateException("Use an offline disposable emulator");
        for(int i=0;i<100 && HarnessService.current()==null;i++){waitForIdleSync();SystemClock.sleep(125);}
        // Stop synchronously before any observation can run against the fixture.
        runOnMainSync(()->{
            HarnessService.startLive();
            LivePanel panel=HarnessService.live;
            if(panel==null)throw new AssertionError("Missing Live panel");
            AgentSession session=panel.agentSession;
            AgentSession.Ticket ticket;
            try{
                if(session.state()!=AgentSession.State.IDLE)throw new AssertionError("Already running");
                AppGoal task=AppGoal.route("Open Fixture Video and find Aurora",true);
                panel.pursue(task,false,System.nanoTime());
                ticket=session.ticket();
                if(ticket==null || session.state()!=AgentSession.State.RUNNING || !task.request.equals(session.goal()))
                    throw new AssertionError("Task did not start. Check Fixture Video installation.");
            }finally{HarnessService.stopLive();}
            if(session.current(ticket) || session.state()!=AgentSession.State.CLOSED || !session.goal().isEmpty())
                throw new AssertionError("Task survived bar teardown");
        });
        checks.putBoolean("barSession",true);
    }

    private void voiceLoop(Bundle checks)throws Exception{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("Disposable emulator required");
        for(int i=0;i<100 && HarnessService.current()==null;i++){waitForIdleSync();SystemClock.sleep(125);}
        if(HarnessService.current()==null)throw new AssertionError("Enable the Live accessibility service on the test emulator");
        if(Hybrid.enabled(getTargetContext()))throw new AssertionError("Run offline only");
        runOnMainSync(HarnessService::startLive);
        LivePanel panel=HarnessService.live;
        if(panel==null)throw new AssertionError("Missing Live panel");
        java.lang.reflect.Field field=LivePanel.class.getDeclaredField("conversation");
        field.setAccessible(true);
        LiveRules.Conversation session=(LiveRules.Conversation)field.get(panel);
        try{
            runOnMainSync(()->panel.testVoiceTurn("keep listening"));
            for(int i=0;i<60 && panel.voiceActivity==null;i++){waitForIdleSync();SystemClock.sleep(80);}
            if(panel.voiceActivity==null || !session.continuous())throw new AssertionError("Continuous microphone did not open");
            checks.putBoolean("micActivity",true);
            if("voicePause".equals(pace)){
                backgroundVoiceOwner(panel,session,"dictation");
                checks.putBoolean("dictationReleased",true);
                runOnMainSync(()->{
                    panel.testVoiceTurn("start a conversation");
                    panel.visualSpeechStarted("Which one?");
                });
                for(int i=0;i<60 && panel.voiceActivity==null;i++){waitForIdleSync();SystemClock.sleep(80);}
                if(!session.continuous() || panel.wantsVoice() || panel.voiceActivity==null)
                    throw new AssertionError("Restricted playback microphone did not open");
                backgroundVoiceOwner(panel,session,"playback controls");
                checks.putBoolean("playbackReleased",true);
                checks.putBoolean("noLateReopen",true);
                return;
            }

            runOnMainSync(()->{
                panel.transcript("stop listening");
                panel.voiceActivity.endVoice();
                panel.voiceFinal();
            });
            SystemClock.sleep(650);waitForIdleSync();
            if(session.active() || panel.wantsVoice() || panel.voiceActivity!=null)throw new AssertionError("Stop did not release microphone");
            checks.putBoolean("stopReleased",true);
            runOnMainSync(()->{
                panel.testVoiceTurn("start a conversation");
                panel.visualSpeechStarted("Which one?");
                panel.interruptPlayback(PlaybackCommands.OFFLINE);
                panel.visualSpeechFinished();
            });
            SystemClock.sleep(700);waitForIdleSync();
            if(session.active() || panel.wantsVoice() || panel.voiceActivity!=null || Hybrid.enabled(getTargetContext()))
                throw new AssertionError("Stale speech resumed after offline");
            checks.putBoolean("offlineStopped",true);
        }finally{runOnMainSync(HarnessService::stopLive);}
    }
    /** Fresh, unlocked emulator only. Exercise Keystore migration without a real profile. */
    private void memoryVault(Bundle checks)throws Exception{
        Context ctx=getTargetContext();
        String legacyName="pocket_local_memory_v1";
        java.io.File vault=new java.io.File(ctx.getNoBackupFilesDir(),"memory-v2.bin");
        SharedPreferences legacy=ctx.getSharedPreferences(legacyName,Context.MODE_PRIVATE);
        if(!Build.HARDWARE.matches("ranchu|goldfish") || DeviceMemory.locked(ctx)
                || !legacy.getAll().isEmpty() || vault.exists() || new java.io.File(vault+".bak").exists())
            throw new IllegalStateException("Fresh, unlocked test emulator required");
        String label="test migration", value="Synthetic northstar";
        if(!legacy.edit().putString(label,value).commit())throw new AssertionError("Could not seed fixture");
        DeviceMemory.migrate(ctx);
        java.util.Map<String,String> restored=DeviceMemory.snapshot(ctx);
        if(restored==null || !value.equals(restored.get(label)) || !vault.isFile()
                || !ctx.getSharedPreferences(legacyName,Context.MODE_PRIVATE).getAll().isEmpty())
            throw new AssertionError("Migration or legacy cleanup failed");
        byte[] encrypted=new android.util.AtomicFile(vault).readFully();
        String stored=new String(encrypted,"ISO-8859-1");
        if(stored.contains(label) || stored.contains(value))throw new AssertionError("Unsealed memory");
        checks.putBoolean("migrated",true);
        // Simulate interruption after encrypted commit and before removal of stale preferences.
        if(!ctx.getSharedPreferences(legacyName,Context.MODE_PRIVATE).edit().putString(label,"Old value").commit())
            throw new AssertionError("Could not seed stale fixture");
        if(!value.equals(DeviceMemory.snapshot(ctx).get(label)) ||
                !ctx.getSharedPreferences(legacyName,Context.MODE_PRIVATE).getAll().isEmpty())
            throw new AssertionError("Stale entry revived");
        checks.putBoolean("staleLegacyIgnored",true);
        if(!DeviceMemory.clear(ctx) || !DeviceMemory.snapshot(ctx).isEmpty())
            throw new AssertionError("Clear failed");
        checks.putBoolean("cleared",true);
    }

    @Override public void onStart(){
        Bundle checks=new Bundle();
        try {
            if("voiceLoop".equals(pace) || "voicePause".equals(pace)){voiceLoop(checks);finish(Activity.RESULT_OK,checks);return;}
            if("barSession".equals(pace)){barSession(checks);finish(Activity.RESULT_OK,checks);return;}
            if("memoryVault".equals(pace)){memoryVault(checks);finish(Activity.RESULT_OK,checks);return;}
            if("visual".equals(pace)){VisualCheck.run(this,checks);finish(Activity.RESULT_OK,checks);return;}
            Context ctx=getTargetContext();
            if("draftRegression".equals(pace) || "draftChoice".equals(pace)){draftRegression(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            String goal="Look in Demo Mail for train tickets and write a quick email";
            String lookup="{\"tool\":\"lookup\",\"app\":\"Demo Mail\",\"query\":\"train tickets\"}";
            if(!Hybrid.complex(goal) || !new Hybrid(goal,lookup,false).task.openResult ||
                !new Hybrid(goal,"{\"tool\":\"draft\",\"subject\":\"Train\",\"body\":\"8 AM\"}",true).draft ||
                !new Hybrid("Open Inbox in Demo Mail","{\"tool\":\"navigate\",\"app\":\"Demo Mail\",\"page\":\"Inbox\"}",false).task.navigate ||
                Hybrid.allowed("Find my password") || Hybrid.allowed("Do not search Demo Mail") ||
                !Hybrid.excerpt(java.util.Arrays.asList("OTP 234567"),"").isEmpty())throw new AssertionError("Hybrid routing");
            int rejected=0;
            for(String bad:new String[]{lookup,lookup.replace("Demo Mail","Wallet"),lookup.replace("train tickets","passwords"),
                lookup.replace("}",",\"send\":\"yes\"}"),lookup.replace("lookup","send"),
                lookup+" {}",lookup.replace("{","{\"tool\":\"send\","),lookup.replace('"','\''),"{\"tool\":\"answer\",\"text\":12}"}){
                try{new Hybrid(goal,bad,rejected==0);throw new AssertionError("Accepted invalid plan");}
                catch(org.json.JSONException expected){rejected++;}
            }
            checks.putInt("invalidPlansRejected",rejected);
            String envelope="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"test\"}}]}";
            if(!GoGateway.unpack(envelope).equals("test"))throw new AssertionError();
            try{GoGateway.unpack(envelope.replace("stop","length"));throw new AssertionError();}
            catch(org.json.JSONException expected){checks.putBoolean("truncationBlocked",true);}
            GoGateway cancelled=new GoGateway();cancelled.cancel();
            try{cancelled.call(ctx,"","","");throw new AssertionError();}
            catch(java.io.InterruptedIOException expected){checks.putBoolean("cancelledBeforeConnect",true);}
            if("interrupt".equals(pace) || "rooms".equals(pace) || "blind".equals(pace)){interruptTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("overlap".equals(pace)){overlapTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("speaker".equals(pace)){speakerTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("tour".equals(pace)){tourTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("streamSpeech".equals(pace)){streamSpeech(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("compareSpeech".equals(pace)){compareSpeech(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("speech74".equals(pace)){speech74(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("questions".equals(pace)){questionTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("preview".equals(pace)){previewTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if("suggest".equals(pace) || "explain".equals(pace)){delayTests(checks);finish(Activity.RESULT_OK,checks);return;}
            if(pace!=null){paceTest(ctx,checks);finish(Activity.RESULT_OK,checks);return;}
            if(timingTasks){delayTests(checks);finish(Activity.RESULT_OK,checks);return;}
            if(boardTasks){boards(checks);finish(Activity.RESULT_OK,checks);return;}
            if(spokenTasks){SpokenTasks.run(this,checks);finish(Activity.RESULT_OK,checks);return;}
            if(audioTasks){finish(AudioTasks.run(this,checks)?Activity.RESULT_OK:Activity.RESULT_CANCELED,checks);return;}
            GoalPolicy guide=new GoalPolicy(ctx.getAssets().open("policy.bin"));
            android.view.accessibility.AccessibilityNodeInfo editor=android.view.accessibility.AccessibilityNodeInfo.obtain();
            editor.setPackageName("example");editor.setEditable(true);editor.setVisibleToUser(true);
            editor.setEnabled(true);editor.setFocusable(true);editor.setClickable(true);
            editor.setBoundsInScreen(new android.graphics.Rect(0,0,250,80));
            editor.setText("private test value");editor.setContentDescription("private test description");
            editor.setViewIdResourceName("example:id/searchField");
            AccessibleScreen form=new AccessibleScreen("example / 9");
            form.read(editor,0);
            require(form.fields.size()==1 && form.fields.get(0).label.equals("Search"),"safe field metadata");
            require(form.buttons.isEmpty() && form.text.length()==0 && form.lines.isEmpty(),"field content isolation");
            GuideScreen prompt=new GuideScreen("example / 9",form);
            prompt.compose(guide,"search",new GoalPolicy.History());
            require(prompt.titles.contains("Focus Search") && !prompt.identity.contains("private"),"field proposal");
            require(new GuideScreen("example / 9",form,false).choices.isEmpty(),"automatic exclusion");
            form.read(editor,0);
            GuideScreen duplicates=new GuideScreen("example / 9",form);
            duplicates.compose(guide,"search",new GoalPolicy.History());
            require(duplicates.titles.isEmpty(),"duplicate field");
            editor.setPassword(true);
            AccessibleScreen hidden=new AccessibleScreen("example / 9");hidden.read(editor,0);editor.recycle();
            require(hidden.fields.isEmpty() && hidden.text.length()==0,"password field excluded");
            require(FieldLabel.get("Enter verification code","example:id/field")==null,"sensitive hint");
            require("Text field".equals(FieldLabel.get("private value",null)),"arbitrary hints redacted");
            checks.putBoolean("fields",true);
            AccessibleScreen searchList=new AccessibleScreen("example / 7");
            searchList.fields.add(form.fields.get(0));
            HarnessService.Node item=new HarnessService.Node();
            item.label="Alex · Project notes";item.role="android.widget.TextView";
            item.x2=500;item.y2=75;searchList.buttons.add(item);
            java.util.Set<String> blank=java.util.Collections.emptySet();
            GuideScreen results=new GuideScreen("example / 7",searchList);
            require(results.results("project",blank).isEmpty(),"non-row");
            item.resultRow=true;
            require(results.results("project",blank).size()==1,"one matching row");
            require(results.results("project",java.util.Collections.singleton(item.label)).isEmpty(),"old row");
            item.checkable=true;
            require(results.results("project",blank).isEmpty(),"toggle");
            item.checkable=false;item.label="Delete project notes";
            require(results.results("project",blank).isEmpty(),"destructive row");
            item.label="Alex · Project notes";searchList.buttons.add(item);
            require(results.results("project",blank).isEmpty(),"identical row titles");
            searchList.resultLists=1;
            require(results.results("project",blank).isEmpty(),"background matches excluded");
            searchList.buttons.remove(1);
            HarnessService.Node scoped=new HarnessService.Node();
            scoped.label=item.label;scoped.resultRow=true;scoped.inResults=true;
            searchList.buttons.add(scoped);
            require(results.results("project",blank).size()==1 &&
                results.results("project",blank).get(0)==scoped,"foreground search wins");
            searchList.resultLists=2;
            require(results.results("project",blank).isEmpty(),"ambiguous list");
            searchList.pageTitles.add(item.label);
            require(!results.opened(item.label),"title alone cannot verify list");
            searchList.resultLists=0;searchList.fields.clear();searchList.editable=true;
            require(!results.opened(item.label),"editor remains");
            searchList.editable=false;
            require(results.opened(item.label) && !results.opened("Another item"),"exact detail title");
            checks.putBoolean("results",true);
            GoalPolicy.History history=new GoalPolicy.History();
            AccessibleScreen example=new AccessibleScreen("example / 9");
            for(String label:new String[]{"Documents","Pictures","Delete","Transfer funds","Allow","Payment","Send"}){
                HarnessService.Node n=new HarnessService.Node();
                n.label=label;n.role="android.widget.Button";
                n.y1=example.buttons.size()*100;n.y2=n.y1+100;n.x2=500;
                example.buttons.add(n);
            }
            GuideScreen snapshot=new GuideScreen("example / 9",example);
            snapshot.compose(guide,"view my pictures",history);
            for(String name:snapshot.titles)require(name.equals("Documents") || name.equals("Pictures"),"unsafe choice");
            require(snapshot.titles.contains("Pictures"),"picture suggestion");
            history.add(snapshot.state,0,"Pictures");
            require(history.steps==1 && history.previous.equals("Pictures"),"update history");
            GuideScreen changed=new GuideScreen("example / 10",example);
            require(!changed.identity.equals(snapshot.identity),"window identity");
            example.headings.add("Pictures");
            require("Pictures".equals(snapshot.destination("find my pictures")),"destination heading");
            require(snapshot.destination("delete pictures").isEmpty(),"completion on wrong objective");
            AccessibleScreen routes=new AccessibleScreen("example / 15");
            HarnessService.Node tab=new HarnessService.Node();
            tab.label="Pictures";tab.role="android.widget.FrameLayout";tab.tab=true;
            tab.x2=160;tab.y2=90;
            routes.buttons.add(tab);
            GuideScreen one=new GuideScreen("example / 15",routes);
            one.compose(guide,"Open Pictures",new GoalPolicy.History());
            java.util.Set<String> none=java.util.Collections.emptySet();
            require(one.route("Pictures",none,0)!=null,"unique tab");
            require(one.route("Pictures",java.util.Collections.singleton("pictures"),0)==null,"no loops");
            tab.tab=false;
            require(one.route("Pictures",none,0)==null,"untyped button");
            tab.preference=true;tab.checkable=true;
            require(one.route("Pictures",none,0)==null,"no toggles");
            tab.checkable=false;
            GuideScreen child=new GuideScreen("example / 15",routes);
            child.compose(guide,"Open Pictures archive",new GoalPolicy.History());
            require(child.route("Pictures archive",none,0)!=null,"unique parent");
            require(child.route("Picturesque archive",none,0)==null,"whole words only");
            routes.buttons.add(tab);
            require(child.route("Pictures archive",none,0)==null,"ambiguous parent");
            require(one.route("Pictures",none,0)==null,"ambiguous rows");
            routes.buttons.remove(1);
            tab.label="Delete Pictures";
            require(one.route("Delete Pictures",none,0)==null,"no destructive labels");
            routes.buttons.add(tab);routes.scrollable=true;routes.backward=true;
            GuideScreen end=new GuideScreen("example / 15",routes);
            end.compose(guide,"Open Archive",new GoalPolicy.History());
            require(end.route("Archive",none,0)!=null && end.route("Archive",none,0).op==2,"restore from bottom");
            require(end.route("Archive",none,-3)==null,"scroll bound");
            require(end.route("Archive",none,1)==null,"no automatic reversal");
            checks.putBoolean("autonav",true);
            checks.putBoolean("guide",true);
            Grounder ranker=new Grounder(ctx.getAssets().open("ground.bin"));
            java.util.List<Grounder.Row> rows=java.util.Arrays.asList(
                new Grounder.Row("Account","","android.widget.Button",0,80,600,180),
                new Grounder.Row("Search","","android.widget.Button",0,220,600,320));
            float[][] pairs=Grounder.features("find search","",rows);
            require(ranker.score(pairs[1])>ranker.score(pairs[0]),"named target");
            checks.putBoolean("grounder",true);
            switchChecks(ctx);checks.putBoolean("switchPolicy",true);
            replay(ctx,checks);
            replayBoard(ctx,checks);
            replayNames(ctx,checks);
            diagramChecks(ctx,checks);
            boolean voice=Offline.selfTest(ctx).equalsIgnoreCase("open clock");
            checks.putBoolean("speech",voice);
            boolean clock=ClockIntent.dryRun();
            checks.putBoolean("clock",clock);
            boolean model=Offline.english(ctx).plan("Open Settings then tap Display").size()==2;
            checks.putBoolean("planner",model);
            boolean battery=PhoneActions.run(ctx,PhoneCommand.parse("check my battery",Calendar.getInstance())).startsWith("Battery");
            checks.putBoolean("battery",battery);
            LiveReply combined=LiveReply.infer(ctx,"Preview set a 15 minute timer and open Calendar");
            boolean two=combined!=null && combined.title.equals("2 steps") &&
                combined.body.contains("Timer for 15 min") && combined.body.contains("Open Calendar") &&
                combined.suggestions.length==1 && combined.suggestions[0].equals("Start a 15 minute timer");
            checks.putBoolean("twoSteps",two);
            LiveReply repeated=LiveReply.infer(ctx,"Preview set timers for 5 and 15 minutes");
            boolean list=repeated!=null && repeated.suggestions.length==2 && repeated.body.contains("Timer for 5 min");
            checks.putBoolean("repeated",list);
            LiveReply quoted=LiveReply.infer(ctx,"Preview she wrote open Calendar");
            LiveReply negative=LiveReply.infer(ctx,"Preview do not set the alarm");
            boolean inert=quoted!=null && negative!=null && quoted.suggestions.length==0 &&
                negative.suggestions.length==0 && quoted.title.startsWith("What") && negative.title.startsWith("What");
            checks.putBoolean("clarify",inert);
            LiveReply music=LiveReply.infer(ctx,"Preview play Earth, Wind and Fire");
            boolean title=music!=null && music.body.equals("Play Earth, Wind and Fire");
            checks.putBoolean("title",title);
            LiveReply fixed=LiveReply.infer(ctx,"Preview start a timer for 26 minutes, wait make it 14 minutes");
            boolean repair=fixed!=null&&fixed.suggestions.length==1&&fixed.suggestions[0].equals("Start a 14 minute timer");
            checks.putBoolean("repair",repair);
            LiveReply undo=LiveReply.infer(ctx,"Preview start a 19 minute timer, forget it");
            boolean undoOk=undo!=null&&undo.suggestions.length==0&&undo.title.startsWith("What");
            checks.putBoolean("withdrawn",undoOk);
            LiveReply literal=LiveReply.infer(ctx,"Preview write down table seven, I mean table nine");
            boolean copy=literal!=null&&literal.body.contains("table seven, I mean table nine");
            checks.putBoolean("verbatim",copy);
            LiveReply unsupported=LiveReply.infer(ctx,"Preview turn off the dining room lights");
            boolean reject=unsupported!=null && unsupported.title.startsWith("What") && unsupported.suggestions.length==0;
            checks.putBoolean("homeLights",reject);
            LiveReply torch=LiveReply.infer(ctx,"Preview turn on my phone flashlight");
            boolean flash=torch!=null && torch.body.contains("Flashlight") && torch.body.contains("on");
            checks.putBoolean("phoneLight",flash);
            LiveReply forecast=PlanCard.suggest(ctx,"Will it rain in Boston tomorrow?");
            boolean weather=forecast!=null && forecast.suggestions.length==1 && forecast.suggestions[0].equals("Search for Will it rain in Boston tomorrow");
            checks.putBoolean("weatherDraft",weather);
            LiveReply song=PlanCard.suggest(ctx,"play Earth, Wind and Fire");
            boolean playable=song!=null && song.suggestions.length==1 && song.suggestions[0].equals("Play music for Earth, Wind and Fire");
            checks.putBoolean("musicDraft",playable);
            boolean refuse=true;
            for(String line:new String[]{"don't play music","she said play a song","play jazz then open camera","play jazz, never mind","my password is secret","send a message to Max","play music if I ask"})
                if(PlanCard.suggest(ctx,line)!=null)refuse=false;
            if(Drafts.suggest("when is the next movie",new Decoder.Call("media_control").put("action","next"))!=null)refuse=false;
            if(Drafts.suggest("play jazz",new Decoder.Call("play_music").put("query","rock"))!=null)refuse=false;
            checks.putBoolean("draftGuard",refuse);
            finish(weather && playable && refuse && reject && flash && repair && undoOk && copy && voice && clock && model && battery && two && list && inert && title?Activity.RESULT_OK:Activity.RESULT_CANCELED,checks);
        }catch(Throwable t){
            checks.putString("error",t.toString());finish(Activity.RESULT_CANCELED,checks);
        }
    }
}
