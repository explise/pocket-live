package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class BoardActivity extends Activity {
    private static final int INK=0xff142d29, GREEN=0xff126b55, PAPER=0xfffbfaf5;
    private static final int[] TINT={0xffffe8a3,0xffc3eee0,0xffdcd5fc,0xffffd1ba,0xffc7e5ff,0xfff4cbe2};
    private final BoardNotes board=new BoardNotes();
    private SharedPreferences prefs;
    private String key;
    private LiveStyle style;
    private Typeface display;
    private TextView title,meta,hint,button,viewButton;
    private ScrollView scroll;
    private LinearLayout rows,dock;
    private ImageButton micIcon;
    BoardMic mic;
    private boolean startWhenReady;
    private boolean foreground;
    private int dp(int n){return style.dp(n);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=style.label(s,size,color);t.setTypeface(style.font(bold));t.setIncludeFontPadding(false);return t;
    }
    private LinearLayout line(){
        LinearLayout v=new LinearLayout(this);v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    // Resolve only after an explicit draft request. Keep text in Pocket Live until reviewed.
    static boolean reviewNotes(Context c,String raw,BoardNotes current,boolean spoken){
        String selection=BoardNotes.draftSelection(raw,spoken);
        if(selection==null)return false;
        if(c.getSystemService(KeyguardManager.class).isKeyguardLocked()){
            Toast.makeText(c,"Unlock to review your notes",Toast.LENGTH_SHORT).show();return true;
        }
        BoardNotes source=current;
        if(source==null){
            SharedPreferences store=c.getSharedPreferences("whiteboards",MODE_PRIVATE);
            String id=store.getString("latest","");
            source=new BoardNotes();
            try{
                JSONObject saved=new JSONObject(store.getString(id,"{}"));
                JSONArray notes=saved.getJSONArray("notes");
                for(int i=0;i<notes.length();i++)source.notes.add(notes.getString(i));
                source.title=saved.optString("title","Untitled");
                source.checklist=saved.optBoolean("checklist",false);
                JSONArray checked=saved.optJSONArray("checked");
                if(checked!=null)for(int i=0;i<checked.length();i++){
                    int at=checked.optInt(i,-1);
                    if(at>=0 && at<source.notes.size())source.checked.set(at);
                }
            }catch(JSONException malformed){
                Toast.makeText(c,"No saved notes to draft from",Toast.LENGTH_SHORT).show();return true;
            }
        }
        String body=source.selectedNotes(selection);
        if(body==null || body.trim().isEmpty() || body.length()>2000){
            Toast.makeText(c,body!=null && body.length()>2000?"Too long. Try a single note.":"No matching note",Toast.LENGTH_SHORT).show();
            return true;
        }
        String title=selection.equals("all") && !source.title.equals("Untitled")?source.title:"Whiteboard notes";
        DraftActivity.launchReview(c,"",title,body,spoken);
        return true;
    }
    static boolean launch(Context c,String raw,boolean spoken){
        boolean draw=Sketch.request(raw) || spoken && Sketch.words(raw).equals("started diagram");
        BoardNotes.Request mode=draw?BoardNotes.Request.CREATE:BoardNotes.request(raw);
        BoardLookup named=mode==BoardNotes.Request.NONE?BoardLookup.parse(raw,spoken):null;
        if(named==null && mode==BoardNotes.Request.NONE)return false;
        if(named!=null)mode=named.create?(named.list?BoardNotes.Request.NEW_LIST:BoardNotes.Request.CREATE):
            named.listen?BoardNotes.Request.RESUME:BoardNotes.Request.SHOW;
        Intent intent=new Intent(c,BoardActivity.class).putExtra("mode",mode.name());
        if(draw)intent.putExtra("diagram",true);
        if(named!=null)intent.putExtra("named",raw).putExtra("spoken",spoken);
        if(!(c instanceof Activity))intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{c.startActivity(intent);HarnessService.stopLive();return true;}
        catch(ActivityNotFoundException|SecurityException unavailable){return false;}
    }
    static void fromReviewedTitle(Context context,String title,boolean checklist,long deadline){
        String token=BoardHandoff.offer(title,context.getPackageName(),checklist,SystemClock.elapsedRealtime(),deadline);
        new Handler(Looper.getMainLooper()).postDelayed(()->BoardHandoff.revoke(token),15000);
        try{context.startActivity(new Intent(context,BoardActivity.class)
            .putExtra("mode",(checklist?BoardNotes.Request.NEW_LIST:BoardNotes.Request.CREATE).name())
            // NEW_TASK alone can foreground a previous board and drop the new extras.
            // Each accepted title belongs to a fresh document, saved in the board picker.
            .putExtra("handoff",token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));}
        catch(RuntimeException error){BoardHandoff.revoke(token);throw error;}
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        style=new LiveStyle(this);
        display=Build.VERSION.SDK_INT>=26?getResources().getFont(R.font.display):Typeface.SERIF;
        prefs=getSharedPreferences("whiteboards",MODE_PRIVATE);
        BoardNotes.Request mode=BoardNotes.Request.valueOf(getIntent().getStringExtra("mode"));
        key=state!=null?state.getString("board"):mode==BoardNotes.Request.CREATE || mode==BoardNotes.Request.NEW_LIST?
            null:(mode==BoardNotes.Request.SHOW_LIST || mode==BoardNotes.Request.RESUME_LIST)?newestList():prefs.getString("latest",null);
        String named=getIntent().getStringExtra("named");
        if(named!=null && (state==null || state.getBoolean("picking"))){
            lookup=BoardLookup.parse(named,getIntent().getBooleanExtra("spoken",false));
            if(!lookup.create){
                key=null;search();
                if(matches.size()==1 && lookup.exact(matches.get(0))){
                    key=matches.get(0).id;matches=null;
                }
            }
        }
        load(key);
        if(getIntent().getBooleanExtra("diagram",false) && (state==null || !prefs.contains(key))){
            sketch=new Sketch();showMap=true;board.title="Live diagram";save();
        }
        if(state!=null)board.checklist=state.getBoolean("list");
        else if(mode==BoardNotes.Request.NEW_LIST || mode==BoardNotes.Request.SHOW_LIST || mode==BoardNotes.Request.RESUME_LIST)board.checklist=true;
        if(lookup!=null && lookup.create){board.title=lookup.title;save();}
        String reviewed=null;
        if(state==null && getIntent().hasExtra("handoff")){
            if((mode!=BoardNotes.Request.CREATE && mode!=BoardNotes.Request.NEW_LIST)
                    || getIntent().hasExtra("reviewedItems") || !board.notes.isEmpty()){finish();return;}
            reviewed=BoardHandoff.claim(getIntent().getStringExtra("handoff"),getPackageName(),
                board.checklist,SystemClock.elapsedRealtime(),!DeviceMemory.locked(this));
            if(reviewed==null){finish();return;}
        }
        java.util.ArrayList<String> items=getIntent().getStringArrayListExtra("reviewedItems");
        if(state==null && mode==BoardNotes.Request.NEW_LIST && items!=null && board.notes.isEmpty()){
            board.title="Action items";
            board.notes.addAll(items);
            save();
        }
        if(state==null && reviewed!=null && board.notes.isEmpty()
                && (mode==BoardNotes.Request.CREATE || mode==BoardNotes.Request.NEW_LIST)){
            // Input is data. Never run a screen label through the board command parser.
            board.notes.add(reviewed);
            save();
            load(key);
            if(board.checklist!=(mode==BoardNotes.Request.NEW_LIST) ||
                    board.notes.size()!=1 || !reviewed.equals(board.notes.get(0))){
                Toast.makeText(this,"Couldn’t verify the new board.",Toast.LENGTH_SHORT).show();
                finish();return;
            }
        }
        getWindow().setStatusBarColor(PAPER);getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        LinearLayout page=new LinearLayout(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                super.onDraw(c);p.setColor(0xffd9dfd8);
                for(int y=dp(76);y<getHeight();y+=dp(21))
                    for(int x=dp(12);x<getWidth();x+=dp(21))c.drawCircle(x,y,getResources().getDisplayMetrics().density*.82f,p);
            }
        };
        page.setWillNotDraw(false);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(PAPER);
        LinearLayout bar=line();bar.setPadding(dp(17),dp(9),dp(12),dp(4));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_live);logo.setColorFilter(GREEN);
        bar.addView(logo,dp(26),dp(26));
        TextView name=text("Whiteboard",18,INK,true);name.setPadding(dp(8),0,0,0);bar.addView(name,flex());
        viewButton=text("Checklist",14,GREEN,true);
        viewButton.setPadding(dp(9),dp(14),dp(9),dp(14));viewButton.setOnClickListener(v->toggleMode());bar.addView(viewButton);
        TextView history=text("Boards",15,GREEN,true);
        history.setPadding(dp(12),dp(14),dp(12),dp(14));history.setOnClickListener(v->history());bar.addView(history);
        page.addView(bar);
        scroll=new ScrollView(this);scroll.setClipToPadding(false);
        rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(21),dp(36),dp(21),dp(24));
        scroll.addView(rows);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        dock=line();dock.setPadding(dp(14),dp(10),dp(10),dp(10));
        dock.setBackground(style.surface(INK,35));dock.setElevation(dp(4));
        micIcon=style.icon(R.drawable.ic_mic,"Start dictation",false);
        micIcon.setColorFilter(0xff9ff4d9);
        dock.addView(micIcon);
        hint=text("",15,Color.WHITE,false);hint.setPadding(dp(3),0,dp(6),0);
        hint.setMaxLines(3);hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        dock.addView(hint,flex());
        button=style.action("Done");dock.addView(button);
        button.setOnClickListener(v->toggle());micIcon.setOnClickListener(v->toggle());
        LinearLayout.LayoutParams box=new LinearLayout.LayoutParams(-1,-2);box.setMargins(dp(16),dp(8),dp(16),dp(20));
        page.addView(dock,box);setContentView(page);render(false);pauseMic(null);
        startWhenReady=items==null && reviewed==null && state==null && (matches!=null ? getIntent().getBooleanExtra("spoken",false) : (mode!=BoardNotes.Request.SHOW && mode!=BoardNotes.Request.SHOW_LIST));
    }
    private Sketch sketch;
    private SketchView diagram;
    private TextView caption;
    private boolean showMap,cloudDrawing,offerDrawing;
    private final Deque<Sketch> past=new ArrayDeque<>();
    private static final java.util.concurrent.ExecutorService DRAW=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final String drawSession=UUID.randomUUID().toString();
    private GoGateway drawing,answering;
    private void cancelAnswer(){
        if(answering!=null){answering.cancel();answering=null;}
    }
    // Narration is saved immediately. An edit joins the transcript only once
    // its references resolve against the graph at its position in the queue.
    private static final class Turn {
        final String line;
        final boolean edit;
        Turn(String line,boolean edit){this.line=line;this.edit=edit;}
    }
    private final ArrayDeque<Turn> narration=new ArrayDeque<>();
    private int pendingNotes(){
        int count=0;
        for(Turn t:narration)if(!t.edit)count++;
        return count;
    }
    private void rebasePending(){
        int count=pendingNotes();
        for(int i=0;i<count;i++)past.pop();
        for(int i=0;i<count;i++)past.push(sketch);
    }


    private SketchEdit choice;
    private SketchQuery query;
    private DiagramTour tour;
    private boolean autoplay,tourVoice;

    private boolean finishingDiagram;
    private final Handler drawingClock=new Handler(Looper.getMainLooper());
    private final Runnable finishTimeout=()->{
        if(finishingDiagram)pauseMic("Notes saved · Diagram update timed out");
    };
    private void stopDrawing(){
        cancelAnswer();
        drawingClock.removeCallbacks(finishTimeout);
        finishingDiagram=false;choice=null;query=null;tour=null;autoplay=false;
        if(drawing!=null)drawing.cancel();
        drawing=null;narration.clear();cloudDrawing=false;offerDrawing=false;
    }
    private void refreshSketch(boolean animate){
        if(diagram==null || !showMap)return;
        if(tour!=null && tour.graph!=sketch){tour=null;autoplay=false;}
        if(query!=null && query.graph!=sketch)query=null;
        caption.setMaxLines(query!=null && query.kind.matches("preview|answer")?Integer.MAX_VALUE:3);
        if(query!=null){
            boolean step=tour!=null && tour.current()==query;
            String status=step?tour.progress().toUpperCase(Locale.US):query.kind.toUpperCase(Locale.US);
            meta.setText(query.kind.equals("answer")?"DEEPSEEK    /    ANSWER":"ON DEVICE    /    "+status+(cloudDrawing?"    /    DEEPSEEK ON":""));
            diagram.highlight(query);
            caption.setVisibility(View.VISIBLE);
            if(query.kind.equals("answer")){
                String label=query.proposal==null?"DeepSeek  ·  ":"DeepSeek preview  ·  ";
                android.text.SpannableString copy=new android.text.SpannableString(label+query.answer);
                copy.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,label.length(),0);
                copy.setSpan(new android.text.style.ForegroundColorSpan(0xff09674f),0,label.length(),0);
                caption.setText(copy);
            }else caption.setText(query.answer);
            return;
        }
        int n=sketch.labels.size();
        meta.setText((cloudDrawing?"DEEPSEEK":"ON DEVICE")+"    /    "+n+(n==1?" IDEA":" IDEAS")+"    /    "+sketch.edges()+" LINKS");
        diagram.set(sketch,animate,choice==null?Collections.emptyList():choice.choices);
        caption.setVisibility(board.notes.isEmpty() || (mic!=null && !cloudDrawing) ? View.VISIBLE : View.GONE);
        caption.setText(choice!=null?BoardNotes.clean(choice.request):board.notes.isEmpty()?"Try “Audio and video go into the model”"+(Hybrid.enabled(this)?"\nFor free-form speech, say “Draw with DeepSeek”":""):board.notes.get(board.notes.size()-1));
        if(animate)scroll.post(()->{
            if(diagram!=null && diagram.getBottom()>scroll.getHeight())scroll.fullScroll(View.FOCUS_DOWN);
        });
    }
    private void drawMap(){
        viewButton.setText("Notes");
        meta=text("",11,GREEN,true);meta.setLetterSpacing(.11f);rows.addView(meta);
        title=text(board.title,36,INK,false);title.setTypeface(display);
        title.setLetterSpacing(-.03f);title.setPadding(0,dp(11),0,dp(10));title.setOnClickListener(v->edit(-1));rows.addView(title);
        diagram=new SketchView(this,style);
        rows.addView(diagram,new LinearLayout.LayoutParams(-1,-2));
        caption=text("",16,0xff46635b,false);caption.setGravity(Gravity.CENTER);caption.setMaxLines(3);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setLineSpacing(dp(3),1);
        caption.setPadding(dp(8),dp(4),dp(8),dp(12));rows.addView(caption);
        refreshSketch(false);
    }
    private void queueSketch(String line,boolean edit){
        if(!edit && (!Hybrid.diagramAllowed(line) || Hybrid.sensitive(sketch.labels.toString()))){
            stopDrawing();refreshSketch(false);hint.setText("Kept on device · DeepSeek off");return;
        }
        if(narration.size()>=6){
            stopDrawing();refreshSketch(false);hint.setText("Saved locally · DeepSeek fell behind");return;
        }
        narration.addLast(new Turn(line,edit));
        if(drawing==null)advanceDrawing();
        else hint.setText("Drawing · "+narration.size()+" queued");
    }
    private void advanceDrawing(){
        while(!narration.isEmpty()){
            Turn turn=narration.peekFirst();
            if(!turn.edit){
                Sketch local=sketch.direct(turn.line);
                if(local==null)break;
                narration.removeFirst();
                sketch=local;rebasePending();save();refreshSketch(true);
                hint.setText("Drawn locally · DeepSeek on");
                continue;
            }
            narration.removeFirst();
            handleEdit(SketchEdit.parse(sketch,turn.line));
            if(choice!=null){
                if(finishingDiagram)pauseMic("Edit needs a choice · Notes saved");
                return;
            }
        }
        if(narration.isEmpty()){
            if(finishingDiagram)pauseMic("Diagram saved on this device");
            return;
        }
        if(!Hybrid.enabled(this) || Hybrid.sensitive(sketch.labels.toString())){
            if(finishingDiagram)pauseMic("Notes saved · Sharing off");
            else{stopDrawing();refreshSketch(false);hint.setText("Kept on device · DeepSeek off");}
            return;
        }
        String batch=narration.removeFirst().line;
        Sketch base=sketch;
        GoGateway request=new GoGateway();drawing=request;
        if(finishingDiagram)finishingHint();
        else hint.setText("DeepSeek · Drawing…");
        DRAW.execute(()->{
            Sketch answer=null;
            try{answer=request.draw(getApplicationContext(),drawSession,base,batch);}catch(Exception ignored){}
            Sketch result=answer;
            runOnUiThread(()->{
                if(request!=drawing || !foreground || !cloudDrawing)return;
                drawing=null;
                if(result==null || !Hybrid.enabled(this)){
                    if(finishingDiagram)pauseMic("Notes saved · Diagram update failed");
                    else{stopDrawing();refreshSketch(false);hint.setText("Saved locally · DeepSeek unavailable");}
                    return;
                }
                sketch=result.reconcile(base,batch);
                rebasePending();
                save();refreshSketch(true);
                hint.setText("DeepSeek · Listening");
                advanceDrawing();
            });
        });
    }
    private void handleEdit(SketchEdit edit){
        choice=null;
        if(!edit.choices.isEmpty()){
            int[] levels=sketch.levels();
            int[] columns=sketch.columns(levels);
            edit.choices.sort(Comparator.comparingInt(i->levels[i]*Sketch.MAX+columns[i]));
            choice=edit;
        }else if(edit.result!=null){
            int later=pendingNotes();
            for(int i=0;i<later;i++)past.pop();
            past.push(sketch);
            board.notes.add(board.notes.size()-later,BoardNotes.clean(edit.request));
            sketch=edit.result;
            for(int i=0;i<later;i++)past.push(sketch);
            if(past.size()>40)past.removeLast();
            save();
        }
        if(!showMap){showMap=true;render(false);}else refreshSketch(edit.result!=null);
        if(choice!=null){
            int first=choice.choices.get(0);
            scroll.post(()->{
                if(choice==edit && diagram!=null && first<diagram.getChildCount())
                    scroll.smoothScrollTo(0,Math.max(0,diagram.getTop()+diagram.getChildAt(first).getTop()-dp(80)));
            });
        }
        hint.setText(edit.message+(edit.result!=null && !finishingDiagram?" · Say “Undo”":""));
    }
    private boolean exporting;
    private void exportDiagram(){
        if(Build.VERSION.SDK_INT<29){hint.setText("Export needs Android 10 or newer");return;}
        if(exporting){hint.setText("Already exporting…");return;}
        if(drawing!=null || !narration.isEmpty()){
            hint.setText("Still drawing · Ask again when ready");return;
        }
        if(sketch.labels.isEmpty()){hint.setText("Draw something first");return;}
        Sketch snapshot=new Sketch(sketch);
        String title=board.title;
        exporting=true;
        hint.setText("Saving to Downloads…");
        CharSequence status=hint.getText();
        DRAW.execute(()->{
            String message;
            try{message="Downloads · "+DiagramExport.save(getContentResolver(),title,snapshot);}
            catch(Exception e){message="Export failed · Check available storage";}
            String result=message;
            runOnUiThread(()->{
                exporting=false;
                if(!foreground || isFinishing() || isDestroyed())return;
                if(hint.getText()==status)hint.setText(result);
                else android.widget.Toast.makeText(this,result,android.widget.Toast.LENGTH_SHORT).show();
            });
        });
    }
    private boolean spokenAnswers;
    private int voiceTurn;
    void interruptSpeech(int command){
        if(!foreground || mic==null || !mic.held() || speaker==null)return;
        int ticket=++voiceTurn;
        BoardMic active=mic;
        spokenAnswers=false;autoplay=false;tourVoice=false;
        speaker.close();speaker=null;
        if(command==PlaybackCommands.OFFLINE){stopDrawing();refreshSketch(false);}
        hint.setText("Speech stopped");
        // Drain the tail of both voices before returning to ordinary dictation.
        drawingClock.postDelayed(()->{
            if(ticket!=voiceTurn || mic!=active || !foreground)return;
            active.hold(false);
            hint.setText(cloudDrawing?"Listening · DeepSeek on":"Listening · On device");
        },360);
    }
    private BoardVoice speaker;
    private void closeSpeaker(){
        voiceTurn++;
        spokenAnswers=false;autoplay=false;tourVoice=false;
        if(speaker!=null){speaker.close();speaker=null;}
        if(mic!=null)mic.hold(false);
    }
    private void speakAnswer(String line){
        if(!foreground || mic==null || mic.held() || finishingDiagram)return;
        if(Hybrid.sensitive(line)){autoplay=false;hint.setText("Private answer · On screen only");return;}
        BoardMic active=mic;
        voiceTurn++;
        ReplyEcho reference=active.startPlayback(line);
        boolean touring=tour!=null && tour.current()==query;
        hint.setText((touring?tour.progress():"Speaking")+" · Say “Stop speaking”");
        if(speaker==null)speaker=new BoardVoice(this,ok->{
            int ticket=voiceTurn;
            if(!ok){spokenAnswers=false;tourVoice=false;speaker=null;}
            drawingClock.postDelayed(()->{
                if(ticket!=voiceTurn || mic!=active || !foreground || !active.held())return;
                active.hold(false);
                if(autoplay){
                    if(ok && tour!=null && tour.current()==query && tour.move(1)){
                        showStep();return;
                    }
                    autoplay=false;
                    if(ok){hint.setText("Walkthrough finished · Listening");return;}
                }
                hint.setText(ok?"Listening · Ask another question":"No offline English voice · Listening");
            },240);
        });
        speaker.say(line,reference);
    }
    private boolean voiceControl(String text){
        int command=SketchQuery.voiceCommand(text);
        if(command==0)return false;
        if(command<0){closeSpeaker();hint.setText("Spoken answers off · Listening");return true;}
        if(command==1)spokenAnswers=true;
        if(query!=null)speakAnswer(query.spoken());
        else if(command==1)speakAnswer("Spoken answers on.");
        else hint.setText("Ask a diagram question first");
        return true;
    }
    private void showStep(){
        query=tour.current();
        if(!showMap){showMap=true;render(false);}else refreshSketch(false);
        SketchQuery shown=query;
        scroll.post(()->{
            if(query!=shown || !showMap || diagram==null)return;
            int top=Integer.MAX_VALUE,bottom=0;
            for(int i=shown.boxes.nextSetBit(0);i>=0;i=shown.boxes.nextSetBit(i+1)){
                View box=diagram.getChildAt(i);
                if(box==null)return;
                top=Math.min(top,box.getTop());bottom=Math.max(bottom,box.getBottom());
            }
            int y=diagram.getTop()+Math.max(0,(top+bottom-scroll.getHeight())/2);
            scroll.smoothScrollTo(0,diagram.getBottom()<=scroll.getHeight()?0:y);
        });
        hint.setText(tour.progress()+" · Say “Next step” or “Go back”");
        if(mic==null)autoplay=false;
        if(autoplay || spokenAnswers || tourVoice)speakAnswer(shown.spoken());
        else caption.announceForAccessibility(shown.answer);
    }
    private boolean tourCommand(String text){
        DiagramTour.Command command=DiagramTour.command(text);
        if(tour!=null && Sketch.words(text).equals("and the walk through"))command=DiagramTour.Command.EXIT;
        boolean start=command==DiagramTour.Command.START || command==DiagramTour.Command.TALK;
        if(!start && (command==DiagramTour.Command.NONE || tour==null))return false;
        if(start){
            if(drawing!=null){hint.setText("Still drawing · Ask again when ready");return true;}
            if(sketch.labels.isEmpty()){hint.setText("Draw something first");return true;}
            tour=new DiagramTour(sketch);
            tourVoice=command==DiagramTour.Command.TALK;
            autoplay=tourVoice || spokenAnswers && !SketchQuery.normalize(text).endsWith("first step");
        }else{
            autoplay=false;
            switch(command){
                case EXIT:
                    tour=null;query=null;refreshSketch(false);hint.setText("Walkthrough ended");return true;
                case RESUME:
                    autoplay=tourVoice || spokenAnswers;
                    if(!tour.move(1))tour.index=0;
                    break;
                case NEXT:
                    if(!tour.move(1)){hint.setText("Last step · Say “Go back”");return true;}
                    break;
                case BACK:
                    if(!tour.move(-1)){hint.setText("First step · Say “Next step”");return true;}
                    break;
                default:break;
            }
        }
        showStep();return true;
    }
    private void explain(String text){
        if(!cloudDrawing || !Hybrid.enabled(this)){
            hint.setText(Hybrid.enabled(this)?"For explanations say “Draw with DeepSeek”":"Try a path or a feedback loop");
            return;
        }
        if(sketch.labels.isEmpty()){hint.setText("Draw a few boxes first");return;}
        if(!Hybrid.diagramAllowed(text) || Hybrid.sensitive(sketch.labels.toString())){
            hint.setText("Question kept on device");return;
        }
        Sketch base=sketch;
        if(SketchQuery.suggest(text)){
            String name=SketchQuery.requestedName(text);
            if(!name.isEmpty() && sketch.find(name)>=0){
                SketchQuery existing=SketchQuery.parse(sketch,"circle "+name,sketch.focus);
                existing.answer=name+" is already on this board.";
                showAnswer(existing);return;
            }
            if(sketch.labels.size()>=Sketch.MAX || sketch.edges()>=40){
                hint.setText("This diagram is full");return;
            }
        }
        SketchQuery previous=query;
        if(query!=null && query.proposal!=null){query=null;refreshSketch(false);}
        GoGateway request=new GoGateway();answering=request;
        hint.setText("DeepSeek · Thinking…");
        DRAW.execute(()->{
            SketchQuery result=null;
            try{result=request.explain(getApplicationContext(),drawSession,base,previous,text);}
            catch(Exception ignored){}
            SketchQuery answer=result;
            runOnUiThread(()->{
                if(request!=answering)return;
                answering=null;
                if(!foreground || !cloudDrawing || base!=sketch || !Hybrid.enabled(this))return;
                if(answer==null){hint.setText("Couldn’t verify the answer · Try again");return;}
                showAnswer(answer);
            });
        });
    }
    private boolean askDiagram(String text){
        if(SketchQuery.clear(text) || (query!=null && query.kind.equals("preview") &&
                Sketch.words(text).matches("(?:and|stop|close|exit) (?:the )?preview"))){
            tour=null;autoplay=false;query=null;refreshSketch(false);hint.setText("Highlights cleared");return true;
        }
        SketchQuery question=SketchQuery.parse(sketch,text,query!=null?query.focus:sketch.focus);
        boolean general=SketchQuery.conversational(text);
        if(drawing!=null && (question!=null || general || SketchQuery.looksLikeQuestion(text))){
            hint.setText("Still drawing · Ask again when ready");return true;
        }
        if(question==null && general){explain(text);return true;}
        if(question==null && SketchQuery.looksLikeQuestion(text)){
            hint.setText("Try “What comes before…” and a box name");return true;
        }
        if(question==null && query!=null && !query.choices.isEmpty()){
            if(Sketch.words(text).matches("cancel|never mind|neither|go back|forget it")){
                query=null;refreshSketch(false);hint.setText("Cancelled");return true;
            }
            query.choose(text);question=query;
        }
        if(question==null){
            if(query!=null){query=null;refreshSketch(false);}
            return false;
        }
        return showAnswer(question);
    }
    private boolean showAnswer(SketchQuery question){
        tour=null;autoplay=false;
        query=question;
        if(!showMap){showMap=true;render(false);}else refreshSketch(false);
        hint.setText(query.proposal!=null?"Say “Add it there” or “Skip it”":query.choices.isEmpty()?"Say “Clear highlights” to return":query.answer);
        if(spokenAnswers)speakAnswer(query.spoken());
        else caption.announceForAccessibility(query.answer);
        SketchQuery shown=query;
        scroll.post(()->{
            if(query!=shown || diagram==null || !showMap)return;
            if(shown.kind.equals("circle") && !shown.boxes.isEmpty()){
                View target=diagram.getChildAt(shown.focus);
                scroll.smoothScrollTo(0,Math.max(0,diagram.getTop()+(int)target.getY()-scroll.getHeight()/3));
            }else if(shown.choices.isEmpty())scroll.fullScroll(View.FOCUS_DOWN);
            else{
                View first=diagram.getChildAt(shown.choices.get(0));
                if(first!=null)scroll.smoothScrollTo(0,Math.max(0,diagram.getTop()+first.getTop()-dp(80)));
            }
        });
        return true;
    }
    private void sketchLine(String text){
        String s=Sketch.words(text);
        if(answering!=null){
            cancelAnswer();
            if(s.matches("cancel|never mind|forget it|cancel (?:the )?answer")){
                hint.setText("Answer cancelled · Listening");return;
            }
        }
        if(choice!=null && !Sketch.stopSharing(text)){
            choice.answer(text);handleEdit(choice);
            if(choice==null && !narration.isEmpty())advanceDrawing();
            return;
        }
        if(choice!=null){
            choice=null;stopDrawing();refreshSketch(false);hint.setText("Edit cancelled · On device");return;
        }
        if(Sketch.drawingMode(text)){
            query=null;
            refreshSketch(false);
            if(!Hybrid.enabled(this)){hint.setText("Enable DeepSeek in Pocket Live first");return;}
            if(cloudDrawing){hint.setText("DeepSeek already on");return;}
            offerDrawing=true;hint.setText("Share diagram + speech with DeepSeek? Say “Share narration”");return;
        }
        boolean grant=s.matches("share (?:my )?narration");
        if(offerDrawing || grant){
            if(cloudDrawing){hint.setText("DeepSeek already on");return;}
            boolean ok=offerDrawing && grant && Hybrid.enabled(this);
            offerDrawing=false;
            if(ok){
                cloudDrawing=true;refreshSketch(false);
                hint.setText("DeepSeek on · Say “Go offline” to stop");
            }else hint.setText("Sharing off · Listening");
            return;
        }
        if(tourCommand(text))return;
        if(voiceControl(text))return;
        if(s.matches("go off ?lines?|stop sharing|turn off deep ?seek") || cloudDrawing && Sketch.stopSharing(text)){
            stopDrawing();refreshSketch(false);hint.setText("On device · Listening");return;
        }
        if(SketchQuery.accept(text)){
            if(query==null || query.proposal==null || sketch!=query.graph || drawing!=null || !showMap){
                hint.setText("Ask where to add a step first");return;
            }
            SketchEdit accepted=query.proposal;
            query=null;handleEdit(accepted);return;
        }
        if(query!=null && query.proposal!=null){
            if(s.matches("skip(?: it| ad| in)?|dismiss|leave it|keep the original|discard (?:that|it|the suggestion)")){
                query=null;refreshSketch(false);hint.setText("Skipped · Listening");return;
            }
            if(s.matches("(?:move|put|place) (?:it|that) (?:before|after|between) .+")){
                SketchEdit moved=query.proposal.reposition(s);
                if(moved==null){hint.setText("Name both ends · Say “Move it between A and B”");return;}
                showAnswer(SketchQuery.proposed(moved,"This is still a preview."));return;
            }
            if(s.startsWith("call it ") || s.startsWith("name it ") || s.startsWith("rename it to ")){
                String label=BoardNotes.clean(s.replaceFirst("^(?:call it|name it|rename it to) ",""));
                SketchEdit proposed=query.proposal;
                SketchEdit renamed=Hybrid.sensitive(label)?null:proposed.relabel(label);
                if(renamed==null){hint.setText("Try a short, unused name");return;}
                showAnswer(SketchQuery.proposed(renamed,"This is still a preview."));return;
            }
        }
        if(askDiagram(text))return;
        tour=null;autoplay=false;
        if(DiagramExport.requested(text)){exportDiagram();return;}
        if(s.matches("show (?:my |the )?notes|show transcript|show (?:the )?diagram")){
            showMap=s.endsWith("diagram");render(false);scroll.scrollTo(0,0);return;
        }
        if(s.matches("undo|undo that|on do that|scratch that")){
            if(!narration.isEmpty() && narration.peekLast().edit){
                narration.removeLast();hint.setText("Edit cancelled");return;
            }
            if(past.isEmpty()){hint.setText("Nothing to undo");return;}
            if(!narration.isEmpty())narration.removeLast();
            else if(drawing!=null){drawing.cancel();drawing=null;}
            sketch=past.pop();board.notes.remove(board.notes.size()-1);
            save();render(false);hint.setText(cloudDrawing?"Undone · DeepSeek on":"Undone · On device");return;
        }
        SketchEdit edit=SketchEdit.parse(sketch,text);
        if(edit!=null){
            if(drawing!=null){queueSketch(text,true);return;}
            handleEdit(edit);return;
        }
        if(s.startsWith("title ") || s.startsWith("call this board ")){
            board.accept(text);save();render(false);return;
        }
        if(past.size()>=40)past.removeLast();
        past.push(sketch);board.notes.add(BoardNotes.clean(text));
        Sketch next=!cloudDrawing?sketch.apply(text):
            drawing==null && Hybrid.diagramAllowed(text)?sketch.direct(text):null;
        if(next!=null)sketch=next;
        save();
        if(!showMap){showMap=true;render(false);}else refreshSketch(true);
        hint.setText(next!=null?"Listening · Say “Undo” to revise":"Noted · Try “Connect A to B”");
        if(cloudDrawing){
            if(next==null)queueSketch(text,false);
            else hint.setText("Drawn locally · DeepSeek on");
        }
    }
    private BoardLookup lookup;
    private List<BoardLookup.Entry> matches;
    private int pageIndex;
    private void search(){
        List<BoardLookup.Entry> all=new ArrayList<>();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
            if(!e.getKey().startsWith("board-"))continue;
            try{
                JSONObject obj=new JSONObject(String.valueOf(e.getValue()));
                JSONArray notes=obj.optJSONArray("notes");
                String preview=notes==null?"":notes.optString(0,"");
                all.add(new BoardLookup.Entry(e.getKey(),obj.optString("title","Untitled"),preview,
                        obj.optLong("updated"),obj.optBoolean("checklist")));
            }catch(JSONException ignored){}
        }
        matches=lookup.find(all);
        pageIndex=0;
    }
    private String pickerHint(){
        if(matches.isEmpty())return "Say another board name or “Cancel”";
        return matches.size()>5?"Say a number, “Next” or “Back”":"Say a number or “Cancel”";
    }
    private void picker(){
        viewButton.setVisibility(View.GONE);
        rows.removeAllViews();
        TextView label=text("ON THIS DEVICE",12,GREEN,true);label.setLetterSpacing(.13f);rows.addView(label);
        TextView heading=text(matches.isEmpty()?"No match for “"+lookup.title+"”":"Which board?",36,INK,false);
        heading.setTypeface(display);heading.setPadding(0,dp(12),0,dp(20));rows.addView(heading);
        if(matches.isEmpty()){
            rows.addView(text("Try another title, or say “Cancel” to go back.",18,INK,false));
        }
        int start=pageIndex*5;
        for(int i=start;i<Math.min(matches.size(),start+5);i++){
            BoardLookup.Entry e=matches.get(i);
            LinearLayout card=line();card.setBackground(style.surface(TINT[i%TINT.length],18));
            card.setPadding(dp(14),dp(14),dp(14),dp(14));
            TextView index=text(Integer.toString(i-start+1),17,INK,true);
            index.setGravity(Gravity.CENTER);index.setBackground(style.surface(0xbfffffff,24));
            card.addView(index,dp(38),dp(38));
            LinearLayout stack=new LinearLayout(this);stack.setOrientation(LinearLayout.VERTICAL);
            stack.setPadding(dp(14),0,0,0);
            TextView n=text(e.title,20,INK,true);n.setMaxLines(2);stack.addView(n);
            if(!e.preview.isEmpty()){
                TextView sample=text(e.preview,15,INK,false);sample.setMaxLines(2);
                sample.setEllipsize(android.text.TextUtils.TruncateAt.END);stack.addView(sample);
            }
            TextView stamp=text(android.text.format.DateFormat.format("MMM d, h:mm a",e.time).toString(),12,0xff46605a,false);
            stamp.setPadding(0,dp(6),0,0);stack.addView(stamp);
            card.addView(stack,flex());card.setOnClickListener(v->select(e));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
            params.bottomMargin=dp(12);rows.addView(card,params);
        }
        if(matches.size()>5){
            LinearLayout nav=line();
            for(int delta:new int[]{-1,1}){
                if(pageIndex+delta<0 || (pageIndex+delta)*5>=matches.size())continue;
                TextView link=text(delta<0?"Back":"Next",16,GREEN,true);link.setPadding(dp(10),dp(10),dp(10),dp(10));
                link.setOnClickListener(v->{pageIndex+=delta;picker();});nav.addView(link,flex());
            }
            rows.addView(nav);
        }
        scroll.scrollTo(0,0);
        if(mic!=null)hint.setText(pickerHint());
    }
    private void select(BoardLookup.Entry entry){
        if(!prefs.contains(entry.id)){search();picker();return;}
        boolean listen=lookup.listen;
        matches=null;load(entry.id);render(false);scroll.scrollTo(0,0);
        if(!listen || mic==null)pauseMic(null);
        else hint.setText("Listening · Say “done” to finish");
    }
    private void chooseBoard(String text){
        String s=text.trim().toLowerCase(Locale.US).replaceFirst("[.!?]$","");
        if(s.matches("cancel|never mind|go back|neither")){pauseMic(null);finish();return;}
        if(s.matches("next|next page|back|previous|previous page")){
            int page=pageIndex+(s.startsWith("next")?1:-1);
            if(page>=0 && page*5<matches.size())pageIndex=page;
            picker();return;
        }
        int count=Math.min(5,matches.size()-pageIndex*5);
        int i=count==1 && s.matches("one|first|the first one|number one|1|yes|open it")?0:Ordinal.index(s,count);
        if(i>=0){select(matches.get(pageIndex*5+i));return;}
        if(!matches.isEmpty()){hint.setText(pickerHint());return;}
        BoardLookup next=BoardLookup.parse((lookup.listen?"resume ":"show ")+(lookup.list?"checklist":"board")+" called "+s);
        if(next==null){hint.setText(pickerHint());return;}
        lookup=next;search();
        if(matches.size()==1 && lookup.exact(matches.get(0)))select(matches.get(0));
        else picker();
    }
    private void load(String id){
        stopDrawing();sketch=null;past.clear();showMap=false;diagram=null;
        key=id!=null?id:"board-"+UUID.randomUUID();
        board.checked.clear();board.checklist=false;board.notes.clear();board.title="Untitled";board.resetUndo();
        try{
            JSONObject o=new JSONObject(prefs.getString(key,"{}"));
            if(o.has("diagram")){sketch=SketchCodec.read(o.getJSONObject("diagram"));showMap=true;}
            board.title=o.optString("title","Untitled");
            JSONArray a=o.optJSONArray("notes");if(a!=null)for(int i=0;i<a.length();i++)board.notes.add(a.getString(i));
            board.checklist=o.optBoolean("checklist",false);
            JSONArray checked=o.optJSONArray("checked");
            if(checked!=null)for(int i=0;i<checked.length();i++){
                int at=checked.optInt(i,-1);
                if(at>=0 && at<board.notes.size())board.checked.set(at);
            }
        }catch(JSONException e){Toast.makeText(this,"Couldn’t load this board",Toast.LENGTH_SHORT).show();}
    }
    private void save(){
        try{
            JSONArray checked=new JSONArray();
            for(int i=board.checked.nextSetBit(0);i>=0;i=board.checked.nextSetBit(i+1))checked.put(i);
            String value=new JSONObject().put("diagram",sketch==null?null:SketchCodec.encode(sketch)).put("checklist",board.checklist).put("checked",checked).put("title",board.title).put("notes",new JSONArray(board.notes))
                .put("updated",System.currentTimeMillis()).toString();
            prefs.edit().putString(key,value).putString("latest",key).apply();
        }catch(JSONException e){Toast.makeText(this,"Couldn’t save",Toast.LENGTH_SHORT).show();}
    }
    private void history(){
        if(matches!=null){matches=null;render(false);}
        pauseMic(null);
        List<String> ids=new ArrayList<>(),names=new ArrayList<>();
        Map<String,?> all=prefs.getAll();
        for(String id:all.keySet())if(id.startsWith("board-"))ids.add(id);
        ids.sort((a,b)->Long.compare(updated(b),updated(a)));
        names.add("New board");
        for(String id:ids){
            try{
                JSONObject o=new JSONObject(prefs.getString(id,"{}"));
                String n=o.optString("title","Untitled");
                if(n.equals("Untitled") && o.getJSONArray("notes").length()>0)n=o.getJSONArray("notes").getString(0);
                names.add(n+"  ·  "+android.text.format.DateFormat.format("MMM d, h:mm a",updated(id)));
            }catch(JSONException e){names.add("Untitled");}
        }
        AlertDialog.Builder picker=new AlertDialog.Builder(this,AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle("On this device")
            .setItems(names.toArray(new String[0]),(d,i)->{
                load(i==0?null:ids.get(i-1));render(false);scroll.scrollTo(0,0);pauseMic(null);
                if(i==0)toggle();
            });
        if(prefs.contains(key))picker.setNeutralButton("Delete current board",(dialog,which)->{
            new AlertDialog.Builder(this,AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
                .setTitle("Delete “"+board.title+"”?").setMessage("This removes its notes from this device.")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,i)->{
                    ids.remove(key);
                    String next=ids.isEmpty()?null:ids.get(0);
                    prefs.edit().remove(key).putString("latest",next).apply();
                    load(next);render(false);pauseMic(null);
                }).show();
        });
        picker.show();
    }
    private long updated(String id){
        try{return new JSONObject(prefs.getString(id,"{}")).optLong("updated");}catch(JSONException e){return 0;}
    }
    private String newestList(){
        long latest=-1;
        String selected=null;
        for(String id:prefs.getAll().keySet()){
            if(!id.startsWith("board-"))continue;
            try{
                JSONObject o=new JSONObject(prefs.getString(id,"{}"));
                if(o.optBoolean("checklist") && o.optLong("updated")>latest){
                    latest=o.optLong("updated");selected=id;
                }
            }catch(JSONException ignored){}
        }
        return selected;
    }
    private void toggleMode(){
        if(sketch!=null){showMap=!showMap;render(false);scroll.scrollTo(0,0);return;}
        board.snapshot();board.checklist=!board.checklist;
        save();render(false);scroll.scrollTo(0,0);
        if(mic==null)pauseMic(null);
    }
    private void drawList(int count){
        if(count>0){
            LinearLayout meter=line();
            for(int i=0;i<Math.min(30,count);i++){
                View segment=new View(this);
                segment.setBackground(style.surface(i*count<board.checked.cardinality()*Math.min(count,30)?GREEN:0xffdbe4dc,5));
                LinearLayout.LayoutParams unit=new LinearLayout.LayoutParams(0,dp(5),1);
                unit.rightMargin=dp(3);meter.addView(segment,unit);
            }
            meter.setPadding(0,0,0,dp(17));rows.addView(meter);
        }
        for(int i=0;i<count;i++){
            final int index=i;
            boolean marked=board.choices.get(i),done=board.checked.get(i);
            LinearLayout task=line();
            task.setPadding(dp(8),dp(9),dp(12),dp(9));
            task.setMinimumHeight(dp(68));
            GradientDrawable shape=style.surface(marked?0xffffedbd:done?0xffe2f4e9:0xfffffefa,18);
            shape.setStroke(dp(1),marked?0xffc69934:done?0xffc0e3ce:0xffe0e5df);
            task.setBackground(shape);
            CheckBox toggle=new CheckBox(this);
            toggle.setButtonTintList(android.content.res.ColorStateList.valueOf(GREEN));
            toggle.setChecked(done);toggle.setContentDescription("Item "+(index+1)+", "+board.notes.get(i));
            toggle.setOnClickListener(v->{
                board.mark(index,!done);save();render(false);
                if(mic==null)pauseMic(null);
            });
            task.addView(toggle,dp(48),dp(48));
            TextView content=text(board.notes.get(i),18,done?0xff476959:INK,true);
            if(done)content.setPaintFlags(content.getPaintFlags()|Paint.STRIKE_THRU_TEXT_FLAG);
            content.setPadding(0,dp(7),dp(10),dp(7));
            task.addView(content,flex());
            TextView number=text(Integer.toString(i+1),14,INK,true);
            number.setGravity(Gravity.CENTER);
            number.setBackground(style.surface(marked?0xffffd568:TINT[i%TINT.length],22));
            task.addView(number,dp(30),dp(30));
            task.setOnClickListener(v->edit(index));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
            params.bottomMargin=dp(10);
            rows.addView(task,params);
            if(marked && i==board.choices.nextSetBit(0))
                task.post(()->scroll.smoothScrollTo(0,Math.max(0,task.getTop()-dp(80))));
        }
    }
    private void render(boolean animate){
        if(matches!=null){picker();return;}
        viewButton.setVisibility(View.VISIBLE);
        rows.removeAllViews();
        diagram=null;
        if(sketch!=null && showMap){drawMap();return;}
        int count=board.notes.size();
        viewButton.setText(sketch!=null?"Diagram":board.checklist?"Notes":"Checklist");
        meta=text(board.checklist?(count==0?"NEW CHECKLIST":board.checked.cardinality()+" OF "+count+" COMPLETE"):count==0?"NEW BOARD":count+(count==1?" NOTE":" NOTES")+"    /    ON DEVICE",12,GREEN,true);
        meta.setLetterSpacing(.12f);rows.addView(meta);
        title=text(board.title,44,INK,false);title.setTypeface(display);
        title.setLetterSpacing(-.035f);title.setPadding(0,dp(12),0,dp(16));title.setOnClickListener(v->edit(-1));rows.addView(title);
        if(count==0){
            TextView guide=text(board.checklist?"Say one task at a time. Then say “Check off number one.”":"Say “Title” and a name. Pause or say “next note” between ideas.",18,0xff526b64,false);
            guide.setLineSpacing(dp(3),1);guide.setPadding(0,dp(6),dp(18),dp(25));rows.addView(guide);
        }
        if(board.checklist || !board.choices.isEmpty())drawList(count);
        else {
        LinearLayout pair=null;
        boolean single=getResources().getConfiguration().screenWidthDp<345 || getResources().getConfiguration().fontScale>1.22f;
        for(int i=0;i<count;i++){
            if(i%2==0 || single){
                pair=line();pair.setGravity(Gravity.TOP);pair.setClipChildren(false);pair.setPadding(0,dp(9),0,dp(9));rows.addView(pair);
            }
            final int index=i;
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);
            tile.setBackground(style.surface(TINT[i%TINT.length],6));tile.setElevation(dp(2));
            tile.setPadding(dp(16),dp(15),dp(14),dp(19));tile.setMinimumHeight(dp(146));
            tile.setRotation(new float[]{-2.1f,2.3f,1.3f,-1.7f}[i%4]);
            TextView num=text(String.format(Locale.US,"%02d",i+1),12,0x99142d29,true);
            num.setLetterSpacing(.12f);tile.addView(num);
            TextView content=text(board.notes.get(i),board.notes.get(i).length()>32?18:21,INK,true);
            content.setLetterSpacing(-.026f);content.setPadding(0,dp(17),0,0);tile.addView(content);
            tile.setOnClickListener(v->edit(index));
            LinearLayout.LayoutParams lp=flex();
            if(!single){if(i%2==0)lp.rightMargin=dp(7);else{lp.leftMargin=dp(7);lp.topMargin=dp(10);}}
            pair.addView(tile,lp);
            if(animate && i==count-1){
                tile.setAlpha(.05f);tile.setTranslationY(dp(14));tile.setScaleX(.95f);tile.setScaleY(.95f);
                tile.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(220).start();
            }
        }
        if(!single && count%2==1)pair.addView(new View(this),flex());
        }
        if(sketch!=null)return;
        TextView add=text(board.checklist?"+   Add task":"+   Add note",15,GREEN,true);add.setPadding(0,dp(16),0,dp(16));
        add.setOnClickListener(v->edit(board.notes.size()));rows.addView(add);
        if(animate)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private void edit(int index){
        pauseMic(null);
        EditText e=new EditText(this);e.setTextColor(INK);
        e.setText(index<0?board.title:index<board.notes.size()?board.notes.get(index):"");
        e.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this,AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setTitle(index<0?"Board title":"Note").setView(e)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{
                String value=e.getText().toString().trim();if(value.isEmpty())return;
                board.snapshot();
                if(index<0)board.title=value;else if(index==board.notes.size())board.notes.add(value);else board.replace(index,value);
                save();render(false);pauseMic(null);
            }).show();
    }
    private void toggle(){
        if(finishingDiagram){pauseMic("Update cancelled · Notes saved");return;}
        if(mic!=null){if(mic.held())pauseMic(null);else mic.finish();return;}
        if(!foreground || getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},52);return;
        }
        hint.setText("Starting microphone…");button.setText("Done");micIcon.setContentDescription("Finish dictation");
        mic=new BoardMic(this,sketch!=null);mic.start();
    }
    void ready(){
        hint.setText(matches!=null?pickerHint():"Listening · Say “done” to finish");micIcon.setImageResource(R.drawable.ic_live);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void partial(String s){
        if(offerDrawing || choice!=null)return;
        hint.setText((cloudDrawing?"DeepSeek · ":"")+s);
        if(diagram==null || !showMap || sketch==null || drawing!=null || query!=null)return;
        if(DiagramTour.command(s)!=DiagramTour.Command.NONE || SketchQuery.looksLikeQuestion(s) || SketchQuery.conversational(s) || SketchQuery.parse(sketch,s,sketch.focus)!=null){discardPreview();return;}
        Sketch preview=null;
        if(!Sketch.controlPreview(s) && !Sketch.stopSharing(s) && !Hybrid.sensitive(s)){
            preview=sketch.preview(s,cloudDrawing);
        }
        diagram.preview(sketch,preview);
    }
    void discardPreview(){
        if(diagram!=null && showMap && sketch!=null)diagram.preview(sketch,null);
    }
    void commit(String text){
        if(VisualPlanner.offlineCommand(Hybrid.strip(text))){
            stopDrawing();discardPreview();Hybrid.turnOff(this,true);refreshSketch(false);
            hint.setText("Offline mode · On device");return;
        }
        if(finishingDiagram)return;
        if(matches!=null){chooseBoard(text);return;}
        if(reviewNotes(this,text,board,true)){pauseMic(null);return;}
        if(sketch==null && Sketch.request(text)){
            sketch=new Sketch();showMap=true;board.checklist=false;board.clearChoice();
            if(board.title.equals("Untitled"))board.title="Live diagram";
            for(String line:board.notes){Sketch next=sketch.apply(line);if(next!=null)sketch=next;}
            save();render(false);hint.setText("Drawing · Listening");return;
        }
        if(sketch!=null){
            if(mic!=null && mic.held())return;
            sketchLine(text);
            // A rendered edit already replaced its preview. Also clear drafts
            // when a partial resolves to an unrelated control such as export.
            discardPreview();return;
        }
        int before=board.notes.size();
        String change=board.accept(text);
        String status="Listening · Say “done” to finish";
        if(change.equals("choose"))status="Which one? Say a highlighted number";
        else if(change.equals("separator"))status="Ready for the next note";
        else if(change.equals("repeated"))status="Phrase repeated · Say “Change note” and its number";
        else if(change.equals("missing"))status="No match · Try the number";
        else if(change.equals("cancel"))status="Cancelled · Listening";
        else if(!change.equals("unchanged")){
            save();
            if(change.equals("note") && board.notes.size()>before+1)status=(board.notes.size()-before)+" notes added · Listening";
            if(change.equals("edit"))status="Updated · Say “Undo” to reverse";
            if(change.equals("undo"))status="Undone · Listening";
            if(change.equals("list"))status="Say “Check off number one”";
            if(change.equals("checked"))status="Checked · Listening";
            if(change.equals("reopened"))status="Reopened · Listening";
        }
        render(change.equals("note"));
        if(change.equals("list") || change.equals("board"))scroll.scrollTo(0,0);
        hint.setText(status);
    }
    private void finishingHint(){
        int remaining=1+narration.size();
        hint.setText(remaining==1?"Mic off · Finishing diagram…":"Mic off · "+remaining+" updates left");
    }
    void finishSpeech(String text){
        if(!BoardNotes.finishBoard(text) || drawing==null || !cloudDrawing || !foreground){
            pauseMic(null);return;
        }
        if(finishingDiagram)return;
        closeSpeaker();
        // Stop recording immediately. Only work already accepted before Done can finish.
        if(mic!=null){mic.cancel();mic=null;}
        finishingDiagram=true;
        finishingHint();button.setText("Cancel");
        micIcon.setVisibility(View.GONE);
        drawingClock.postDelayed(finishTimeout,12000);
    }
    void pauseMic(String reason){
        closeSpeaker();
        if(mic!=null){mic.cancel();mic=null;}
        stopDrawing();if(sketch!=null && diagram!=null)refreshSketch(false);
        micIcon.setVisibility(View.VISIBLE);
        if(!board.choices.isEmpty()){board.clearChoice();render(false);}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hint.setText(reason!=null?reason:matches!=null?"Choose a board":prefs.contains(key)?"Saved on this device":"Ready for ideas");
        button.setText(matches!=null?"Speak":"Dictate");micIcon.setImageResource(R.drawable.ic_mic);micIcon.setContentDescription("Start dictation");
    }
    @Override protected void onResume(){super.onResume();foreground=true;if(startWhenReady){startWhenReady=false;toggle();}}
    @Override protected void onPause(){foreground=false;pauseMic(null);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("picking",matches!=null);b.putString("board",key);b.putBoolean("list",board.checklist);}
    @Override public void onRequestPermissionsResult(int id,String[] p,int[] result){
        super.onRequestPermissionsResult(id,p,result);
        if(id==52 && result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED){
            if(foreground)toggle();else startWhenReady=true;
        }else pauseMic("Microphone off");
    }
}
