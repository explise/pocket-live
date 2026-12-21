package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import android.view.inputmethod.InputMethodManager;
import java.util.*;
import static android.view.WindowManager.LayoutParams;
import com.pocketharness.live.HarnessService.Node;

/** Lives with the accessibility service, independent of the chat activity. */
final class LivePanel implements AppAgent.ResultOwner {
    private final LivePulse pulse;
    private String imageSource="", imageDigest="";
    private long imageUntil;
    void rememberPictures(ScreenBinding screen){
        imageSource=screen.window;
        imageDigest=screen.digest;
        imageUntil=SystemClock.elapsedRealtime()+RecentTurns.TTL;
    }
    private String takePictureContext(String text){
        boolean same=SystemClock.elapsedRealtime()<imageUntil && imageSource.equals(window());
        imageUntil=0;
        return same && !RecentTurns.pictureReference(text).isEmpty()?imageDigest:"";
    }
    final NavigationMemory navigation=new NavigationMemory();
    final RecentTurns recent=new RecentTurns();
    String conversationScope(GoCredential.Binding b,String window){
        return b==null || window.isEmpty()?"":b.provider+"/"+b.consentRevision+"/"+window;
    }
    boolean continuingChat(String text){
        if(!RecentTurns.followUp(text) || !Hybrid.enabled(service))return false;
        String source=conversationScope(GoCredential.binding(Hybrid.prefs(service)),window());
        long now=SystemClock.elapsedRealtime();
        return recent.visual(source,now) || !recent.read(source,"",now).isEmpty();
    }
    void rememberExchange(String source,String request,String answer,String digest){
        recent.add(source,request,answer,digest,SystemClock.elapsedRealtime());
        ui.postDelayed(expireConversation,RecentTurns.TTL);
    }
    private final Runnable expireConversation=()->recent.expire(SystemClock.elapsedRealtime());
    void clearConversation(){
        deadlines.clear();detailLookup=null;
        ui.removeCallbacks(expireConversation);
        navigation.clear();
        imageUntil=0;recent.clear();context.clear();forgetQuestion();pending.clear();endTalk();
        reset();visualSession.beginUtterance("stop",false);idle("Conversation cleared.");
    }
    final long id = System.nanoTime();
    private final HarnessService service;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LiveRules rules = new LiveRules();
    private final LinearLayout card;
    private final TextView message,primary,caption;
    private final LinearLayout row;
    private final ImageButton stop,edit,mic,send;
    private final CommandField field;
    private final LinearLayout summary;
    private final TextView headline,detail;
    private final ImageButton cancel,keyboard;
    private final LiveMarker marker;
    final LiveMarker questionPins;
    private int guideVersion;
    private void hideGuide(){
        guideVersion++;
        questionPins.clear();
    }
    private final LiveContext context=new LiveContext();
    private final Runnable expire=context::clear;
    private final Runnable shrink=() -> idle("");
    private boolean compact;
    private View replyView;
    private String awaiting="",replyWindow="";
    private long replyUntil;
    private final AlarmQuestion alarmQuestion=new AlarmQuestion();
    private void forgetQuestion(){
        alarmQuestion.clear();
        awaiting="";
        replyWindow="";
        replyUntil=0;
    }
    private DecisionTurn turn;
    private final class DecisionTurn {
        final Journey host;
        final Decision decision;
        final FlowCard panel;
        final String target;
        final Runnable approved;
        String words="";
        int retries;
        DecisionTurn(Journey host,Decision decision,FlowCard panel,Runnable approved){
            this.host=host;this.decision=decision;this.panel=panel;this.approved=approved;
            target=activeWindow(true);
        }
        boolean current(){return turn==this && host.current() && replyView==panel;}
        boolean valid(){
            return current() && SystemClock.elapsedRealtime()<host.deadline && Hybrid.enabled(service)
                && !target.isEmpty() && !LiveRules.systemPrompt(target) && target.equals(activeWindow(true));
        }
        void prompt(){
            if(!current())return;
            if(!valid()){idle("Screen changed. Stopped.");return;}
            if(service.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                panel.cue("Microphone unavailable");return;
            }
            panel.cue("Say “"+decision.phrase+"” or “cancel”");
            playCue(decision==Decision.SHARE?R.raw.share_prompt:R.raw.draft_prompt,this::listen);
        }
        void listen(){
            if(!current() || dictating)return;
            if(!valid()){idle("Screen changed. Stopped.");return;}
            dictating=true;words="";
            int attempt=retries;
            try{
                service.startActivity(microphoneIntent());
                ui.postDelayed(()->{
                    if(current() && dictating && retries==attempt){stopVoice();failed();}
                },15000);
            }catch(RuntimeException e){stopVoice();failed();}
        }
        void failed(){
            if(!current())return;
            turn=null;panel.cue("Voice paused · No action taken");
        }
        void finish(){
            Decision.Reply reply=decision.parse(words);
            if(reply==Decision.Reply.CANCEL){
                idle(decision==Decision.SHARE?"Cancelled · Excerpt kept on device":"Cancelled · Nothing sent");return;
            }
            panel.cue("Checking…");
            ui.postDelayed(()->settled(reply,0),300);
        }
        void settled(Decision.Reply reply,int tries){
            if(!current())return;
            if(!valid()){
                String w=activeWindow(true);
                if(tries<4 && (w.isEmpty() || w.startsWith(service.getPackageName()+" / "))){
                    ui.postDelayed(()->settled(reply,tries+1),140);return;
                }
                idle("Screen changed. Stopped.");return;
            }
            if(reply==Decision.Reply.ACCEPT){turn=null;approved.run();}
            else if(retries++==0)prompt();
            else failed();
        }
    }
    private MarkedChoices marked;
    private String ordinalWords="";
    private android.media.MediaPlayer choiceCue;
    private void stopCue(){
        if(choiceCue!=null){choiceCue.release();choiceCue=null;}
    }
    private void askAloud(MarkedChoices panel,String target){
        if(marked!=panel || dictating || !target.equals(window()))return;
        Runnable listen=()->{
            if(marked==panel && !dictating && target.equals(window()))listenForNumber();
        };
        playCue(R.raw.which_one,listen);
    }
    private void playCue(int resource,Runnable listen){
        stopCue();
        try{
            choiceCue=android.media.MediaPlayer.create(service,resource);
            if(choiceCue==null){listen.run();return;}
            choiceCue.setOnCompletionListener(p->{
                if(choiceCue!=p)return;
                stopCue();
                ui.postDelayed(listen,140);
            });
            choiceCue.setOnErrorListener((p,a,b)->{
                if(choiceCue==p){stopCue();listen.run();}
                return true;
            });
            choiceCue.start();
        }catch(RuntimeException failure){stopCue();listen.run();}
    }
    private void listenForNumber(){
        stopCue();
        if(marked==null)return;
        if(dictating){if(voiceActivity!=null)voiceActivity.finishSpeech();return;}
        if(service.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            marked.title.setText("Tap a number");return;
        }
        MarkedChoices panel=marked;
        ordinalWords="";dictating=true;panel.listening(true);
        try{
            service.startActivity(microphoneIntent());
            ui.postDelayed(()->{if(marked==panel && dictating){stopVoice();panel.listening(false);}},15000);
        }catch(RuntimeException e){stopVoice();panel.listening(false);}
    }
    private void clearReply(){
        clearQuestionRows();
        stopCue();
        if(turn!=null){turn=null;stopVoice();}
        if(marked!=null){marker.clear();stopVoice();marked=null;ordinalWords="";}
        if(replyView!=null)card.removeView(replyView);
        replyView=null;
    }
    private void present(LiveReply reply){
        if(conversation.active() && !sameConversationWindow())endTalk();
        reset();
        pending.clear();
        compact=false;
        message.setVisibility(View.GONE);
        status("");
        row.removeAllViews();
        row.addView(stop);
        row.addView(keyboard);
        row.addView(new View(service),new LinearLayout.LayoutParams(0,1,1));
        row.addView(mic);
        row.addView(new View(service),new LinearLayout.LayoutParams(dp(10),1));
        row.addView(primary);
        syncButtons();
        if(reply.topic.equals("Timer") || reply.topic.equals("Alarm")){
            awaiting=reply.topic;
            replyUntil=SystemClock.elapsedRealtime()+45000;
            replyWindow=window();
        }
        replyView=new ReplyView(service,style,reply,draft -> {
            fieldText(draft);
            startEditing();
        });
        card.addView(replyView,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
        layout();
        replyView.setAlpha(.3f);
        replyView.animate().alpha(1f).setDuration(130).start();
        replyView.announceForAccessibility(reply.title+" "+reply.body);
        ui.postDelayed(shrink,45000);
        if(conversation.active()){
            if(reply.topic.matches("Battery|Alarm|Timer|Playback|Quick start"))sayLocal(reply.title);
            else if(reply.topic.equals("DeepSeek") && !Hybrid.sensitive(reply.body) && reply.body.length()<=280)
                sayLocal(reply.body);
            else scheduleFollowUp(700);
        }
    }
    private final LiveRules.Conversation conversation=new LiveRules.Conversation();
    private final LiveRules.Capture captureLease=new LiveRules.Capture();
    private boolean interruptOnly;
    private String capturedWindow="";
    private BoardVoice localVoice;
    private final Runnable expireTalk=()->{
        if(!conversation.active())return;
        boolean listening=this.dictating;
        endTalk();
        if(listening){
            stopVoice();
            fieldText("");
            compose(false,"Conversation ended");
            this.visualSession.onInputCancelled();
        }
    };
    private List<Node> preview=Collections.emptyList();
    private void stageVoice(int token) {
        String target=window();
        if (target.isEmpty() || LiveRules.systemPrompt(target)) return;
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if (root==null) return;
        READS.execute(() -> {
            try {
                if (!target.equals(root.getPackageName()+" / "+root.getWindowId())) return;
                AccessibleScreen screen=new AccessibleScreen(target);
                screen.read(root,0);
                ui.post(() -> {
                    if (rules.current(token) && dictating) preview=screen.buttons;
                });
            } catch (RuntimeException ignored) {
                // The target may already be hidden behind the recognizer.
            } finally { root.recycle(); }
        });
    }
    private void previewVoice() {
        if (!dictating || preview.isEmpty()) return;
        String label=LiveRules.pointLabel(field.command());
        if (label.isEmpty()) label=LiveRules.requestedLabel(field.command());
        Node found=null;
        for (Node b:preview) if (b.label.equalsIgnoreCase(label)) {
            if (found!=null) return;
            found=b;
        }
        if (found!=null && !LiveRules.manual(found.label)) marker.show(found,true);
    }
    private final Runnable previewLater=this::previewVoice;
    private final Runnable nextTurn=this::resumeTalk;
    private boolean locked(){return service.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private String handoff="", priorScope="";
    boolean handsFree(){return conversation.continuous();}
    boolean waitForSpeech(){
        return handsFree() && dictating && field.command().isEmpty() && sameConversationWindow()
            && turn==null && marked==null;
    }
    void startHandsFree(){
        if(dictating || locked())return;
        if(!editing && field.command().isEmpty() && !answering())beginTalk(window(),true);
        startVoice();
    }
    void expectVoiceApp(String pkg){
        if(handsFree() && pkg!=null){
            handoff=pkg;
            priorScope=conversationScope(GoCredential.binding(Hybrid.prefs(service)),window());
        }
    }
    private boolean arrive(String target){
        if(handoff.isEmpty())return sameConversationWindow();
        String pkg=handoff;handoff="";
        if(!conversation.transfer(pkg,target,locked(),SystemClock.elapsedRealtime())){endTalk();return false;}
        GoCredential.Binding binding=GoCredential.binding(Hybrid.prefs(service));
        String destination=conversationScope(binding,target);
        if(binding!=null && priorScope.startsWith(binding.provider+"/"+binding.consentRevision+"/"))
            recent.transfer(priorScope,destination,SystemClock.elapsedRealtime());
        else recent.clear();
        priorScope="";
        return true;
    }
    void taskFinished(String pkg,String message){
        if(taskRun!=null)clearTaskRun();
        if(handsFree() && pkg!=null && pkg.equals(ScreenCapture.packageOf(window())) && arrive(window()))
            completed(message);
        else idle(message);
    }
    private boolean sameConversationWindow(){
        return conversation.valid(window(),locked(),SystemClock.elapsedRealtime());
    }
    private boolean beginTalk(String origin,boolean continuous){
        endTalk();
        if(!conversation.start(origin,continuous,locked(),SystemClock.elapsedRealtime()))return false;
        ui.postDelayed(expireTalk,LiveRules.Conversation.MAX_MS);
        return true;
    }
    private void endTalk() {
        if(!dictating)captureLease.cancel();
        ui.removeCallbacks(nextTurn);
        ui.removeCallbacks(expireTalk);
        handoff=priorScope="";
        conversation.clear();
        stopLocalSpeech();
        releaseInterruptMic();
    }
    private void resumeTalk() {
        if(HarnessService.live!=this || !conversation.active() || editing || dictating)return;
        if(!sameConversationWindow() || MicAvailability.busy(service,null)){
            endTalk();
            return;
        }
        startVoice();
    }
    private void scheduleFollowUp(long delay){
        if(!conversation.active() || editing || dictating || HarnessService.live!=this)return;
        if(!conversation.advance(window(),locked(),SystemClock.elapsedRealtime())){endTalk();return;}
        ui.removeCallbacks(nextTurn);
        ui.postDelayed(nextTurn,delay);
    }
    private void stopLocalSpeech(){
        if(localVoice!=null){localVoice.close();localVoice=null;}
    }
    private void sayLocal(String line){
        stopLocalSpeech();
        localVoice=new BoardVoice(service,new BoardVoice.Listener(){
            @Override public void started(String words){visualSpeechStarted(words);}
            @Override public void finished(boolean ok){
                stopLocalSpeech();
                releaseInterruptMic();
                scheduleFollowUp(ok?350:1100);
            }
        });
        localVoice.say(line,null);
    }
    // Android requires a visible microphone owner. During playback only local
    // control words are decoded. This path cannot dispatch a command or upload audio.
    void visualSpeechStarted(String text){
        if(!conversation.active() || editing || dictating || interruptOnly || HarnessService.live!=this)return;
        if(!sameConversationWindow() || MicAvailability.busy(service,null)){endTalk();return;}
        ui.removeCallbacks(nextTurn);
        pulse.mode(LivePulse.Mode.OUTPUT);
        interruptOnly=true;
        try{
            status("Listening for “stop speaking”");
            layout();
            service.startActivity(microphoneIntent().putExtra("interrupt",true)
                .putExtra("avoidMute",text.toLowerCase(Locale.ROOT).contains("stop speaking")));
        }catch(RuntimeException unavailable){endTalk();}
    }
    private void releaseInterruptMic(){
        if(!interruptOnly)return;
        interruptOnly=false;
        pulse.mode(LivePulse.Mode.OFF);
        captureLease.cancel();
        if(voiceActivity!=null)voiceActivity.endVoice();
        status("");
        layout();
    }
    void visualSpeechStopped(){
        releaseInterruptMic();
        ui.removeCallbacks(nextTurn);
    }
    void visualSpeechFinished(){
        releaseInterruptMic();
        scheduleFollowUp(350);
    }
    void interruptPlayback(int command){
        if(!interruptOnly)return;
        releaseInterruptMic();
        if(command==PlaybackCommands.NONE)return;
        stopLocalSpeech();
        visualSession.stopSpeech();
        if(command==PlaybackCommands.OFFLINE){
            endTalk();
            visualSession.beginUtterance("go offline",true);
        }else if(command==GoalActivity.END_TALK){
            endTalk();
            if(!visualSession.beginUtterance("stop",true))idle("");
        }else scheduleFollowUp(350);
    }
    private void completed(String response) {
        if(!conversation.active()){idle(response);return;}
        reset();
        pending.clear();
        forgetQuestion();
        if(response.isEmpty()){goal=null;compose(false,"");}
        else result(response);
        scheduleFollowUp(response.isEmpty()?450:1450);
    }
    private String pointing="";
    private void keepContext() {
        ui.removeCallbacks(expire);
        ui.postDelayed(expire,90000);
    }

    private final View.OnTouchListener drag;
    private int buttonState=-1;
    private boolean dragPending;
    private final Runnable dragFrame=() -> {
        dragPending=false;
        moveCard();
    };
    private void moveCard() { if (card.isAttachedToWindow()) wm.updateViewLayout(card,lp); }

    private boolean editing,dictating,imeShown;
    private int restingY;
    private String voicePrefix="";
    GoalActivity voiceActivity;
    private final LiveStyle style;
    private final LayoutParams lp;
    VisualSession visualSession;
    final AgentSession agentSession=new AgentSession(SystemClock::elapsedRealtime);
    private AgentSession.Ticket reviewTicket;
    private ActionGate.Approval reviewScope;

    private String draftDestination(){
        if(destination==AppGoal.Destination.MAIL)return "email";
        if(destination==AppGoal.Destination.BOARD)return "board";
        if(destination==AppGoal.Destination.LIST)return "checklist";
        return "";
    }
    private TaskRun taskRun;
    private AppGoal.Destination destination=AppGoal.Destination.NONE;
    private long taskGeneration, taskStartedAt;
    private TaskProgress taskProgress;
    private boolean reviewActive, reviewBusy, reviewSpoken;
    private long reviewGeneration, reviewVoiceTicket;
    private int reviewEpoch;
    private ScreenFrame reviewFrame;
    private ScreenBinding reviewBinding;
    private GoCredential.Binding reviewProvider;
    private String reviewLabel="";
    private final VoiceTurn voiceTurn=new VoiceTurn();
    private final Runnable reviewTimeout=this::onReviewTimeout;
    private final Runnable reviewRecheck=this::checkReviewSource;
    private String goal;
    private English model;
    private English.Step action;
    private final Deque<English.Step> pending=new ArrayDeque<>();
    private String expectedApp;
    private int attempts,pages;
    private String previousPage;
    private final BroadcastReceiver lock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            agentSession.end(agentSession.ticket(),AgentSession.State.LOCKED);
            HarnessService.stopLive();
        }
    };

    LivePanel(HarnessService service) {
        this.service = service;
        marker=new LiveMarker(service);
        questionPins=new LiveMarker(service);
        wm = service.getSystemService(WindowManager.class);
        lp = new LayoutParams(-2,-2,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.softInputMode=LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        restingY=dp(32);
        style=new LiveStyle(service);
        card=new LinearLayout(service){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                int kind=event.getActionMasked();
                if(kind==MotionEvent.ACTION_DOWN){holdingBar=true;invalidateDock();}
                boolean handled=super.dispatchTouchEvent(event);
                if(kind==MotionEvent.ACTION_UP || kind==MotionEvent.ACTION_CANCEL){
                    holdingBar=false;scheduleDock();
                }
                return handled;
            }
        };
        card.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT>=30) {
            card.setOnApplyWindowInsetsListener((v,insets) -> {
                boolean showing=insets.isVisible(WindowInsets.Type.ime());
                if (editing && imeShown && !showing)
                    ui.post(() -> { if (editing && !imeShown) collapse(); });
                imeShown=showing;
                return v.onApplyWindowInsets(insets);
            });
        }
        card.setPadding(dp(7),dp(7),dp(7),dp(7));
        GradientDrawable shell=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff2e2a3c,0xff171620});
        shell.setCornerRadius(dp(31));
        shell.setStroke(dp(1),0xff544f61);
        card.setBackground(shell);
        card.setOnTouchListener((v,e) -> {
            if (e.getActionMasked()==MotionEvent.ACTION_OUTSIDE && editing) collapse();
            return false;
        });
        caption=style.label("",14,LiveStyle.MUTED);
        caption.setPadding(dp(14),dp(7),dp(14),dp(4));
        caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(caption);
        pulse=new LivePulse(service);
        card.addView(pulse,new LinearLayout.LayoutParams(-1,dp(28)));
        message=style.label("",17,Color.WHITE);
        message.setLineSpacing(dp(2),1);
        message.setMaxLines(5);
        message.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        message.setPadding(dp(14),0,dp(14),dp(15));
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(message);
        row=new LinearLayout(service);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row);
        stop=style.icon(R.drawable.ic_stop_live,"Stop Live",false);
        stop.setOnClickListener(v -> HarnessService.stopLive());
        edit=style.icon(R.drawable.ic_edit_live,"Edit command",false);
        edit.setOnClickListener(v -> { fieldText(goal); startEditing(); });
        mic=style.icon(R.drawable.ic_live,"Dictate command",true);
        mic.setColorFilter(LiveStyle.INK);

        mic.setOnClickListener(v -> {
            if(dictating && handsFree()){collapse();return;}
            if (dictating) { if (voiceActivity!=null) voiceActivity.finishSpeech(); else collapse(); }
            else startHandsFree();
        });
        mic.setOnLongClickListener(v -> {
            if (dictating || editing || !compact) return false;
            if(!beginTalk(window(),false))return false;
            startVoice();
            return true;
        });
        send=style.icon(R.drawable.ic_send,"Run command",true);
        send.setBackground(style.accent());
        send.setColorFilter(LiveStyle.INK);
        send.setOnClickListener(v -> submit());
        primary=style.action("Done");
        primary.setOnClickListener(v -> idle(""));
        cancel=style.icon(R.drawable.ic_finish_voice,"Cancel task",true);
        cancel.setColorFilter(Color.WHITE);
        cancel.setOnClickListener(v -> {
            BrightnessControl.cancel();
            if(listScan!=null){idle("Partial list · Cancelled");return;}
            if(visualSession!=null)visualSession.cancelWorking();
            idle("");
        });
        summary=new LinearLayout(service);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setMinimumHeight(dp(48));
        summary.setPadding(dp(6),0,dp(8),0);
        headline=style.label("",16,Color.WHITE);
        headline.setTypeface(style.font(true));
        detail=style.label("",14,LiveStyle.MINT);
        for (TextView t:new TextView[]{headline,detail}) {
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            summary.addView(t,new LinearLayout.LayoutParams(-1,-2));
        }
        summary.setOnClickListener(v -> { fieldText(goal); startEditing(); });
        field=new CommandField(service,style);
        field.dismiss=this::collapse;
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) { syncButtons(); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        field.setOnEditorActionListener((v,action,event) -> {
            if (event!=null && event.getKeyCode()==KeyEvent.KEYCODE_ENTER && !event.isShiftPressed()) {
                if (event.getAction()==KeyEvent.ACTION_DOWN) submit();
                return true;
            }
            return false;
        });
        drag=new View.OnTouchListener() {
            float y;
            boolean dragging;
            public boolean onTouch(View v,MotionEvent e) {
                if (editing) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: y=e.getRawY(); dragging=false; break;
                    case MotionEvent.ACTION_MOVE:
                        if(questionRows!=null)hideGuide();
                        if (!dragging && Math.abs(e.getRawY()-y)<ViewConfiguration.get(service).getScaledTouchSlop()) break;
                        if(!dragging){restingY=lp.y;placedByHand=true;invalidateDock();}
                        dragging=true;
                        int max=service.getResources().getDisplayMetrics().heightPixels-card.getHeight()-dp(60);
                        restingY=Math.max(dp(4),Math.min(max,restingY+Math.round(y-e.getRawY())));
                        lp.y=restingY; if (!dragPending) { dragPending=true; card.postOnAnimation(dragFrame); } y=e.getRawY(); break;
                    case MotionEvent.ACTION_UP: if (!dragging) v.performClick(); break;
                }
                return true;
            }
        };
        keyboard=style.icon(R.drawable.ic_keyboard,"Type a command",false);
        keyboard.setOnClickListener(v -> startEditing());
        keyboard.setOnTouchListener(drag);
        field.setOnTouchListener(drag);
        field.setOnClickListener(v -> { if (!editing) startEditing(); });
        visualSession=new VisualSession(service,this);
    }
    private int dp(int x) { return Math.round(x*service.getResources().getDisplayMetrics().density); }
    private void fieldText(String s) { field.replace(s==null?"":s); }
    private void syncButtons() {
        boolean ready=!field.command().isEmpty() && !dictating;

        int state=(ready?1:0)|(dictating?2:0)|(editing?4:0);
        if (state==buttonState) return;
        buttonState=state;
        mic.setVisibility(!ready || editing ? View.VISIBLE:View.GONE);
        mic.setImageResource(dictating?R.drawable.ic_finish_voice:ready?R.drawable.ic_mic:R.drawable.ic_live);
        field.setHint(dictating?"Speak now…":answering()?"Your answer":editing?"Type a command…":"Ask Pocket Live");
        if (ready && send.getVisibility()==View.GONE) {
            send.setScaleX(.8f); send.setScaleY(.8f);
            send.animate().scaleX(1).scaleY(1).setDuration(130).start();
        }
        send.setVisibility(ready?View.VISIBLE:View.GONE);
        mic.setContentDescription(dictating?(handsFree()?"Stop listening":"Finish dictation"):"Start hands-free conversation");
        mic.setBackground(ready?style.surface(Color.TRANSPARENT,24):style.accent());
        mic.setColorFilter(ready?Color.WHITE:LiveStyle.INK);
    }
    void show() {
        compose(false,"");
        wm.addView(card,lp);
        scheduleDock();
        card.setAlpha(0f);
        card.setScaleX(.96f); card.setScaleY(.96f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        service.registerReceiver(lock,new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }
    private void stopVoice() {
        pulse.mode(LivePulse.Mode.OFF);
        releaseInterruptMic();
        captureLease.cancel();
        dictating=false;
        if (voiceActivity!=null) voiceActivity.endVoice();
    }
    private void defocus() {
        if (editing) {
            imeShown=false;
            service.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(),0);
            field.clearFocus();
        }
        editing=false;
        field.setFocusable(false);
        lp.flags|=LayoutParams.FLAG_NOT_FOCUSABLE;
        lp.flags&=~LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
    }
    void close() {
        agentSession.end(agentSession.ticket(),AgentSession.State.CLOSED);
        deadlines.clear();
        BrightnessControl.cancel();
        endTalk();
        ui.removeCallbacks(expireConversation);
        detailLookup=null;
        recent.clear();navigation.clear();
        if(visualSession!=null)visualSession.close();
        reset();
        marker.clear();
        context.clear();
        stopVoice();
        defocus();
        card.removeCallbacks(dragFrame);
        ui.removeCallbacksAndMessages(null);
        service.unregisterReceiver(lock);
        wm.removeViewImmediate(card);
    }
    private boolean placedByHand,holdingBar,pointingAtTarget;
    private int dockGeneration;
    private long lastMeasure;
    private final Runnable dockCheck=this::measureBar;
    private boolean automaticDock(){
        return HarnessService.live==this && compact && !placedByHand && !holdingBar &&
            !editing && !dictating && !pointingAtTarget && replyView==null && !waitingForAndroid;
    }
    private void invalidateDock(){
        dockGeneration++;
        ui.removeCallbacks(dockCheck);
    }
    void scheduleDock(){
        if(!automaticDock())return;
        invalidateDock();
        long delay=Math.max(230,lastMeasure+750-SystemClock.uptimeMillis());
        ui.postDelayed(dockCheck,delay);
    }
    private void measureBar(){
        if(!automaticDock() || !card.isShown() || card.getHeight()<=0)return;
        String target=window();
        if(target.isEmpty() || LiveRules.systemPrompt(target))return;
        lastMeasure=SystemClock.uptimeMillis();
        int[] xy=new int[2];card.getLocationOnScreen(xy);
        int ticket=dockGeneration,base=dp(32),anchor=xy[1]+lp.y-base;
        int width=card.getWidth(),height=card.getHeight();
        int min=Math.max(dp(42),anchor-dp(236));
        int tall=dp(168);
        BarClearance slots=new BarClearance(xy[0],width,height,anchor,min,dp(12));
        READS.execute(()->{
            int lift=new BarPlacement(slots,tall).measure(service,target);
            ui.post(()->{
                if(lift<0 || ticket!=dockGeneration || !automaticDock() || !card.isShown() ||
                    width!=card.getWidth() || height!=card.getHeight() || !target.equals(window()))return;
                int[] now=new int[2];card.getLocationOnScreen(now);
                if(now[0]!=xy[0] || now[1]!=xy[1])return;
                int desired=base+lift;
                if(lp.y!=desired){lp.y=desired;moveCard();}
            });
        });
    }
    private boolean waitingForAndroid;
    private void layout() {
        invalidateDock();
        int previousWidth=lp.width;
        lp.width=Math.min(dp(compact && replyView==null && taskProgress==null?158:440),service.getResources().getDisplayMetrics().widthPixels-dp(28));
        if(previousWidth==dp(158) && lp.width>previousWidth && card.isAttachedToWindow() && LivePulse.motion(service)){
            card.setScaleX(.88f);
            card.animate().scaleX(1f).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        int reserved=replyView!=null || questionRows!=null?410:taskProgress!=null?300:message.getVisibility()==View.VISIBLE?300:170;
        int maxY=service.getResources().getDisplayMetrics().heightPixels-dp(reserved);
        lp.y=editing?dp(10):Math.max(dp(4),Math.min(restingY,maxY));
        if(replyView instanceof ChatCard && !placedByHand){
            Rect box=((ChatCard)replyView).source.composer;
            if(!box.isEmpty())lp.y=Math.min(maxY,Math.max(lp.y,service.getResources().getDisplayMetrics().heightPixels-box.top+dp(8)));
        }
        if (card.isAttachedToWindow()) wm.updateViewLayout(card,lp);
        card.setVisibility(waitingForAndroid?View.INVISIBLE:View.VISIBLE);
        scheduleDock();
    }
    private void pointAt(Node target){
        marker.show(target,true);
        if(!card.isAttachedToWindow())return;
        int generation=idForPoint++;
        invalidateDock();pointingAtTarget=true;
        ui.postDelayed(()->{
            if(generation+1!=idForPoint || !card.isAttachedToWindow())return;
            pointingAtTarget=false;
            if(!editing && !placedByHand)layout();
        },3200);
        card.postOnAnimation(()->{
            if(generation+1!=idForPoint || !card.isAttachedToWindow() || editing)return;
            int[] pos=new int[2];
            card.getLocationOnScreen(pos);
            if(pos[0]>=target.x2 || pos[0]+card.getWidth()<=target.x1 ||
                pos[1]>=target.y2 || pos[1]+card.getHeight()<=target.y1)return;
            int shift=pos[1]+card.getHeight()-target.y1+dp(14);
            lp.y=pos[1]>shift+dp(36)?lp.y+shift:dp(4);
            wm.updateViewLayout(card,lp);

        });
    }
    private int idForPoint;
    private void status(String s) {
        caption.setTextColor(interruptOnly || answering()?LiveStyle.LILAC:
            dictating?LiveStyle.MINT:s.contains("unavailable")?LiveStyle.CORAL:
            s.contains("Try again")?LiveStyle.AMBER:LiveStyle.MUTED);
        caption.setText(s);
        caption.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void compose(boolean focus,String note) {
        pulse.mode(LivePulse.Mode.OFF);
        row.removeAllViews();
        message.setVisibility(View.GONE);
        status(note);
        row.addView(stop);
        compact=!focus && !dictating && note.isEmpty() && field.command().isEmpty();
        if (compact) row.addView(keyboard);
        else row.addView(field,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(mic); row.addView(send);
        editing=focus;
        field.setFocusable(focus);
        field.setFocusableInTouchMode(focus);
        field.setCursorVisible(focus);
        if (focus) {
            lp.flags&=~LayoutParams.FLAG_NOT_FOCUSABLE;
            lp.flags|=LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        }
        syncButtons();
        layout();
        if (focus) {
            field.requestFocus();
            field.setSelection(field.length());
            ui.postDelayed(() -> {
                if (editing && field.hasWindowFocus())
                    service.getSystemService(InputMethodManager.class).showSoftInput(field,0);
            },45);
        }
    }
    private void startEditing() {
        endTalk();
        if(reviewActive){
            stopReviewVoice();stopVoice();rules.reset();
            compose(true,"");return;
        }
        if(answering()){
            questionTurn++;stopVoice();rules.reset();
            showQuestion(true,"Your answer");return;
        }
        if(visualSession!=null){visualSession.cancelPendingForInterruption();visualSession.stopSpeech();}
        reset();
        stopVoice();
        if(visualSession!=null)visualSession.hideForInput();
        compose(true,"");
    }
    private void collapse() {
        endTalk();
        if(answering()){
            questionTurn++;rules.reset();stopVoice();defocus();
            showQuestion(false,"Your answer");return;
        }
        reset();
        stopVoice();
        defocus();
        compose(false,"");
        if(visualSession!=null)visualSession.onInputCancelled();
    }
    private Intent microphoneIntent(){
        return new Intent(service,GoalActivity.class).putExtra("session",id).putExtra("ticket",captureLease.launch(interruptOnly))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }
    boolean acceptsVoice(int ticket,boolean playback){
        return captureLease.accepts(ticket,playback,locked()) && (playback?interruptOnly:dictating);
    }
    private void startVoice() {
        if(locked() || dictating)return;
        BrightnessControl.cancel();
        stopLocalSpeech();
        releaseInterruptMic();
        if(visualSession!=null){visualSession.cancelPendingForInterruption();visualSession.stopSpeech();visualSession.hideForInput();}
        boolean answer=answering();
        if(answer){
            questionTurn++;
            if(!appAgent.sameSource()){idle("Screen changed. Task stopped.");return;}
        }
        boolean keepReply=handsFree() && (replyView instanceof ReplyView || replyView instanceof ChatCard);
        if(reviewActive)stopReviewVoice();
        int token=answer || keepReply || reviewActive?rules.reset():reset();
        if(keepReply)ui.removeCallbacks(shrink);
        defocus();
        capturedWindow=window();
        if(!answer && !reviewActive)stageVoice(token);
        voicePrefix=field.command();
        dictating=true;
        if(answer)showQuestion(false,"Starting microphone…");
        else compose(false,conversation.active()?"Voice follow-ups · Starting…":"Starting microphone…");
        try {
            service.startActivity(microphoneIntent());
            ui.postDelayed(() -> {
                if (rules.current(token) && dictating && voiceActivity==null) voiceDone("Voice unavailable · Tap to type");
            },3000);
            ui.postDelayed(() -> {
                if (rules.current(token) && dictating && !handsFree()) {
                    stopVoice();
                    voiceDone(field.command().isEmpty()?"No speech detected · Tap to type":"Speech interrupted · Draft saved");
                }
            },30000);
        } catch (RuntimeException e) { voiceDone("Voice unavailable · Tap to type"); }
    }
    boolean wantsVoice() { return dictating; }
    void transcript(String s) {
        if (!dictating) return;
        if(turn!=null){turn.words=s;return;}
        if(marked!=null){ordinalWords=s;return;}
        fieldText(voicePrefix.isEmpty()?s:voicePrefix+" "+s);
        if(answering())return;
        if(replyView instanceof ReplyView && !s.isEmpty()){clearReply();layout();}
        ui.removeCallbacks(previewLater);
        marker.clear();
        ui.postDelayed(previewLater,180);
    }
    void voiceLevel(float level){if(dictating)pulse.level(level);}
    void voiceStatus(String s) {
        if(dictating && turn==null && marked==null)pulse.mode(LivePulse.Mode.INPUT);
        if(turn!=null && dictating){turn.panel.cue("Listening · “"+turn.decision.phrase+"” or “cancel”");return;}
        if (dictating) status(conversation.continuous()?"Listening · Say “stop” to finish":
                conversation.active()?"Voice "+conversation.turn()+" of 3 · "+s:s);
    }
    // A pause, lost microphone or blocked recording is terminal. A delayed
    // speaker callback must never start a fresh capture after this point.
    void voiceInterrupted(String reason){
        endTalk();
        stopVoice();
        visualSession.stopSpeech();
        fieldText("");
        voiceDone(reason);
    }
    void voiceDone(String s) {
        endTalk();
        if(answering()){
            questionTurn++;rules.reset();stopVoice();fieldText("");
            showQuestion(false,"Voice paused · Type or try again");return;
        }
        if(turn!=null){dictating=false;turn.failed();return;}
        if(marked!=null){dictating=false;marked.listening(false);return;}
        reset();
        dictating=false;
        captureLease.cancel();
        compose(false,s);
        visualSession.onInputCancelled();
    }
    void voiceFinal() {
        if (!dictating || HarnessService.live!=this) return;
        dictating=false;
        String words=turn!=null?turn.words:marked!=null?ordinalWords:field.command();
        if(VisualPlanner.offlineCommand(Hybrid.strip(words))){
            endTalk();
            fieldText("");
            visualSession.beginUtterance(words,true);
            return;
        }
        if(turn!=null){turn.finish();return;}
        if(marked!=null){
            MarkedChoices panel=marked;
            int selected=Ordinal.index(ordinalWords,panel.count);
            panel.listening(false);
            if(LiveRules.endTalk(ordinalWords)){idle("");return;}
            if(selected<0){panel.title.setText("Try a number");return;}
            ui.postDelayed(()->{if(marked==panel && !dictating)panel.choose.select(selected);},350);
            return;
        }
        if(LiveRules.endTalk(words)){
            BrightnessControl.cancel();
            endTalk();
            fieldText("");
            if(!visualSession.beginUtterance("stop",true))idle("");
            return;
        }
        // The transparent recorder may still be Android's active window when
        // finish() returns. Wait for the original app before routing any text.
        settleTranscript(captureLease.ticket(),0);
    }
    private void settleTranscript(int ticket,int attempt){
        if(ticket!=captureLease.ticket() || HarnessService.live!=this || dictating || editing)return;
        String target=window();
        if(!locked() && attempt<8 && (target.isEmpty() ||
                target.startsWith(service.getPackageName()+" / ") && !target.equals(capturedWindow))){
            ui.postDelayed(()->settleTranscript(ticket,attempt+1),75);
            return;
        }
        boolean start=LiveRules.startTalk(field.command());
        if(locked() || LiveRules.systemPrompt(target) || (!capturedWindow.isEmpty() && !target.equals(capturedWindow))
                || (conversation.active() && !sameConversationWindow())){
            fieldText("");
            idle("Screen changed. Voice paused.");
            return;
        }
        if(handsFree() && !field.command().isEmpty() && conversation.heard(target,locked(),SystemClock.elapsedRealtime())){
            ui.removeCallbacks(expireTalk);
            ui.postDelayed(expireTalk,LiveRules.Conversation.MAX_MS);
        }
        if(answering() && field.command().isEmpty()){voiceDone("No answer");return;}
        if(start && !answering()){
            fieldText("");
            if(!beginTalk(target,true)){idle("Switch to an unlocked app first.");return;}
            compose(false,"Conversation on · Say “stop” to finish");
            ui.postDelayed(nextTurn,300);
            return;
        }
        submit(true);
    }
    private boolean pausedSearch(String text,boolean spoken,long submitted){
        String cmd=text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.!]$","");
        if(!cmd.matches("pause task|resume task|delete paused task|cancel paused task"))return false;
        try{
            if(DeviceMemory.locked(service)){idle("Unlock to use paused searches.");return true;}
            MemoryVault vault=MemoryVault.checkpoint(service);
            if(cmd.endsWith("paused task")){
                vault.deleteCheckpoint();
                idle("Paused search cleared.");return true;
            }
            String source=window();
            String pkg=ScreenCapture.packageOf(source);
            GoCredential.Binding binding=GoCredential.binding(Hybrid.prefs(service));
            if(binding==null || !Hybrid.visualAllowed(service) || pkg.isEmpty()){
                idle("Open the original app with screen assistance enabled.");return true;
            }
            String scope=binding.provider+"/"+binding.consentRevision;
            if(cmd.equals("pause task")){
                String category=appAgent==null?"":appAgent.pauseCategory();
                if(category.isEmpty()){idle("Task stopped. Only a public search before its first action can be paused.");return true;}
                vault.save(SearchCheckpoint.save(category,pkg,scope,System.currentTimeMillis()));
                idle("Search paused for 10 minutes. Say “resume task” in this app.");return true;
            }
            Map<String,String> data=vault.load();
            String category=SearchCheckpoint.restore(data,pkg,scope,System.currentTimeMillis());
            vault.deleteCheckpoint();
            if(category.isEmpty() || !source.equals(window()) || locked()
                    || !GoCredential.current(Hybrid.prefs(service),binding) || !Hybrid.visualAllowed(service)){
                idle("No valid paused search for this app.");return true;
            }
            pursue(AppGoal.foreground("Find "+category,true),spoken,submitted);
        }catch(Exception unavailable){idle("Paused search unavailable. Nothing resumed.");}
        return true;
    }
    private void submit(){submit(false);}
    private void submit(boolean spoken) {
        long submitted=System.nanoTime();
        if (dictating || field.command().isEmpty()) return;
        BrightnessControl.cancel();
        String text=field.command();
        defocus();
        fieldText("");
        if(!reviewActive && pausedSearch(text,spoken,submitted))return;
        if(StopIntent.matches(Hybrid.strip(text)) && (appAgent!=null || reviewActive ||
                (visualSession!=null && visualSession.pending()))){
            boolean task=appAgent!=null || reviewActive;
            deadlines.clear();
            stopLocalSpeech();
            if(visualSession!=null){
                visualSession.cancelPendingForInterruption();
                visualSession.stopSpeech();
            }
            idle(task?"Task cancelled.":"Stopped.");
            return;
        }
        if(reviewActive){
            String stripped=Hybrid.strip(text).trim();
            if(handleReviewUtterance(stripped,spoken))return;
            failTask("");
        }
        if(LiveRules.cancelled(text))deadlines.clear();
        if(RecentTurns.clearCommand(Hybrid.strip(text))){clearConversation();return;}
        if(answering()){
            questionTurn++;stopLocalSpeech();rules.reset();stopVoice();
            if(VisualPlanner.offlineCommand(Hybrid.strip(text))){
                idle("");visualSession.beginUtterance(text,spoken);return;
            }
            appAgent.answer(text,spoken);
            return;
        }
        if(appAgent!=null){
            reset();
            pending.clear();
            visualSession.cancelPendingForInterruption();
            visualSession.stopSpeech();
        }
        if(alarmQuestion.pending()){
            ClockCommand answer=alarmQuestion.take(text,Calendar.getInstance(),SystemClock.elapsedRealtime());
            if(answer!=null){
                if(locked() || replyWindow.isEmpty() || !replyWindow.equals(window())){
                    idle("Screen changed. Alarm cancelled.");return;
                }
                forgetQuestion();
                completed(PhoneActions.run(service,PhoneCommand.clock(answer)));return;
            }
            if(LiveRules.cancelled(text)){
                forgetQuestion();idle("Alarm cancelled.");return;
            }
        }
        if(alarmQuestion.offer(text,Calendar.getInstance(),SystemClock.elapsedRealtime())){
            reset();stopLocalSpeech();stopVoice();
            replyWindow=window();awaiting="";
            String prompt=alarmQuestion.prompt();
            int ticket=++questionTurn;
            compose(false,prompt);
            ui.postDelayed(()->{
                if(ticket==questionTurn && alarmQuestion.pending())idle("Alarm request expired.");
            },60000);
            if(spoken){
                localVoice=new BoardVoice(service,ok->{
                    if(ticket!=questionTurn || !alarmQuestion.pending() || HarnessService.live!=this)return;
                    stopLocalSpeech();
                    if(ok && !editing && !dictating && replyWindow.equals(window()) &&
                        service.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED)
                        startVoice();
                });
                localVoice.say(prompt,null);
            }
            return;
        }
        if(!awaiting.isEmpty() && SystemClock.elapsedRealtime()<replyUntil &&
                !replyWindow.isEmpty() && !LiveRules.cancelled(text)){
            String question=awaiting;
            String target=replyWindow;
            forgetQuestion();
            String full=(question.equals("Timer")?"Start a timer for ":"Set an alarm for ")+text;
            ClockCommand candidate=ClockCommand.parse(full,Calendar.getInstance());
            if(candidate!=null && (candidate.hour>=0 || candidate.seconds>0)){
                // A bare time is a draft. Never dispatch it automatically across a window change.
                if(!target.equals(window())){idle("Screen changed. Ask again.");return;}
                fieldText(full);
                startEditing();
                return;
            }
        }
        forgetQuestion();
        begin(text,spoken,submitted);
    }
    private void working(String phase) {
        clearQuestionRows();
        pulse.mode(LivePulse.Mode.WORK);
        compact=false;
        headline.setText(goal);
        detail.setText(phase+"…");
        if (summary.getParent()==row && cancel.getParent()==row) { card.setVisibility(View.VISIBLE); return; }
        row.removeAllViews();
        message.setVisibility(View.GONE);
        status("");
        row.addView(stop);
        summary.setOnTouchListener(null);
        summary.setOnClickListener(v -> { fieldText(goal); startEditing(); });
        row.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(mic);
        row.addView(cancel);
        layout();
    }
    private void result(String text) {
        pulse.mode(LivePulse.Mode.OFF);
        compact=false;
        row.removeAllViews();
        if (text.length()<=72 && text.indexOf('\n')<0 && service.getResources().getConfiguration().fontScale<=1.15f) {
            status("");
            message.setVisibility(View.GONE);
            TextView answer=style.label(text,16,Color.WHITE);
            answer.setLineSpacing(dp(2),1);
            answer.setGravity(Gravity.CENTER_VERTICAL);
            answer.setMinimumHeight(dp(48));
            answer.setPadding(dp(6),dp(5),dp(8),dp(5));
            answer.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            ui.postDelayed(shrink,Math.max(5500,text.length()*120));
            answer.setOnClickListener(v -> {fieldText(goal); startEditing();});
            answer.setOnTouchListener(drag);
            row.addView(stop);
            row.addView(answer,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(mic);
            syncButtons();
            layout();
            answer.setAlpha(.55f);
            answer.animate().alpha(1f).setDuration(125).start();
            return;
        }
        status("Pocket Live");
        caption.setTextColor(0xffa4dcd4);
        message.scrollTo(0,0);
        message.setText(text);
        message.setVisibility(View.VISIBLE);
        row.addView(stop); row.addView(edit);
        row.addView(new View(service),new LinearLayout.LayoutParams(0,1,1));
        row.addView(primary);
        layout();
        message.setAlpha(.45f);
        message.animate().alpha(1f).setDuration(145).start();
    }
    private void idle(String text) {
        endTalk();
        stopVoice();
        reset();
        pending.clear();
        forgetQuestion();
        if (text.isEmpty()) { goal=null; compose(false,""); }
        else result(text);
    }
    private static final java.util.concurrent.ExecutorService READS=java.util.concurrent.Executors.newSingleThreadExecutor();
    private GoGateway pendingGateway;
    private AppAgent appAgent;
    private int questionTurn;
    private boolean answering(){return appAgent!=null && appAgent.waiting();}
    private MarkedChoices questionRows;
    private void clearQuestionRows(){
        if(questionRows==null)return;
        hideGuide();
        card.removeView(questionRows);
        questionRows=null;
        if(taskProgress!=null)taskProgress.setVisibility(View.VISIBLE);
    }
    void showQuestion(boolean focus,String note){
        if(!answering())return;
        if(focus)hideGuide();
        compose(focus,note);
        AppAgent owner=appAgent;
        QuestionChoices choices=owner.choices();
        if(choices==null || !choices.line.equals(owner.question())){
            clearQuestionRows();
            message.setText(owner.question());
            message.scrollTo(0,0);
            message.setVisibility(View.VISIBLE);
        }else if(questionRows==null){
            AgentSession.Ticket ticket=agentSession.ticket();
            questionRows=new MarkedChoices(service,style,choices,index->{
                if(owner!=appAgent || !answering() || !agentSession.current(ticket)
                        || owner.choices()!=choices || !owner.sameSource() || !choices.claim())return;
                questionTurn++;stopLocalSpeech();stopVoice();defocus();fieldText("");
                owner.answer(index==0?"first":"second",false);
            });
            if(taskProgress!=null)taskProgress.setVisibility(View.GONE);
            card.addView(questionRows,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
        }
        field.setHint(dictating?"Speak now…":"Your answer");
        row.removeView(stop);
        row.addView(cancel,0);
        layout();
    }
    void askForDetail(AppAgent owner,boolean spoken){
        if(owner!=appAgent || !answering())return;
        int ticket=++questionTurn;
        stopLocalSpeech();stopVoice();defocus();fieldText("");
        showQuestion(false,owner.sameSource()?"One question":"Task paused");
        if(questionRows!=null){
            final int version=++guideVersion;
            final MarkedChoices shown=questionRows;
            ui.postDelayed(()->{
                if(version!=guideVersion || questionRows!=shown || owner!=appAgent || !answering()
                        || !owner.sameSource() || !card.isShown() || editing || holdingBar)return;
                int[] at=new int[2];card.getLocationOnScreen(at);
                questionPins.guide(owner.choiceAnchors(),style,new Rect(at[0],at[1],
                        at[0]+card.getWidth(),at[1]+card.getHeight()));
            },200);
        }
        if(!spoken || !owner.sameSource())return;
        localVoice=new BoardVoice(service,ok->{
            if(ticket!=questionTurn || owner!=appAgent || !answering())return;
            stopLocalSpeech();
            if(!ok || service.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
            ui.postDelayed(()->{
                if(ticket==questionTurn && owner==appAgent && answering() && !editing && !dictating &&
                    owner.sameSource() && !MicAvailability.busy(service,null))startVoice();
            },350);
        });
        localVoice.say(owner.question(),null);
    }
    void pursue(AppGoal task,boolean spoken,long submitted){
        reset();pending.clear();forgetQuestion();if(!spoken)endTalk();stopVoice();defocus();fieldText("");
        goal=task.request;
        agentSession.begin(goal,task.draftResult);
        if(task.draftResult){
            destination=task.destination;
            startTaskRun();
            appAgent=new AppAgent(service,this,task,this);
        }else appAgent=new AppAgent(service,this,task);
        appAgent.start(spoken,submitted);
    }
    private RowScan listScan;
    private int reset() {
        agentSession.end(agentSession.ticket(),AgentSession.State.CANCELLED);
        reviewTicket=null;
        clearQuestionRows();
        listScan=null;
        pulse.mode(LivePulse.Mode.OFF);
        if(appAgent!=null){
            questionTurn++;stopLocalSpeech();defocus();fieldText("");buttonState=-1;
            appAgent.cancel();appAgent=null;
        }
        YouTubePlayback.cancel();
        if(pendingGateway!=null){pendingGateway.cancel();pendingGateway=null;}
        invalidateDock();pointingAtTarget=false;
        waitingForAndroid=false;
        idForPoint++;
        clearReply();
        clearTaskRun();
        preview=Collections.emptyList();
        ui.removeCallbacks(previewLater);
        ui.removeCallbacks(shrink);
        marker.clear();

        return rules.reset();
    }

    // ------------------------------------------------------------------ verified result review

    @Override public boolean awaitingResult(){
        return HarnessService.live==this && taskRun!=null && taskRun.stage()==TaskRun.Stage.SEARCH;
    }

    private boolean reviewConsentCurrent(GoCredential.Binding provider){
        return provider!=null && Hybrid.visualAllowed(service)
            && GoCredential.current(Hybrid.prefs(service),provider);
    }

    private String reviewProblem(){
        if(locked())return "Screen locked. Review cancelled.";
        if(reviewProvider==null || !reviewConsentCurrent(reviewProvider))
            return "Provider settings changed. Review cancelled.";
        if(reviewBinding==null || reviewBinding.window.isEmpty()
                || !reviewBinding.window.equals(ScreenCapture.activeWindow(service))
                || ScreenCapture.unsafeWindow(service,reviewBinding.window)!=null)
            return "Screen changed. Review cancelled.";
        return "";
    }

    private boolean reviewBasicValid(){
        return reviewActive && taskRun!=null && reviewFrame!=null && reviewBinding!=null && reviewProblem().isEmpty();
    }

    private void startTaskRun(){
        taskGeneration++;
        taskStartedAt=SystemClock.elapsedRealtime();
        taskRun=new TaskRun(taskGeneration,taskStartedAt);
        reviewActive=false;reviewBusy=false;reviewSpoken=false;reviewLabel="";
        reviewFrame=null;reviewBinding=null;reviewProvider=null;reviewGeneration=0;reviewEpoch++;
        ui.removeCallbacks(reviewTimeout);ui.removeCallbacks(reviewRecheck);
        reviewVoiceTicket=0;voiceTurn.cancel();
        if(taskProgress==null)taskProgress=new TaskProgress(service);
        if(taskProgress.getParent()==null){
            int index=card.indexOfChild(row);
            card.addView(taskProgress,index<0?-1:index,new LinearLayout.LayoutParams(-1,-2));
        }
        renderTaskProgress();
        layout();
        ui.postDelayed(reviewTimeout,TaskRun.TTL_MS);
    }

    private void renderTaskProgress(){
        if(taskProgress==null)return;
        if(taskRun==null){
            card.removeView(taskProgress);taskProgress=null;return;
        }
        TaskRun.Stage stage=taskRun.stage();
        if(stage==TaskRun.Stage.SEARCH){
            final long generation=taskGeneration;
            taskProgress.render(stage,"",null,()->cancelReview(generation));
        }else if(stage==TaskRun.Stage.REVIEW){
            final long generation=reviewGeneration;
            taskProgress.destination(destination);
            taskProgress.render(stage,reviewLabel,()->acceptReview(generation),()->cancelReview(generation));
        }else{
            taskProgress.render(stage,"",null,null);
        }
    }

    private void clearTaskRun(){
        reviewScope=null;
        boolean hadVoice=reviewVoiceTicket!=0;
        ui.removeCallbacks(reviewTimeout);
        ui.removeCallbacks(reviewRecheck);
        if(taskRun!=null){taskRun.cancel();taskRun=null;}
        voiceTurn.cancel();reviewVoiceTicket=0;
        if(hadVoice)stopLocalSpeech();
        reviewActive=false;reviewBusy=false;reviewSpoken=false;reviewLabel="";
        reviewFrame=null;reviewBinding=null;reviewProvider=null;reviewGeneration=0;reviewEpoch++;
        if(taskProgress!=null){card.removeView(taskProgress);taskProgress=null;}
    }

    private void failTask(String message){
        reviewScope=null;
        AgentSession.State reason=locked()?AgentSession.State.LOCKED:
            reviewProvider!=null && !reviewConsentCurrent(reviewProvider)?
                AgentSession.State.PROVIDER_CHANGED:
            taskRun!=null && taskRun.stage()==TaskRun.Stage.EXPIRED?
                AgentSession.State.EXPIRED:AgentSession.State.CANCELLED;
        agentSession.end(agentSession.ticket(),reason);
        reviewTicket=null;
        boolean hadVoice=reviewVoiceTicket!=0;
        ui.removeCallbacks(reviewTimeout);
        ui.removeCallbacks(reviewRecheck);
        if(taskRun!=null){taskRun.cancel();taskRun=null;}
        voiceTurn.cancel();reviewVoiceTicket=0;
        if(hadVoice)stopLocalSpeech();
        reviewActive=false;reviewBusy=false;reviewSpoken=false;reviewLabel="";
        reviewFrame=null;reviewBinding=null;reviewProvider=null;reviewGeneration=0;reviewEpoch++;
        if(taskProgress!=null){card.removeView(taskProgress);taskProgress=null;}
        if(!message.isEmpty())idle(message);
    }

    @Override public void resultVerified(String label,ScreenFrame frame,ScreenBinding binding,
                                         GoCredential.Binding provider,boolean spoken){
        if(taskRun==null || taskRun.stage()!=TaskRun.Stage.SEARCH || frame==null || binding==null
                || !binding.matches(frame)){
            failTask("The result changed. Stopped.");return;
        }
        if(!frame.window.equals(ScreenCapture.activeWindow(service)) || locked()
                || ScreenCapture.unsafeWindow(service,frame.window)!=null
                || !reviewConsentCurrent(provider)){
            failTask("The result changed. Stopped.");return;
        }
        long now=SystemClock.elapsedRealtime();
        long generation=taskGeneration;
        if(!taskRun.offer(generation,now,label)){
            boolean expired=taskRun.stage()==TaskRun.Stage.EXPIRED;
            failTask(expired?"The result expired. Stopped.":"That result can’t be carried over.");
            return;
        }
        reviewTicket=agentSession.review(agentSession.ticket());
        if(reviewTicket==null){failTask("Task expired.");return;}
        // Bind what is shown. Only the existing explicit acceptance path can consume it.
        reviewScope=ActionGate.reviewed(reviewTicket.taskId,reviewTicket.revision,
            "prepare_draft",draftDestination(),label,now,TaskRun.TTL_MS-(now-taskStartedAt));
        if(reviewScope==null){failTask("Invalid review.");return;}
        appAgent=null;
        marker.clear();
        context.clear();
        imageSource="";imageDigest="";imageUntil=0;
        reviewActive=true;reviewBusy=false;reviewGeneration=generation;reviewLabel=label;
        reviewFrame=frame;reviewBinding=binding;reviewProvider=provider;reviewSpoken=spoken;
        reviewEpoch++;
        reviewVoiceTicket=voiceTurn.begin();
        ui.removeCallbacks(reviewTimeout);
        long elapsed=Math.max(0,now-taskStartedAt);
        long remaining=TaskRun.TTL_MS-elapsed;
        if(remaining<1)remaining=1;
        ui.postDelayed(reviewTimeout,remaining);
        renderTaskProgress();
        // The progress card now owns cancel. Retire the searching row and
        // keep voice and keyboard input available for the review response.
        compose(false,"");
        if(spoken && voiceTurn.current(reviewVoiceTicket))sayReviewPrompt(label);
    }

    private void sayReviewPrompt(String label){
        final long ticket=reviewVoiceTicket;
        if(ticket==0 || !voiceTurn.current(ticket) || !reviewActive)return;
        String options=destination.effect+" Say "+destination.action+" or cancel.";
        String line="Result ready: "+label+". "+options;
        if(line.length()>260 || Hybrid.sensitive(line))
            line="Result ready. "+options;
        stopLocalSpeech();
        localVoice=new BoardVoice(service,new BoardVoice.Listener(){
            @Override public void started(String words){
                if(!voiceTurn.current(ticket) || !reviewActive)return;
                visualSpeechStarted(words);
            }
            @Override public void finished(boolean ok){
                if(!voiceTurn.current(ticket) || !reviewActive)return;
                stopLocalSpeech();
                releaseInterruptMic();
                scheduleFollowUp(ok?350:1100);
            }
        });
        localVoice.say(line,null);
    }

    private void stopReviewVoice(){
        if(reviewVoiceTicket!=0){
            if(voiceTurn.current(reviewVoiceTicket))voiceTurn.finish(reviewVoiceTicket);
            else voiceTurn.cancel();
            reviewVoiceTicket=0;
        }else voiceTurn.cancel();
        if(localVoice!=null)stopLocalSpeech();
        releaseInterruptMic();
    }

    private boolean handleReviewUtterance(String text,boolean spoken){
        if(!reviewActive || text==null || text.isEmpty())return false;
        String lower=text.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$","").trim();
        if(destination.accepts(lower)){
            acceptReview(reviewGeneration);
            return true;
        }
        if(Clarifications.cancel(text) || LiveRules.endTalk(text) || lower.matches("^(?:no|cancel|stop|never ?mind)$")){
            cancelReview(reviewGeneration);
            return true;
        }
        if(destination.explains(lower)){
            if(!reviewBusy)checkReviewSource(true,spoken);
            return true;
        }
        return false;
    }

    private void acceptReview(final long generation){
        if(!reviewActive || taskRun==null || generation!=reviewGeneration || generation!=taskGeneration || reviewBusy)return;
        if(!reviewBasicValid()){
            String problem=reviewProblem();
            failTask(problem.isEmpty()?"The review is no longer active.":problem);
            return;
        }
        stopReviewVoice();
        reviewBusy=true;
        final int epoch=reviewEpoch;
        final ScreenFrame frame=reviewFrame;
        final ScreenBinding binding=reviewBinding;
        final GoCredential.Binding provider=reviewProvider;
        final String expected=reviewLabel;
        final boolean voiced=reviewSpoken;
        READS.execute(()->{
            ScreenCapture.Recheck checked;
            try{
                boolean eligible=provider!=null && Hybrid.visualAllowed(service)
                    && GoCredential.current(Hybrid.prefs(service),provider)
                    && frame.window.equals(ScreenCapture.activeWindow(service));
                checked=eligible?ScreenCapture.recheck(service,frame,binding,SystemClock.elapsedRealtime())
                    :new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"changed");
            }catch(RuntimeException failure){
                checked=new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"unavailable");
            }
            final ScreenCapture.Recheck settled=checked;
            ui.post(()->acceptReviewVerified(generation,epoch,voiced,expected,settled));
        });
    }

    private void acceptReviewVerified(long generation,int epoch,boolean voiced,String expected,
                                      ScreenCapture.Recheck settled){
        if(!reviewActive || taskRun==null || generation!=reviewGeneration || generation!=taskGeneration
                || epoch!=reviewEpoch || !reviewBusy)return;
        if(!reviewBasicValid()){
            String problem=reviewProblem();
            failTask(problem.isEmpty()?"The review is no longer active.":problem);
            return;
        }
        if(settled.status!=ScreenCapture.Status.SAME || settled.frame==null || settled.binding==null){
            failTask("The result changed. Nothing opened.");
            return;
        }
        ScreenBinding.Anchor original=reviewBinding.uniqueDraftSource(expected);
        ScreenBinding.Anchor fresh=settled.binding.uniqueDraftSource(expected);
        ScreenFrame.Item item=original==null?null:settled.frame.find(original.id);
        if(item==null || fresh==null || !original.id.equals(fresh.id) || !original.sameGeometry(fresh)
                || !expected.equals(item.label) || AgentStep.risky(expected)){
            failTask("The result changed. Nothing opened.");
            return;
        }
        long now=SystemClock.elapsedRealtime();
        if(!taskRun.accept(generation,now)){
            boolean expired=taskRun.stage()==TaskRun.Stage.EXPIRED;
            failTask(expired?"The result expired. Nothing opened.":"The review is no longer active.");
            return;
        }
        if(!agentSession.current(reviewTicket)){failTask("The result expired. Nothing opened.");return;}
        String label=taskRun.take(generation,now);
        ActionGate.Approval scope=reviewScope;
        reviewScope=null;
        if(label.isEmpty() || scope==null || !scope.consume(reviewTicket.taskId,reviewTicket.revision,
                "prepare_draft",draftDestination(),label,now)){
            boolean expired=taskRun.stage()==TaskRun.Stage.EXPIRED;
            failTask(expired?"The result expired. Nothing opened.":"The review is no longer active.");
            return;
        }
        // The accepted public label is consumed once. Clear screen-derived state
        // and pending callbacks before switching to the local draft preview.
        voiceTurn.cancel();reviewVoiceTicket=0;
        if(localVoice!=null)stopLocalSpeech();
        ui.removeCallbacks(reviewTimeout);ui.removeCallbacks(reviewRecheck);
        marker.clear();
        context.clear();
        imageSource="";imageDigest="";imageUntil=0;
        reviewActive=false;reviewBusy=false;reviewSpoken=false;reviewLabel="";
        reviewFrame=null;reviewBinding=null;reviewProvider=null;reviewGeneration=0;reviewEpoch++;
        if(taskProgress!=null){card.removeView(taskProgress);taskProgress=null;}
        if(visualSession!=null){visualSession.cancelPendingForInterruption();visualSession.stopSpeech();}
        taskRun=null;
        try{
            if(destination==AppGoal.Destination.MAIL){
                MailDraft preview=MailDraft.review("","Result",label);
                DraftActivity.launchReview(service,preview.name,preview.subject,preview.body,voiced);
            }else if(destination==AppGoal.Destination.BOARD || destination==AppGoal.Destination.LIST){
                BoardActivity.fromReviewedTitle(service,label,destination==AppGoal.Destination.LIST,taskStartedAt+TaskRun.TTL_MS);
            }else{agentSession.end(reviewTicket,AgentSession.State.FAILED);idle("Destination unavailable.");return;}
            agentSession.end(reviewTicket,AgentSession.State.COMPLETED);
        }catch(RuntimeException blocked){
            agentSession.end(reviewTicket,AgentSession.State.FAILED);
            idle("Couldn’t open the selected destination.");
            return;
        }
        HarnessService.stopLive();
    }

    private void cancelReview(long generation){
        if(taskRun==null || generation!=taskGeneration)return;
        TaskRun.Stage stage=taskRun.stage();
        if(stage!=TaskRun.Stage.REVIEW && stage!=TaskRun.Stage.SEARCH)return;
        stopReviewVoice();
        taskRun.cancel();
        failTask("Task cancelled.");
    }

    private void onReviewTimeout(){
        if(taskRun==null)return;
        long now=SystemClock.elapsedRealtime();
        TaskRun.Stage stage=taskRun.stage();
        if(stage==TaskRun.Stage.SEARCH){
            taskRun.offer(taskGeneration,now,"");
            if(taskRun!=null && taskRun.stage()==TaskRun.Stage.EXPIRED)failTask("Task expired.");
            else if(taskRun!=null){
                long remaining=TaskRun.TTL_MS-Math.max(0,now-taskStartedAt);
                if(remaining>0)ui.postDelayed(reviewTimeout,remaining);
            }
            return;
        }
        if(stage!=TaskRun.Stage.REVIEW)return;
        taskRun.take(reviewGeneration,now);
        if(taskRun!=null && taskRun.stage()==TaskRun.Stage.EXPIRED)failTask("The result expired. Nothing opened.");
        else if(taskRun!=null){
            long remaining=TaskRun.TTL_MS-Math.max(0,now-taskStartedAt);
            if(remaining>0)ui.postDelayed(reviewTimeout,remaining);
        }
    }

    private void checkReviewSource(){checkReviewSource(false,false);}

    private void checkReviewSource(boolean explain,boolean spoken){
        if(!reviewActive || taskRun==null || taskRun.stage()!=TaskRun.Stage.REVIEW)return;
        if(!reviewBasicValid()){
            String problem=reviewProblem();
            failTask(problem.isEmpty()?"Screen changed. Review cancelled.":problem);
            return;
        }
        final long generation=reviewGeneration;
        final int epoch=reviewEpoch;
        final ScreenFrame frame=reviewFrame;
        final ScreenBinding binding=reviewBinding;
        final GoCredential.Binding provider=reviewProvider;
        READS.execute(()->{
            ScreenCapture.Recheck checked;
            try{
                boolean eligible=provider!=null && Hybrid.visualAllowed(service)
                    && GoCredential.current(Hybrid.prefs(service),provider)
                    && frame.window.equals(ScreenCapture.activeWindow(service));
                checked=eligible?ScreenCapture.recheck(service,frame,binding,SystemClock.elapsedRealtime())
                    :new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"window_or_consent");
            }catch(RuntimeException failure){
                checked=new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"unavailable");
            }
            final ScreenCapture.Recheck settled=checked;
            ui.post(()->{
                if(!reviewActive || taskRun==null || generation!=reviewGeneration || epoch!=reviewEpoch)return;
                if(!reviewBasicValid()){
                    String problem=reviewProblem();
                    failTask(problem.isEmpty()?"Screen changed. Review cancelled.":problem);
                    return;
                }
                if(settled.status!=ScreenCapture.Status.SAME){
                    failTask("The result changed. Review cancelled.");return;
                }
                if(!explain || reviewBusy)return;
                if(!taskRun.reviewing(generation,SystemClock.elapsedRealtime()) || !agentSession.current(reviewTicket)){
                    failTask("The result expired. Nothing opened.");return;
                }
                stopReviewVoice();
                compose(false,"Say "+destination.action+" or cancel");
                if(spoken){
                    reviewVoiceTicket=voiceTurn.begin();
                    sayReviewPrompt(reviewLabel);
                }
            });
        });
    }
    private void dispatchPhone(PhoneCommand command,int token,int retry) {
        if(!rules.current(token)) return;
        String target=window();
        if(target.isEmpty() && retry<10){
            ui.postDelayed(() -> dispatchPhone(command,token,retry+1),65);
            return;
        }
        if(target.isEmpty() || LiveRules.systemPrompt(target) || (conversation.active() && !sameConversationWindow())){
            idle("Switch to an unlocked app first.");
            return;
        }
        if(handsFree() && command.kind.equals("app")){
            runAction(token,"open "+command.value,Collections.emptyList(),target);return;
        }
        if(handsFree() && command.kind.equals("web"))expectBrowser(command.value);
        String result=PhoneActions.run(service,command);
        if(!handoff.isEmpty()){awaitVoiceApp(token,0);return;}
        if(result.equals("No compatible app found.") && command.kind.matches("calendar|calculator|browser|email|camera")){
            runAction(token,"open "+command.kind,Collections.emptyList(),target);
            return;
        }
        completed(result);
    }
    private final Runnable checkTranslation=this::verifyTranslation;
    private void verifyTranslation(){
        if(!(replyView instanceof ChatCard) || dictating)return;
        ChatCard view=(ChatCard)replyView;
        READS.execute(()->{
            try{if(view.source.current(service))return;}catch(RuntimeException stale){}
            ui.post(()->{if(replyView==view)idle("");});
        });
    };
    void resize(){
        hideGuide();
        if(reviewActive)failTask("Screen rotated. Review cancelled.");
        if(visualSession!=null)visualSession.onConfigurationChanged();
        layout();
    }
    void onScreenEvent(boolean windowsOnly){
        // Adding a pass-through overlay can itself emit WINDOWS_CHANGED.
        if(questionRows!=null && (!windowsOnly || !answering() || !appAgent.sameSource()))hideGuide();
        if(reviewActive){
            if(!reviewBasicValid()){
                String problem=reviewProblem();
                failTask(problem.isEmpty()?"Screen changed. Review cancelled.":problem);
                return;
            }
            ui.removeCallbacks(reviewRecheck);
            ui.postDelayed(reviewRecheck,200);
        }
        if(replyView instanceof ChatCard && !dictating){
            ChatCard view=(ChatCard)replyView;
            if(!view.source.window.equals(window())){idle("");return;}
            ui.removeCallbacks(checkTranslation);
            ui.postDelayed(checkTranslation,250);
        }
        if(conversation.active() && !dictating && !interruptOnly && !sameConversationWindow()){
            String target=window();
            if(!handoff.isEmpty() && target.startsWith(handoff+" / "))arrive(target);
            else if(handoff.isEmpty() || locked() || LiveRules.systemPrompt(target))endTalk();
        }
        if(visualSession!=null)visualSession.onScreenEvent();
    }
    int sessionPrepare(boolean spoken){ int token=reset(); pending.clear(); forgetQuestion(); if(!spoken)endTalk(); stopVoice(); defocus(); fieldText(""); return token; }
    void sessionWorking(String title,String phase){ goal=title; working(phase); }
    boolean activateNavigation(String expected, ScreenBinding.Anchor anchor){
        if(!expected.equals(window()) || LiveRules.manual(anchor.targetLabel))return false;
        AccessibilityNodeInfo root=ScreenCapture.rootFor(service,expected);
        if(root==null)return false;
        try{
            AccessibleScreen snapshot=new AccessibleScreen(expected);
            snapshot.read(root,0);
            if(!snapshot.complete())return false;
            Node match=null;
            for(Node node:snapshot.buttons){
                if(!node.label.equalsIgnoreCase(anchor.targetLabel))continue;
                if(match!=null || node.checkable || node.switchControl || node.nestedAction ||
                    !node.clickable || node.x1!=anchor.tx1 || node.y1!=anchor.ty1 ||
                    node.x2!=anchor.tx2 || node.y2!=anchor.ty2)return false;
                match=node;
            }
            return match!=null && ScreenCapture.unsafeWindow(service,expected)==null && clickInWindow(expected,match);
        }catch(RuntimeException unavailable){return false;}
        finally{root.recycle();}
    }
    void sessionIdle(String text){ idle(text); }
    void sessionPresent(LiveReply reply){ present(reply); }
    void sessionCompact(String note){ compose(false,note==null?"":note); }
    void sessionHint(String note){ status(note==null?"":note); }
    void sessionListen(){ if(conversation.active() && !sameConversationWindow())endTalk();startVoice(); }
    void sessionNavigate(String request,ScreenGoal task,boolean spoken,String origin,String sessionId){
        task.spoken=spoken; if(task.openResult)task.plannerSession=sessionId;
        try{
            String pkg=Offline.resolve(service,task);
            if(pkg==null || pkg.equals(service.getPackageName())){ idle("Use the app’s full name."); return; }
            if(!origin.equals(window()) || service.getSystemService(KeyguardManager.class).isKeyguardLocked()){
                idle("Screen changed. Try again."); return;
            }
            if(!origin.startsWith(pkg+" / ") && !apply("open "+task.app,pkg,null)){ idle("App unavailable."); return; }
            follow(request,task,pkg);
        }catch(RuntimeException e){ idle("Couldn’t open "+task.app+"."); }
    }
    VisualSession visualSession(){ return visualSession; }
    /** Routes a decoded voice transcript through the same path as voiceFinal -> submit(true). */
    void testVoiceTurn(String transcript){
        if(dictating){ fieldText(transcript); return; }
        if(LiveRules.startTalk(transcript) || LiveRules.endTalk(transcript)){
            capturedWindow=window();
            fieldText(transcript);
            dictating=true;
            voiceFinal();
            return;
        }
        fieldText(transcript); submit(true);
    }
    void testTypedTurn(String text){
        if(dictating) return;
        fieldText(text); submit(false);
    }
    private static final java.util.concurrent.ExecutorService CLOUD=java.util.concurrent.Executors.newFixedThreadPool(2);
    void cloud(String raw,boolean spoken){
        visualSession.route(Hybrid.strip(raw),spoken);
    }
    void legacyCloud(String raw,boolean spoken){
        cloudCall(Hybrid.strip(raw),UUID.randomUUID().toString(),null,spoken,null);
    }
    private void cloudCall(String request,String session,String excerpt,boolean spoken,String source){
        int token=reset();
        pending.clear();forgetQuestion();if(!spoken || excerpt!=null)endTalk();stopVoice();defocus();fieldText("");
        if(!Hybrid.enabled(service)){idle("Enable DeepSeek in Pocket Live first.");return;}
        boolean revision=excerpt==null && RecentTurns.correction(request) && continuingChat(request);
        if(!revision && !Hybrid.allowed(request)){idle("Rephrase without private codes or conflicting instructions.");return;}
        String origin=window();
        if(service.getSystemService(KeyguardManager.class).isKeyguardLocked() || LiveRules.systemPrompt(origin)){
            idle("Unlock and close any system prompt first.");return;
        }
        goal=request;
        working(excerpt==null?"Asking DeepSeek":"Writing with DeepSeek");
        Journey cardHost=new Journey(token,new ScreenGoal("DeepSeek","","Review"),"");
        ui.postDelayed(()->{if(cardHost.current())idle("DeepSeek timed out.");},22000);
        GoCredential.Binding bound=GoCredential.binding(Hybrid.prefs(service));
        if(bound==null){idle("Enable DeepSeek in Pocket Live first.");return;}
        String scope=conversationScope(bound,origin);
        List<Map<String,String>> history=PlannerContext.prior(recent,scope,"",SystemClock.elapsedRealtime(),excerpt==null && !locked());
        GoGateway gateway=new GoGateway(bound);
        pendingGateway=gateway;
        CLOUD.execute(()->{
            if(!cardHost.current())return;
            try{
                String json=gateway.call(service,session,request,excerpt,history);
                Hybrid result=new Hybrid(request,json,excerpt!=null,revision);
                ScreenGoal task=result.task;
                String pkg=task==null?null:Offline.resolve(service,task);
                ui.post(()->{
                    if(!cardHost.current())return;
                    if(!GoCredential.current(Hybrid.prefs(service),bound) || !Hybrid.enabled(service) || !origin.equals(window()) ||
                        service.getSystemService(KeyguardManager.class).isKeyguardLocked()){
                        idle("Screen changed. Try again.");return;
                    }
                    if(task!=null){
                        if(pkg==null || pkg.equals(service.getPackageName())){idle("Use the app’s full name.");return;}
                        task.spoken=spoken; if(task.openResult)task.plannerSession=session;
                        try{
                            if(!origin.startsWith(pkg+" / ") && !apply("open "+task.app,pkg,null)){
                                idle("App unavailable.");return;
                            }
                            follow(request,task,pkg);
                        }catch(RuntimeException e){idle("Couldn’t open "+task.app+".");}
                    }else if(result.draft){
                        Journey review=new Journey(reset(),cardHost.task,"");
                        review.deadline=SystemClock.elapsedRealtime()+180000;
                        String mailApp=MailComposer.supports(service,source)?source:null;
                        String label="Open in mail";
                        if(mailApp!=null){
                            try{
                                android.content.pm.PackageManager pm=service.getPackageManager();
                                label="Open in "+pm.getApplicationLabel(pm.getApplicationInfo(mailApp,0));
                            }catch(android.content.pm.PackageManager.NameNotFoundException ignored){idle("Mail app unavailable.");return;}
                        }
                        review.offer(spoken,Decision.OPEN,"DeepSeek  ·  Draft",result.title,result.body,label,()->{
                            if(!origin.equals(window()) || service.getSystemService(KeyguardManager.class).isKeyguardLocked()){
                                idle("Screen changed. Draft closed.");return;
                            }
                            boolean opened=MailComposer.open(service,new MailDraft("",result.title,result.body),mailApp);
                            if(opened)HarnessService.stopLive();else idle("No mail app available.");
                        });
                    }else{
                        if(excerpt==null)rememberExchange(scope,request,result.body,"");
                        present(new LiveReply("DeepSeek","Answer",result.body,-1));
                    }
                });
            }catch(Exception e){
                ui.post(()->{if(cardHost.current())idle(e instanceof org.json.JSONException
                    ?"I couldn’t verify that plan.":ProviderErrors.message(e));});
            }
        });
    }
    void follow(String raw,ScreenGoal task,String pkg){
        int token=reset();
        pending.clear();forgetQuestion();endTalk();stopVoice();defocus();fieldText("");
        goal=raw;
        Journey journey=new Journey(token,task,pkg);
        if(task.objective!=null)new Guide(journey).start();else journey.start();
    }
    private final class Journey {
        final int token;
        final ScreenGoal task;
        final PermissionWait permission=new PermissionWait();
        boolean interrupted(String w,boolean initial,Runnable poll,Runnable resume){
            long now=SystemClock.elapsedRealtime();
            PermissionWait.Step state=permission.check(w,app,now,initial && (waitingForAndroid || now<deadline));
            switch(state){
                case NORMAL:return false;
                case WAIT:
                    waitingForAndroid=true;
                    card.setVisibility(View.INVISIBLE);
                    poll.run();
                    break;
                case RESUME:
                    waitingForAndroid=false;
                    deadline=now+5200;
                    layout();
                    resume.run();
                    break;
                case STOP:
                    if(LiveRules.systemPrompt(w) || w.isEmpty())HarnessService.stopLive();
                    else idle("The app changed. Task stopped.");
                    break;
            }
            return true;
        }
        final String app;
        int step,stable,oldHash,lastHash,choiceHash,choice=-1;
        long deadline;
        boolean pressed,entered;
        SwitchStep switchStep;
        StepModel policy;
        ScreenGoal continuation;
        String previous="";
        Grounder ranker;
        boolean modelLoaded;
        ScreenVector encode(String w,AccessibleScreen screen,int at){
            ScreenVector v=new ScreenVector(w,screen,task,at);
            if(task.query!=null && !task.query.isEmpty()){
                if(!modelLoaded){
                    modelLoaded=true;
                    try{ranker=new Grounder(service.getAssets().open("ground.bin"));}
                    catch(java.io.IOException unavailable){ranker=null;}
                }
                v.rank(screen,task,ranker,previous);
            }
            return v;
        }
        int depth;
        String phase="";
        final FlowProgress flow;
        boolean verifyOnly;
        Journey(int token,ScreenGoal task,String app){
            this.token=token;this.task=task;this.app=app;
            flow=task.setting!=null && task.next!=null && task.next.launchOnly && task.verifiedPrefix.isEmpty()
                ?new FlowProgress(task.setting,task.next.app):null;
        }
        void flowResult(String reason){
            if(!current())return;
            if(locked() || HarnessService.current()!=service){flow.cancel();idle("");return;}
            boolean canResume=flow.pause();
            deadline=SystemClock.elapsedRealtime()+30000;
            render("Task progress",flow.remaining(),flow.summary()+(reason.isEmpty()?"":"\n"+reason),
                Collections.singletonList(canResume?"Resume":"Done"),i->{
                    if(!canResume || !flow.resume(!locked(),HarnessService.current()==service)){idle("");return;}
                    // A new token invalidates every pending callback on this card.
                    int fresh=reset();
                    Journey check=new Journey(fresh,task,app);
                    check.verifyOnly=true;
                    try{
                        if(!app.equals(Offline.resolve(service,task)))throw new IllegalStateException();
                        service.startActivity(Offline.settingsIntent(task.setting));
                        check.start();
                    }catch(RuntimeException e){idle("Couldn’t recheck Settings. Nothing changed.");}
                });
            ui.postDelayed(new Runnable(){
                public void run(){
                    if(!current())return;
                    if(locked() || HarnessService.current()!=service || SystemClock.elapsedRealtime()>=deadline){
                        flow.cancel();idle("");return;
                    }
                    ui.postDelayed(this,300);
                }
            },300);
        }
        boolean current(){return rules.current(token) && HarnessService.live==LivePanel.this;}
        void start(){
            try{policy=new StepModel(service.getAssets().open("steps.bin"));}
            catch(java.io.FileNotFoundException absent){policy=new StepModel();}
            catch(java.io.IOException invalid){idle("The screen model is unavailable.");return;}
            if(task.setting!=null)switchStep=new SwitchStep(task.setting);
            if(verifyOnly && flow!=null)flow.observedSetting(false);
            deadline=SystemClock.elapsedRealtime()+5500;
            progress();
            later(120);
        }
        void render(String tag,String title,String sub,List<String> buttons,FlowCard.Choice action){
            render(tag,title,sub,buttons,null,action);
        }
        void render(String tag,String title,String sub,List<String> buttons,List<String> details,FlowCard.Choice action){
            if(!current())return;
            clearReply();compact=false;message.setVisibility(View.GONE);status("");
            row.removeAllViews();
            replyView=new FlowCard(service,style,tag,title,sub,buttons,details,()->{
                if(current())idle("");
            },index->{
                if(current() && SystemClock.elapsedRealtime()<deadline)action.select(index);
                else if(current())idle("This choice expired.");
            });
            card.addView(replyView,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
            layout();replyView.setAlpha(.25f);replyView.setTranslationY(dp(8));
            replyView.animate().alpha(1).translationY(0).setDuration(160).start();
            replyView.announceForAccessibility(title);
        }
        void offer(boolean spoken,Decision choice,String tag,String title,String body,String button,Runnable approved){
            render(tag,title,body,Collections.singletonList(button),i->{
                if(turn!=null){turn=null;stopCue();stopVoice();}
                approved.run();
            });
            if(!current() || !(replyView instanceof FlowCard))return;
            FlowCard visible=(FlowCard)replyView;
            if(spoken){
                DecisionTurn prompt=new DecisionTurn(this,choice,visible,approved);
                turn=prompt;
                ui.postDelayed(prompt::prompt,250);
            }
            ui.postDelayed(()->{
                if(current() && replyView==visible && SystemClock.elapsedRealtime()>=deadline)idle("");
            },Math.max(0,deadline-SystemClock.elapsedRealtime())+50);
        }
        void askMarked(String w,List<Node> rows,FlowCard.Choice action){
            clearReply();compact=false;message.setVisibility(View.GONE);status("");row.removeAllViews();
            MarkedChoices panel=new MarkedChoices(service,style,task.app,rows,i->{
                if(!current() || marked==null || dictating)return;
                if(SystemClock.elapsedRealtime()>=deadline || !w.equals(window())){idle("The screen changed.");return;}
                clearReply();
                action.select(i);
            },LivePanel.this::listenForNumber,()->{if(current())idle("");});
            marked=panel;replyView=panel;
            card.addView(panel,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
            layout();
            panel.postDelayed(()->{
                if(marked!=panel || !current() || !w.equals(window()))return;
                int[] xy=new int[2];card.getLocationOnScreen(xy);
                marker.number(rows,style,panel.choose,new Rect(xy[0],xy[1],xy[0]+card.getWidth(),xy[1]+card.getHeight()));
            },180);
            if(task.spoken)ui.postDelayed(()->{if(current())askAloud(panel,w);},310);
            else panel.announceForAccessibility("Which one? "+rows.size()+" options");
            ui.postDelayed(new Runnable(){
                public void run(){
                    if(!current() || marked!=panel)return;
                    if(SystemClock.elapsedRealtime()>=deadline){idle("");return;}
                    if(dictating){ui.postDelayed(this,400);return;}
                    if(!w.equals(window())){idle("");return;}
                    READS.execute(()->{
                        AccessibleScreen tree=new AccessibleScreen(w);
                        AccessibilityNodeInfo root=service.getRootInActiveWindow();
                        boolean unchanged=false;
                        try{
                            if(root!=null && w.equals(root.getPackageName()+" / "+root.getWindowId())){
                                tree.read(root,0);
                                unchanged=tree.complete();
                                for(Node r:rows){
                                    boolean found=false;
                                    for(Node b:tree.buttons)if(b.label.equals(r.label) && b.role.equals(r.role) &&
                                        b.x1==r.x1 && b.y1==r.y1 && b.x2==r.x2 && b.y2==r.y2 &&
                                        b.inResults==r.inResults && b.detail.equals(r.detail)){found=true;break;}
                                    if(!found)unchanged=false;
                                }
                            }
                        }catch(RuntimeException stale){unchanged=false;}
                        finally{if(root!=null)root.recycle();}
                        boolean valid=unchanged;
                        ui.post(()->{
                            if(!current() || marked!=panel)return;
                            if(!valid && !dictating){idle("The choices moved. Ask again.");return;}
                            ui.postDelayed(this,400);
                        });
                    });
                }
            },500);
        }
        void progress(){
            String title=(pressed?"Checking ":"Finding ")+task.labels[step];
            if(task.next!=null)title+=" → "+(task.next.launchOnly?task.next.app:task.next.setting.label);
            if(task.draft() && step>0)title="Entering "+ScreenGoal.display(task.digits(task.labels.length-1));
            if(phase.equals(title))return;
            phase=title;
            if(!task.verifiedPrefix.isEmpty())title=task.verifiedPrefix+" · "+title;
            render(switchStep!=null?"Settings":task.app+"   ·   "+(step+1)+" of "+task.labels.length,title,goal,Collections.emptyList(),i->{});
        }
        void later(int ms){ui.postDelayed(()->{if(current())observe();},ms);}
        void finish(boolean ok,String reason){
            if(!current())return;
            if(flow!=null && !ok){
                if(switchStep.attempted)flow.observedSetting(false);
                flowResult(reason);return;
            }
            boolean watch=!task.stopwatch.isEmpty();
            String title=ok?(watch?"Stopwatch "+task.stopwatch.toLowerCase(Locale.US):task.labels[step]+" opened"):"Task paused";
            if(ok && task.draft())title=ScreenGoal.display(task.digits(step));
            if(!task.verifiedPrefix.isEmpty())reason=task.verifiedPrefix+". "+reason;
            String button=ok?(task.draft()?"Done":watch?(task.stopwatch.equals("Running")?"Pause stopwatch":"Resume stopwatch"):"Show controls"):"Check again";
            deadline=SystemClock.elapsedRealtime()+30000;
            render(task.app+(ok?"   ·   Verified":"   ·   Step "+(step+1)),title,reason,Collections.singletonList(button),i->{
                if(!window().startsWith(app+" / ")){idle("Return to "+task.app+" first.");return;}
                if(!ok){
                    deadline=SystemClock.elapsedRealtime()+3000;stable=0;phase="";progress();later(50);
                }else if(task.draft())idle("");
                else if(watch)follow(button,ScreenGoal.parse(button),app);
                else {
                    ScreenGoal list=new ScreenGoal(task.app,"","Options");
                    list.query="";
                    follow("Show options",list,app);
                }
            });
            ui.postDelayed(()->{if(current() && SystemClock.elapsedRealtime()>=deadline)idle("");},30050);
        }
        void observe(){
            String w=window();
            if(switchStep!=null && !locked() && w.isEmpty() && SystemClock.elapsedRealtime()<deadline){
                later(130);return;
            }
            if(interrupted(w,!pressed && step==0 && depth==0 && !entered,()->later(180),()->{
                stable=0;oldHash=0;lastHash=0;later(170);
            }))return;
            if(!w.startsWith(app+" / ") || LiveRules.systemPrompt(w)){
                boolean expired=SystemClock.elapsedRealtime()>=deadline;
                if(policy.predict(false,false,0,false,pressed,expired,false,!entered).equals("observe")
                    && !entered && !expired && !LiveRules.systemPrompt(w)){later(100);return;}
                if(switchStep!=null && !w.isEmpty() && !LiveRules.systemPrompt(w) && entered){
                    if(flow!=null){finish(false,"App changed.");return;}
                    idle((task.verifiedPrefix.isEmpty()?"":task.verifiedPrefix+". ")+task.setting.label+" unfinished. App changed.");return;
                }
                if(switchStep!=null && w.isEmpty()){
                    finish(false,"Android didn’t expose a Settings screen. "+task.setting.label+" unverified.");return;
                }
                finish(false,"Return to "+task.app+" to continue.");return;
            }
            if(switchStep!=null)deadline=SwitchGoal.arrivalDeadline(SystemClock.elapsedRealtime(),deadline,entered);
            entered=true;
            int at=step;
            READS.execute(()->{
                AccessibleScreen screen=new AccessibleScreen(w);
                AccessibilityNodeInfo root=switchStep==null?service.getRootInActiveWindow():ScreenCapture.rootFor(service,w);
                try{
                    if(root!=null && w.equals(root.getPackageName()+" / "+root.getWindowId()))screen.read(root,0);
                }catch(RuntimeException stale){screen=new AccessibleScreen(w);}
                finally{if(root!=null)root.recycle();}
                ScreenVector v=encode(w,screen,at);
                boolean heading=false;
                for(String line:screen.lines)if(task.matches(at,line)){heading=true;break;}
                boolean found=heading;
                ui.post(()->{if(current() && step==at)decide(v,found);});
            });
        }
        void browse(ScreenVector v){
            boolean settings=!v.suggestions && app.equals("com.android.settings");
            List<String> titles=new ArrayList<>(),notes=new ArrayList<>();
            for(Node row:v.rows){
                titles.add(row.label);notes.add(row.detail);
                if(titles.size()==10)break;
            }
            deadline=SystemClock.elapsedRealtime()+30000;
            render(task.app+"   ·   "+(v.suggestions?"Suggested":titles.size()==1?"1 match":titles.size()+" options"),task.query.isEmpty()?"Explore this screen":task.query,
                v.suggestions?"Closest matches. Tap to highlight.":settings?"Choose a page to open.":"Choose a control to highlight.",titles,notes,index->{
                    Node pick=v.rows.get(index);
                    if(!v.window.equals(window())){idle("The screen changed. Ask again.");return;}
                    // Resolve the same node from a fresh tree. Never parse screen text as a command.
                    deadline=SystemClock.elapsedRealtime()+3500;
                    render(task.app,"Checking "+pick.label,"Checking the current screen.",Collections.emptyList(),i->{});
                    READS.execute(()->{
                        AccessibilityNodeInfo root=service.getRootInActiveWindow();
                        if(root==null){ui.post(()->{if(current())idle("The screen closed.");});return;}
                        boolean found=false;
                        try{
                            if(v.window.equals(root.getPackageName()+" / "+root.getWindowId())){
                                AccessibleScreen now=new AccessibleScreen(v.window);
                                now.read(root,0);
                                ScreenVector fresh=encode(v.window,now,step);
                                found=v.suggestions==fresh.suggestions && v.rows.size()==fresh.rows.size();
                                for(int n=0;found && n<v.rows.size();n++){
                                    Node a=v.rows.get(n),b=fresh.rows.get(n);
                                    found=a.label.equals(b.label) && a.detail.equals(b.detail) &&
                                        a.role.equals(b.role) && a.selected==b.selected &&
                                        a.x1==b.x1 && a.y1==b.y1 && a.x2==b.x2 && a.y2==b.y2;
                                }
                            }
                        }catch(RuntimeException ignored){}finally{root.recycle();}
                        boolean matched=found;
                        ui.post(()->selectRow(v,pick,settings,matched));
                    });
                });
            ui.postDelayed(()->{if(current() && SystemClock.elapsedRealtime()>=deadline)idle("");},30050);
        }
        void selectRow(ScreenVector v,Node pick,boolean settings,boolean found){
            if(!current())return;
            if(SystemClock.elapsedRealtime()>=deadline){idle("This choice expired.");return;}
            if(!found || !v.window.equals(window())){idle("The choices moved. Ask again.");return;}
            if(!settings){idle("");pointAt(pick);return;}
            boolean clicked=false;
            try{clicked=clickInWindow(v.window,pick);}catch(RuntimeException ignored){}
            if(!clicked){idle("This row changed. Ask again.");return;}
            ScreenGoal destination=new ScreenGoal(task.app,"",pick.label);
            Journey verify=new Journey(reset(),destination,app);
            verify.pressed=true;verify.oldHash=v.fingerprint;
            verify.entered=true;
            if(!task.query.isEmpty() && depth<3 && RowQuery.score(task.query,pick.label,"")==0){
                verify.continuation=task;
                verify.depth=depth+1;
            }
            verify.start();
        }
        void continueAfterSwitch(String origin,String done){
            ScreenGoal next=task.next;
            String pkg=task.resolvedNext;
            String fresh=window();
            if(locked() || pkg==null || !SwitchGoal.canContinue(app,fresh) ||
                    (next.setting==null && !origin.equals(fresh))){
                if(flow!=null)flowResult("Screen changed.");
                else idle(done+". Stopped because the screen changed.");
                return;
            }
            next.verifiedPrefix=done;
            try{
                if(next.setting!=null){
                    service.startActivity(Offline.settingsIntent(next.setting));
                    follow(goal,next,pkg);
                    return;
                }
                if(!next.launchOnly || !apply("open "+next.app,pkg,null))throw new IllegalStateException();
                if(flow!=null)flow.launched();
            }catch(RuntimeException unavailable){
                if(flow!=null){flowResult("App unavailable.");return;}
                idle(done+". Couldn’t open "+(next.setting==null?next.app:next.setting.label+" settings")+".");return;
            }
            deadline=SystemClock.elapsedRealtime()+5000;
            render("Verified",done,"Opening "+next.app,Collections.emptyList(),i->{});
            new LaunchWatch(service,pkg,origin,result->{
                if(!current())return;
                String note=LaunchState.message(result,next.app);
                if(flow!=null){
                    if(result==LaunchState.Result.READY)flow.observedApp();
                    flowResult(note);
                }else idle(done+". "+note);
            });
        }
        void switchAction(ScreenVector v,long now,boolean expired){
            SwitchGoal goalState=task.setting;
            String action=switchStep.evaluate(policy,v,expired);
            if(action.equals("observe")){later(135);return;}
            if(action.equals("verified")){
                boolean changed=switchStep.attempted;
                String label=goalState.label+" is "+goalState.state();
                if(!task.verifiedPrefix.isEmpty())label=task.verifiedPrefix+" · "+label;
                if(flow!=null)flow.observedSetting(true);
                if(task.next!=null){continueAfterSwitch(v.window,label);return;}
                String note=changed?"Checked in Android Settings.":"Already set. Nothing changed.";
                deadline=now+30000;
                render("Settings   ·   Verified",label,note,Collections.singletonList(changed?goalState.reverse():"Done"),i->{
                    if(!changed){idle("");return;}
                    if(!v.window.equals(window())){idle("The screen changed.");return;}
                    String request=goalState.reverse();
                    follow(request,ScreenGoal.parse(request),app);
                });
                ui.postDelayed(()->{if(current())idle("");},30050);
                return;
            }
            if(action.equals("press") && v.window.equals(window())){
                if(verifyOnly && switchStep.candidate.switchControl){
                    flowResult("The setting changed. Nothing was toggled.");return;
                }
                AccessibleScreen live=new AccessibleScreen(v.window);
                try{clickInWindow(v.window,switchStep.candidate,live);}catch(RuntimeException ignored){}
                if(!live.attemptedClick()){
                    if(switchStep.stale(v.window) && v.window.equals(window())){later(150);return;}
                    finish(false,"The control changed. Check the screen again.");return;
                }
                // A rejected or interrupted binder call can still take effect.
                // Record the attempt and require observable evidence before finishing.
                switchStep.record();
                pressed=switchStep.attempted;
                deadline=SystemClock.elapsedRealtime()+(pressed?goalState.verifyMillis():5500);
                progress();later(300);return;
            }
            finish(false,switchStep.attempted?"I couldn’t verify "+goalState.label+". I won’t tap it again.":
                "I couldn’t identify one "+goalState.label+" switch.");
        }
        void decide(ScreenVector v,boolean heading){
            long now=SystemClock.elapsedRealtime();
            boolean expired=now>=deadline;
            if(!v.window.equals(window())){
                if(expired)finish(false,"The screen changed.");else later(110);
                return;
            }
            if(switchStep!=null){switchAction(v,now,expired);return;}
            stable=v.fingerprint==lastHash?stable+1:1;lastHash=v.fingerprint;
            boolean ready=stable>=2 && !v.controls.isEmpty();
            if(task.query!=null){
                if(ready && stable>=4 && !v.rows.isEmpty()){browse(v);return;}
                if(expired || ready && stable>=5){
                    finish(false,"No matching rows are visible. Scroll and check again.");return;
                }
                later(120);return;
            }
            boolean more=step+1<task.labels.length;
            boolean watch=!task.stopwatch.isEmpty();
            boolean changed=pressed && oldHash!=v.fingerprint;
            boolean reached=v.selected(task,step);
            if(task.draft()){
                if(step==0)reached=v.keypad();
                else{
                    boolean keypad=v.keypad();
                    reached=keypad && pressed && v.timer.equals(ScreenGoal.display(task.digits(step)));
                    if(!pressed && (!keypad || !v.timer.equals(ScreenGoal.display(task.digits(step-1)))))ready=false;
                }
            }else if(watch){
                if(step==0)reached=reached || v.watch();
                else reached=task.stopwatch.equals("Running")?v.labels.contains("lap") && v.labels.contains("pause"):
                    v.labels.contains("start") && (v.active.contains("stopwatch")||v.labels.contains("reset"));
            }else if(changed){
                if(heading && v.matches.isEmpty())reached=true;
                if(more)for(String name:v.labels)if(task.matches(step+1,name))reached=true;
            }
            if(choice>=0 && choiceHash!=v.fingerprint){choice=-1;finish(false,"The choices moved. Check the screen again.");return;}
            String op=policy.predict(true,ready,choice>=0?1:v.matches.size(),reached,pressed,expired,more,!pressed);
            if(op.equals("observe") && !expired){later(120);return;}
            if(ready && reached && op.equals("advance") && more){
                step++;pressed=false;choice=-1;stable=0;deadline=now+3600;progress();later(90);return;
            }
            if(ready && reached && op.equals("verified") && !more){
                if(continuation!=null){
                    Journey next=new Journey(reset(),continuation,app);
                    next.depth=depth;next.entered=true;next.previous=task.labels[step];
                    next.start();return;
                }
                finish(true,task.draft()?"Timer entered. Tap Start in Clock to begin.":watch?
                    (task.stopwatch.equals("Running")?"Pause it here or keep using your phone.":"Resume whenever you’re ready."):
                    "Explore the controls on this screen.");return;
            }
            if(ready && !reached && !pressed && op.equals("choose") && v.matches.size()>1 && v.matches.size()<=5){
                deadline=now+30000;
                askMarked(v.window,v.matches,i->{
                    choiceHash=v.fingerprint;choice=i;deadline=SystemClock.elapsedRealtime()+1800;
                    phase="";progress();later(10);
                });
                return;
            }
            if(ready && !reached && !pressed && !expired && op.equals("press") &&
                    (v.matches.size()==1 || choice>=0 && choice<v.matches.size())){
                Node target=v.matches.get(Math.max(0,choice));choice=-1;
                if(!v.window.equals(window()) || LiveRules.manual(target.label)){finish(false,"The target changed.");return;}
                boolean clicked=false;
                try{clicked=clickInWindow(v.window,target);}catch(RuntimeException ignored){}
                if(!clicked){finish(false,"That control isn’t available.");return;}
                pressed=true;oldHash=v.fingerprint;deadline=now+3600;stable=0;progress();later(230);return;
            }
            finish(false,pressed?"I couldn’t verify the change. I won’t tap twice.":"I couldn’t find "+task.labels[step]+" here.");
        }
    }
    /** One user objective, retained across choices. Every move is bound to a fresh observation. */
    private final class Guide {
        final Journey host;
        final GoalPolicy.History history=new GoalPolicy.History();
        final String objective;
        GoalPolicy policy;
        GuideScreen before;
        final Set<String> visited=new HashSet<>();
        final Set<String> seenScreens=new HashSet<>();
        boolean auto,finalTap;
        String focusPending;
        boolean openedSearch,enteredQuery;
        String handoffWindow;
        boolean handoffOffered;
        void offerHandoff(String w){
            int id=++sequence;
            handoffOffered=true;
            String pkg=w.split(" / ",2)[0];
            host.deadline=SystemClock.elapsedRealtime()+25000;
            host.render(host.task.app,"Continue search?",
                "The search box belongs to "+pkg+".",Collections.singletonList("Enter “"+host.task.searchText+"”"),
                i->{
                    if(sequence!=id || !w.equals(window())){idle("The search window changed.");return;}
                    handoffWindow=w;prior="";
                    host.deadline=SystemClock.elapsedRealtime()+3500;
                    host.render(host.task.app,"Checking search box",objective,Collections.emptyList(),j->{});
                    schedule(100);
                });
            ui.postDelayed(()->{if(host.current() && sequence==id)idle("");},25050);
        }
        Set<String> priorLines,priorResults;
        String resultsWindow,openedLabel,candidateKey;
        long candidateAt;
        void openRow(GuideScreen screen,Node row){
            int id=++sequence;
            READS.execute(()->{
                GuideScreen fresh=read(screen.window);
                ui.post(()->{
                    if(!host.current() || id!=sequence)return;
                    if(fresh==null || !screen.window.equals(window()) || !screen.identity.equals(fresh.identity)
                            || !fresh.tree.complete() || SystemClock.elapsedRealtime()>=host.deadline){
                        idle("Results changed. Choose again in the app.");return;
                    }
                    boolean opened=false;
                    try{opened=clickInWindow(screen.window,row);}catch(RuntimeException moved){}
                    if(!opened){idle("That result moved. I stopped.");return;}
                    openedLabel=row.label;
                    host.deadline=SystemClock.elapsedRealtime()+3500;
                    prior="";schedule(240);
                });
            });
        }
        String lastEvidence;
        void answerResult(GuideScreen screen,boolean expired){
            ScreenAnswer question=host.task.question;
            ScreenAnswer.Answer answer=question.extract(screen.tree.evidence,openedLabel);
            if(answer==null || !answer.evidence.equals(lastEvidence)){
                lastEvidence=answer==null?null:answer.evidence;
                if(!expired){schedule(260);return;}
                idle("I couldn’t verify a single "+question.topic.toLowerCase(Locale.ROOT)+" in the visible text.");
                return;
            }
            if(!screen.window.equals(window())){idle("");return;}
            present(new LiveReply(host.task.app+" · "+question.topic,answer.value,answer.evidence,-1));
            int active=idForPoint;
            Runnable clearOnChange=new Runnable(){
                public void run(){
                    if(active!=idForPoint || HarnessService.live!=LivePanel.this)return;
                    if(!screen.window.equals(window())){idle("");return;}
                    ui.postDelayed(this,350);
                }
            };
            ui.postDelayed(clearOnChange,350);
        }
        void searchResult(GuideScreen screen,boolean expired){
            if(openedLabel!=null){
                if(screen.opened(openedLabel)){
                    if(host.task.plannerSession!=null){
                        if(!Hybrid.visualAllowed(service)){idle("Screen sharing is off. Nothing shared.");return;}
                        String excerpt=Hybrid.excerpt(screen.tree.evidence,openedLabel,host.task.app);
                        if(excerpt.isEmpty() || !excerpt.equals(lastEvidence)){
                            lastEvidence=excerpt;
                            if(!expired){schedule(260);return;}
                            idle("No stable text to share.");return;
                        }
                        if(!screen.window.equals(window())){idle("");return;}
                        host.deadline=SystemClock.elapsedRealtime()+60000;
                        host.offer(host.task.spoken,Decision.SHARE,host.task.app+"  ·  DeepSeek","Use this text?",excerpt,
                            "Share with DeepSeek",()->{
                                if(!screen.window.equals(window())){idle("Screen changed.");return;}
                                int check=++sequence;
                                host.render(host.task.app,"Checking the message",excerpt,Collections.emptyList(),j->{});
                                READS.execute(()->{
                                    GuideScreen fresh=read(screen.window);
                                    boolean same=fresh!=null && fresh.tree.complete() && fresh.opened(openedLabel)
                                        && excerpt.equals(Hybrid.excerpt(fresh.tree.evidence,openedLabel,host.task.app));
                                    ui.post(()->{
                                        if(!host.current() || sequence!=check)return;
                                        if(!same || SystemClock.elapsedRealtime()>=host.deadline || !screen.window.equals(window())){
                                            idle("The message changed. Nothing shared.");return;
                                        }
                                        String source=screen.window.startsWith(host.app+" / ")?host.app:null;
                                        cloudCall(goal,host.task.plannerSession,excerpt,host.task.spoken,source);
                                    });
                                });
                            });
                    }else if(host.task.question!=null)answerResult(screen,expired);
                    else idle("");
                    return;
                }
                if(expired){idle("I couldn’t verify the opened item.");return;}
                schedule(230);return;
            }
            if(!screen.window.equals(resultsWindow)){idle("The search screen changed.");return;}
            if(expired){idle("Choose a result in the app.");return;}
            List<Node> rows=screen.results(host.task.searchText,screen.tree.resultLists==1?priorResults:priorLines);
            if(rows.isEmpty()){candidateKey=null;schedule(235);return;}
            // Allow asynchronous results to settle before deciding uniqueness.
            if(!screen.identity.equals(candidateKey)){
                candidateKey=screen.identity;candidateAt=SystemClock.elapsedRealtime();schedule(450);return;
            }
            if(SystemClock.elapsedRealtime()-candidateAt<420){schedule(100);return;}
            if(rows.size()==1){openRow(screen,rows.get(0));return;}
            if(rows.size()>5){idle("Several matches. Narrow your search in the app.");return;}
            host.deadline=SystemClock.elapsedRealtime()+30000;
            int id=++sequence;
            host.askMarked(screen.window,rows,i->{
                if(id==sequence)openRow(screen,rows.get(i));
            });
            ui.postDelayed(()->{if(host.current() && sequence==id)idle("");},30050);
        }
        int searchRetries;
        void search(GuideScreen screen,boolean expired){
            String query=host.task.searchText;
            if(enteredQuery){
                if(host.task.openResult){searchResult(screen,expired);return;}
                String q=ScreenGoal.clean(query);
                for(String line:screen.tree.lines){
                    String label=ScreenGoal.clean(line);
                    if(priorLines.contains(line) || label.equals(q) || label.startsWith("search ") ||
                            label.matches(".*\\b(no|zero|nothing|results|suggestions|searching)\\b.*"))continue;
                    if((" "+label+" ").contains(" "+q+" ")){idle("");return;}
                }
                if(!expired){schedule(250);return;}
                idle("Query entered. I couldn’t verify a match.");return;
            }
            if(expired){idle("I couldn’t find a clear search field.");return;}
            if(screen.tree.fields.size()==1 && "Search".equals(screen.tree.fields.get(0).label)){
                Node target=screen.tree.fields.get(0);
                boolean written=false;
                AccessibilityNodeInfo root=service.getRootInActiveWindow();
                try{
                    if(root!=null && screen.window.equals(window()) &&
                        screen.window.equals(root.getPackageName()+" / "+root.getWindowId()))
                        written=new AccessibleScreen(screen.window).search(root,target,query);
                }catch(RuntimeException stale){written=false;}
                finally{if(root!=null)root.recycle();}
                if(!written){
                    if(searchRetries++<2 && screen.window.equals(window())){prior="";schedule(180);return;}
                    idle("I need an empty, editable search box.");return;
                }
                enteredQuery=true;resultsWindow=screen.window;
                priorLines=new HashSet<>(screen.tree.lines);
                // The search surface can overlay an unchanged, still-accessible backing list.
                // Compare list results only against prior rows from that same surface.
                if(host.task.openResult){
                    priorResults=new HashSet<>();
                    for(Node row:screen.tree.buttons)if(row.inResults)priorResults.add(row.label);
                }
                host.deadline=SystemClock.elapsedRealtime()+3500;
                prior="";schedule(230);return;
            }
            if(!openedSearch && !screen.tree.editable && screen.tree.buttons.size()<60){
                Node match=null;
                for(Node b:screen.tree.buttons){
                    String name=ScreenGoal.clean(b.label);
                    if(!name.equals("search") && !name.equals("search "+ScreenGoal.clean(host.task.app)))continue;
                    if(match!=null || !(b.searchBar || GuideScreen.allowed(b))){idle("Choose a search box in the app.");return;}
                    match=b;
                }
                if(match!=null){
                    openedSearch=true;
                    if(!clickInWindow(screen.window,match)){idle("Search moved. Try again.");return;}
                    prior="";host.deadline=SystemClock.elapsedRealtime()+3500;schedule(240);return;
                }
            }
            schedule(250);
        }
        int scrolls;

        String prior="";
        int sequence;
        boolean entered;
        Guide(Journey host){this.host=host;objective=host.task.objective;auto=host.task.navigate;}
        void schedule(int ms){
            int id=++sequence;
            ui.postDelayed(()->{if(host.current() && sequence==id)observe(id);},ms);
        }
        void start(){
            host.deadline=SystemClock.elapsedRealtime()+5200;
            host.render(host.task.app,host.task.searchText!=null?"Finding search":"Looking for a next step",objective,Collections.emptyList(),i->{});
            schedule(180);
        }
        GuideScreen read(String w){
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            try{
                if(root==null || !w.equals(root.getPackageName()+" / "+root.getWindowId()))return null;
                AccessibleScreen tree=new AccessibleScreen(w);
                tree.read(root,0);
                return new GuideScreen(w,tree,!host.task.navigate);
            }catch(RuntimeException stale){return null;}
            finally{if(root!=null)root.recycle();}
        }
        void observe(int id){
            String w=window();
            boolean initial=history.steps==0 && !openedSearch && !enteredQuery && before==null && focusPending==null;
            if(host.interrupted(w,initial,()->schedule(180),()->{
                prior="";seenScreens.clear();schedule(170);
            }))return;
            boolean expected=handoffWindow==null?w.startsWith(host.app+" / "):handoffWindow.equals(w);
            if(!expected || LiveRules.systemPrompt(w)){
                if(openedSearch && !enteredQuery && !handoffOffered && !LiveRules.systemPrompt(w) &&
                   SystemClock.elapsedRealtime()<host.deadline){
                    if(w.isEmpty()){schedule(130);return;}
                    GuideScreen next=read(w);
                    if(next!=null && next.tree.fields.size()==1 && "Search".equals(next.tree.fields.get(0).label)
                            && w.equals(window())){offerHandoff(w);return;}
                    schedule(200);return;
                }
                if(!entered && !LiveRules.systemPrompt(w) && SystemClock.elapsedRealtime()<host.deadline){schedule(130);return;}
                idle("The app changed. Guide paused.");return;
            }
            entered=true;
            READS.execute(()->{
                try{
                    if(policy==null)policy=new GoalPolicy(service.getAssets().open("policy.bin"));
                    GuideScreen screen=read(w);
                    String kind=screen==null?"":screen.compose(policy,objective,history);
                    ui.post(()->{if(host.current() && sequence==id)ready(screen,kind);});
                }catch(Exception e){ui.post(()->{if(host.current() && sequence==id)idle("Guide unavailable.");});}
            });
        }
        void ready(GuideScreen screen,String kind){
            boolean expired=SystemClock.elapsedRealtime()>=host.deadline;
            if(screen==null || !screen.window.equals(window()) || !screen.identity.equals(prior)){
                prior=screen==null?"":screen.identity;
                if(expired)idle("The screen hasn’t settled. Try again.");else schedule(155);
                return;
            }
            if(host.task.searchText!=null){search(screen,expired);return;}
            if(focusPending!=null){
                for(Node field:screen.tree.fields)if(field.selected && field.label.equals(focusPending)){
                    idle("");return;
                }
                if(!expired){schedule(180);return;}
                idle("I couldn’t verify the cursor. Tap the field directly.");return;
            }
            if(before!=null && screen.identity.equals(before.identity)){
                if(!expired){schedule(220);return;}
                idle("The screen looks unchanged. I won’t repeat that step.");return;
            }
            String found=screen.destination(objective);
            if(!found.isEmpty()){
                if(auto){idle("");return;}
                host.deadline=SystemClock.elapsedRealtime()+30000;
                host.render(host.task.app+"   ·   Found",found,"You’re on the requested screen.",
                        Collections.singletonList("Done"),i->idle(""));
                ui.postDelayed(()->{if(host.current())idle("");},30050);
                return;
            }
            if(auto && history.steps<6 && !finalTap && !expired && seenScreens.add(screen.identity)){
                GoalPolicy.Decision step=screen.route(objective.substring(5),visited,scrolls);
                if(step!=null){
                    if(step.op==0){
                        String name=ScreenGoal.clean(screen.tree.buttons.get(step.index).label);
                        finalTap=name.replaceFirst(" tab$","").equals(ScreenGoal.clean(objective.substring(5)));
                        visited.add(name);
                        scrolls=0;
                    }else scrolls+=step.op==1?1:-1;
                    choose(screen,step);
                    return;
                }
            }
            auto=false;
            boolean changed=before!=null;
            if(history.steps>=8){idle("Guide paused after eight steps.");return;}
            String tag=host.task.app+"   ·   Step "+(history.steps+1);
            String title=objective.substring(0,1).toUpperCase(Locale.US)+objective.substring(1);
            String note=changed?"Screen changed. Choose the next step.":"Choose a step to take.";
            if(kind.equals("stop") && changed)note="Check whether you’re done. Close to finish.";
            if(kind.equals("input_text") && screen.tree.focused)note="Enter the text in the app, then refresh.";
            if(screen.picks.isEmpty())note="Continue in the app, then refresh.";
            screen.titles.add("Refresh");screen.details.add("");
            host.deadline=SystemClock.elapsedRealtime()+45000;
            int id=++sequence;
            host.render(tag,title,note,screen.titles,screen.details,i->{
                if(id!=sequence)return;
                if(i==screen.picks.size()){
                    before=null;prior="";start();return;
                }
                choose(screen,screen.picks.get(i));
            });
            ui.postDelayed(()->{if(host.current() && sequence==id)idle("");},45050);
        }
        void choose(GuideScreen screen,GoalPolicy.Decision pick){
            int id=++sequence;
            if(!screen.window.equals(window())){idle("The screen changed.");return;}
            String label=pick.op==0?screen.choices.get(pick.index).label:"more options";
            host.render(host.task.app,auto?(pick.op==0?"Opening ":"Looking for ")+label:"Checking this step",objective,Collections.emptyList(),i->{});
            READS.execute(()->{
                GuideScreen fresh=read(screen.window);
                ui.post(()->{
                    if(!host.current() || sequence!=id)return;
                    if(fresh==null || !screen.identity.equals(fresh.identity) || !screen.window.equals(window())){
                        idle("The controls moved. No action taken.");return;
                    }
                    boolean sent=false;
                    String title="";
                    try{
                        if(pick.op==0 && fresh.field(pick.index)){
                            if(auto){idle("Choose a field first.");return;}
                            Node target=fresh.choices.get(pick.index);
                            AccessibilityNodeInfo root=service.getRootInActiveWindow();
                            try{
                                if(root!=null && screen.window.equals(root.getPackageName()+" / "+root.getWindowId()))
                                    sent=new AccessibleScreen(screen.window).focus(root,target);
                            }finally{if(root!=null)root.recycle();}
                            if(sent)focusPending=target.label;
                        }else if(pick.op==0){
                            Node target=fresh.tree.buttons.get(pick.index);
                            if(!GuideScreen.allowed(target)){idle("Use that control directly.");return;}
                            title=target.label;
                            sent=clickInWindow(screen.window,target);
                        }else if(pick.op==1 || pick.op==2){
                            AccessibilityNodeInfo root=service.getRootInActiveWindow();
                            try{
                                if(root!=null && screen.window.equals(root.getPackageName()+" / "+root.getWindowId()))
                                    sent=new AccessibleScreen(screen.window).scroll(root,0,pick.op==1);
                            }finally{if(root!=null)root.recycle();}
                        }
                    }catch(RuntimeException stale){sent=false;}
                    if(!sent){idle("I couldn’t confirm this step. Check the app.");return;}
                    history.add(screen.state,pick.op,title);
                    before=screen;prior="";
                    host.deadline=SystemClock.elapsedRealtime()+3300;
                    schedule(300);
                });
            });
        }
    }
    void event(String text){
        EventPlan plan=EventPlan.parse(text);
        if(plan==null)return;
        int token=reset();
        pending.clear();forgetQuestion();endTalk();stopVoice();defocus();fieldText("");
        new CalendarAlarm(service,new CalendarAlarm.Host(){
            public boolean current(){return rules.current(token) && HarnessService.live==LivePanel.this;}
            public void close(){if(current())idle("");}
            public void display(FlowCard view){
                if(!current())return;
                clearReply();compact=false;message.setVisibility(View.GONE);status("");
                row.removeAllViews();
                replyView=view;
                card.addView(view,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
                layout();
            }
        },plan).start();
    }
    private void translateSelection(String request,boolean spoken){
        int token=reset();
        stopVoice();defocus();fieldText("");pending.clear();
        GoCredential.Binding provider=GoCredential.binding(Hybrid.prefs(service));
        if(provider==null || !Hybrid.visualAllowed(service)){
            idle("Enable screen text to translate a selected message.");return;
        }
        String target=window(), session=UUID.randomUUID().toString();
        goal=request;working("Translating selection");
        GoGateway gateway=new GoGateway(provider);
        pendingGateway=gateway;
        ui.postDelayed(()->{
            if(rules.current(token) && pendingGateway==gateway)idle("Translation timed out.");
        },22000);
        CLOUD.execute(()->{
            try{
                ChatSelection source=ChatSelection.read(service,target,provider,session);
                if(source==null){
                    ui.post(()->{if(rules.current(token))idle("Select one message, then say “Translate this”.");});
                    return;
                }
                if(!rules.current(token) || !source.current(service))throw new IllegalStateException();
                Translation data=gateway.translate(service,session,source.text());
                if(!source.current(service))throw new IllegalStateException();
                ui.post(()->{
                    if(!rules.current(token))return;
                    pendingGateway=null;
                    if(!target.equals(window()) || locked()){idle("Conversation changed.");return;}
                    showTranslation(data,source,spoken);
                });
            }catch(Exception e){
                ui.post(()->{if(rules.current(token))idle("Couldn’t verify the translation. Select the message again.");});
            }
        });
    }
    private void showTranslation(Translation data,ChatSelection source,boolean spoken){
        reset();compact=false;status("");row.removeAllViews();message.setVisibility(View.GONE);
        ChatCard view=new ChatCard(service,style,data,source,new ChatCard.Listener(){
            public void close(){idle("");}
            public void changed(){
                layout();
                if(spoken && handsFree() && !dictating)scheduleFollowUp(500);
            }
            public void use(String draft,boolean insert){
                if(!(replyView instanceof ChatCard) || ((ChatCard)replyView).source!=source)return;
                stopVoice();endTalk();
                try{
                    if(!source.current(service)){idle("Conversation changed. Draft left untouched.");return;}
                    if(insert){
                        idle(source.insert(service,draft)?"Draft inserted · Nothing sent":"Check the message field. Nothing sent.");
                    }else{
                        service.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Translation",draft));
                        idle("Draft copied · Nothing sent");
                    }
                }catch(RuntimeException blocked){idle("Couldn’t verify the message field.");}
            }
        });
        replyView=view;
        card.addView(view,card.indexOfChild(row),new LinearLayout.LayoutParams(-1,-2));
        layout();
        HarnessService.Node mark=new HarnessService.Node();
        mark.x1=source.bubble.left;mark.y1=source.bubble.top;
        mark.x2=source.bubble.right;mark.y2=source.bubble.bottom;
        pointAt(mark);
        ui.postDelayed(()->{if(replyView==view)idle("Translation expired.");},ScreenBinding.TTL_MS);
        view.announceForAccessibility(data.english);
        if(spoken && handsFree())scheduleFollowUp(800);
    }
    private void begin(String text,boolean spoken,long submitted) {
        if(!spoken)endTalk();
        if(replyView instanceof ChatCard){
            if(((ChatCard)replyView).answer(text))return;
            clearReply();
        }
        if(LocalTools.open(service,text)){detailLookup=null;idle("");return;}
        if(localRequest(text,spoken))return;
        String previousPictures=takePictureContext(text);
        if(visualSession.beginUtterance(text,spoken)) return;
        if(Translation.requested(Hybrid.strip(text))){translateSelection(text,spoken);return;}
        if(!previousPictures.isEmpty()){
            AppGoal follow=AppGoal.parse(RecentTurns.pictureReference(text));
            if(follow!=null && follow.image!=null){
                follow.image.expectedDigest=previousPictures;
                pursue(follow,spoken,submitted);return;
            }
        }
        if(BoardActivity.reviewNotes(service,text,null,spoken)){idle("");return;}
        ContactDraft contact=ContactDraft.parse(text);
        if(contact!=null){
            idle("");
            if(!ContactEditor.open(service,contact)){fieldText(text);startEditing();}
            return;
        }
        if(ContactDraft.structuredRequest(text)){
            idle("Check the contact name, phone number and email.");return;
        }
        AppGoal taskGoal=AppGoal.route(text,Hybrid.visualAllowed(service));
        if(taskGoal!=null){pursue(taskGoal,spoken,submitted);return;}
        PhoneCommand playback=PhoneCommand.playback(text);
        if(playback!=null){
            int token=reset();
            endTalk();stopVoice();pending.clear();goal=text;
            if(playback.kind.startsWith("youtube") || YouTubePlayback.foreground()){
                working("Checking YouTube");
                YouTubePlayback.start(playback,result->{if(rules.current(token))idle(result);});
            }else dispatchPhone(playback,token,0);
            return;
        }
        String handled=AssistantActions.handle(service,text,spoken);
        if(handled!=null){
            if(handsFree() && handled.startsWith("Searching · ")){
                AssistantRequest search=AssistantRequest.parse(text);
                if(search!=null && search.kind.equals("web")){
                    expectBrowser(search.query);
                    if(!handoff.isEmpty()){pending.clear();awaitVoiceApp(reset(),0);return;}
                }
            }
            idle(handled);return;
        }
        if(continuingChat(text)){cloud(text,spoken);return;}
        if(visualSession.routeEarly(text,spoken)) return;
        MarkorFlow.cancel();
        if(MarkorFlow.start(service,text))return;
        if(BoardActivity.launch(service,text,spoken))return;
        AppGoal fallback=AppGoal.foreground(text,Hybrid.visualAllowed(service) && Hybrid.allowed(text));
        String originalWindow=fallback==null?"":window();
        if(Hybrid.explicit(text) || (fallback==null && Hybrid.enabled(service) && Hybrid.complex(text))){cloud(text,spoken);return;}
        MailDraft draft=MailDraft.parse(text);
        if(draft!=null && !draft.name.isEmpty()){idle("");DraftActivity.launch(service,text);return;}
        if(draft!=null){
            idle("");
            if(!MailComposer.open(service,draft)){fieldText(text);startEditing();}
            return;
        }
        if(EventPlan.parse(text)!=null){
            idle("");
            EventActivity.launch(service,text);
            return;
        }
        int token=reset();
        pending.clear();
        expectedApp=null;
        goal=text;
        working("Understanding");
        READS.execute(() -> {
            try {
                ScreenGoal task=ScreenGoal.parse(text);
                if(task!=null){
                    task.spoken=spoken;
                    String pkg=Offline.resolve(service,task);
                    ui.post(()->{
                        if(!rules.current(token))return;
                        String w=window();
                        if(pkg==null){idle(task.unavailable());return;}
                        if(w.isEmpty() || LiveRules.systemPrompt(w)){idle("Open "+task.app+" first.");return;}
                        if(task.setting!=null){
                            try{service.startActivity(Offline.settingsIntent(task.setting));}
                            catch(RuntimeException e){idle("Couldn’t open Settings.");return;}
                        }else if(!w.startsWith(pkg+" / ")){
                            try{if(!apply("open "+task.app,pkg,null)){idle("App unavailable.");return;}}
                            catch(RuntimeException e){idle("Couldn’t open "+task.app+".");return;}
                        }
                        follow(text,task,pkg);
                    });
                    return;
                }
                if(!LiveRules.cancelled(text) && text.toLowerCase(Locale.US).startsWith("help me ") && text.length()>8 && text.length()<=150){
                    ui.post(()->{
                        if(!rules.current(token))return;
                        String w=window();
                        if(w.isEmpty() || LiveRules.systemPrompt(w)){idle("Switch to an unlocked app first.");return;}
                        ScreenGoal guide=new ScreenGoal("Guide","","Guide");
                        guide.objective=text.substring(8).trim();
                        if(guide.objective.isEmpty()){idle("");return;}
                        follow(text,guide,w.split(" / ",2)[0]);
                    });
                    return;
                }
                PhoneCommand phone=PhoneCommand.parse(text,Calendar.getInstance());
                boolean audio=phone!=null && phone.kind.matches("mute|unmute|level|volume|up|down|increase|decrease|musicsearch|pause|play|previous|next");
                LiveReply reply=audio?null:LiveReply.infer(service,text);
                if(reply!=null){
                    ui.post(() -> {
                        if(!rules.current(token))return;
                        String target=window();
                        if(target.isEmpty() || LiveRules.systemPrompt(target)){
                            idle("Switch to an unlocked app first.");
                            return;
                        }
                        present(reply);
                    });
                    return;
                }
                if(phone!=null){
                    ui.post(() -> { dispatchPhone(phone,token,0); });
                    return;
                }
                English engine=Offline.english(service);
                List<English.Step> plan=engine.plan(text);
                LiveReply suggestion=plan.isEmpty()?PlanCard.suggest(service,text):null;
                ui.post(() -> {
                    if (!rules.current(token)) return;
                    if(plan.isEmpty() && fallback!=null){
                        if(locked() || !Hybrid.visualAllowed(service) || originalWindow.isEmpty()
                                || LiveRules.systemPrompt(originalWindow) || !originalWindow.equals(window())){
                            idle("Open the app you want me to use and ask again.");return;
                        }
                        pursue(fallback,spoken,submitted);
                        return;
                    }
                    if(plan.isEmpty() && Hybrid.enabled(service) && Hybrid.allowed(text)){cloud(text,spoken);return;}
                    if(suggestion!=null){
                        String target=window();
                        if(target.isEmpty() || LiveRules.systemPrompt(target))idle("Switch to an unlocked app first.");
                        else present(suggestion);
                        return;
                    }
                    if (plan.isEmpty()) {
                        idle(LiveRules.cancelled(text)?"Stopped. No action taken.":"Try “Open Clock”, “Tap Alarm” or “Read this screen”.");
                        return;
                    }
                    model=engine;
                    pending.addAll(plan);
                    advance(token);
                });
            } catch (Exception e) {ui.post(() -> {if(rules.current(token)) idle("English model unavailable.");});}
        });
    }
    private void advance(int token) {
        if(!rules.current(token)) return;
        action=pending.removeFirst();
        pages=0; previousPage=null;
        pointing=action.kind.matches("point|seek")?action.arg:"";
        attempts=0;
        route(token);
    }
    private void route(int token) {
        if (!rules.current(token)) return;
        String target=window();
        if (target.isEmpty() || (expectedApp!=null && !target.startsWith(expectedApp+" / "))) {
            if (++attempts<22) ui.postDelayed(() -> route(token),65);
            else idle("Waiting for the right app. Try again.");
            return;
        }
        if(LiveRules.systemPrompt(target)) {idle("Finish this Android prompt yourself.");return;}
        if (conversation.active() && !sameConversationWindow()) { idle("App changed. Voice paused."); return; }
        context.enter(target,SystemClock.elapsedRealtime());
        switch(action.kind){
            case "recall": completed(context.recall(action.arg)); return;
            case "open": runAction(token,"open "+action.arg,Collections.emptyList(),target);return;
            case "type": runAction(token,"type "+action.arg,Collections.emptyList(),target);return;
            case "nav": runAction(token,action.arg,Collections.emptyList(),target);return;
            default: capture(token,target);
        }
    }
    private String window(){return activeWindow(false);}
    private String activeWindow(boolean includeSelf) {
        if (!includeSelf) return ScreenCapture.activeWindow(service);
        if (service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return "";
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if (root==null) return "";
        try {
            if (root.getPackageName()==null) return "";
            return root.getPackageName()+" / "+root.getWindowId();
        } finally { root.recycle(); }
    }
    private void capture(int token,String target) {
        working("Reading screen");
        ui.postDelayed(() -> { if (rules.current(token)) idle("Screen unavailable. Try again."); },5000);
            READS.execute(() -> {
                AccessibleScreen screen=new AccessibleScreen(target);
                AccessibilityNodeInfo root=service.getRootInActiveWindow();
                try {
                    if (root!=null && target.equals(root.getPackageName()+" / "+root.getWindowId())) screen.read(root,0);
                } catch (RuntimeException stale) {
                    ui.post(() -> { if (rules.current(token)) idle("Screen changed. Try again."); });
                    return;
                } finally { if (root!=null) root.recycle(); }
                ui.post(() -> readReady(token,target,screen));
            });
    }
    private void readReady(int token,String target,AccessibleScreen screen) {
        if (!rules.current(token)) return;
        if (screen.text.length()==0) { idle("No readable labels here."); return; }
        if (!target.equals(window())) { idle("Screen changed. Try again."); return; }
        if (action.kind.equals("list")) {
            java.util.LinkedHashSet<String> labels=new java.util.LinkedHashSet<>();
            for (Node b:screen.buttons) labels.add(b.label);
            String answer=labels.isEmpty()?"No labeled buttons here.":android.text.TextUtils.join(" · ",labels);
            context.answered(goal,answer,SystemClock.elapsedRealtime());
            keepContext();
            if(!conversation.active() && pending.isEmpty() && !labels.isEmpty()){
                List<String> chips=new ArrayList<>();
                for(String name:labels){
                    if(name.length()<=50 && !LiveRules.manual(name) && !LiveRules.cancelled(name)
                            && !name.matches("(?i).*\\b(then|and)\\b.*"))chips.add("Highlight "+name);
                    if(chips.size()==5)break;
                }
                present(new LiveReply("On screen",labels.size()==1?"One control":labels.size()+" controls",
                    answer,-1,chips.toArray(new String[0])));
            } else completed(answer);
            return;
        }
        if(action.kind.equals("selected")){
            for(Node button:screen.buttons){
                for(String line:screen.lines) {
                    String name=java.util.regex.Pattern.quote(button.label);
                    if(line.matches("(?i)(?:"+name+" (?:is )?(?:selected|chosen|checked)|(?:selected|chosen|checked)[: ]+"
                        +name+")[.!]?")) screen.selected.add(button.label);
                }
            }
            String answer=screen.selected.isEmpty()?"I can’t tell which option is selected.":android.text.TextUtils.join(" · ",screen.selected);
            context.answered(goal,answer,SystemClock.elapsedRealtime());
            keepContext();
            completed(answer);return;
        }
        if(action.kind.equals("read")){
            String answer=android.text.TextUtils.join(" · ",screen.lines);
            if(answer.isEmpty()){idle("No readable text here.");return;}
            context.answered(goal,answer,SystemClock.elapsedRealtime());
            keepContext();
            completed(answer);
            return;
        }
        String label=action.arg;
        int match=-1;
        if(LiveRules.referent(label)){
            for(int i=0;i<screen.buttons.size();i++){
                Node b=screen.buttons.get(i);
                if(!context.matches(b.label,b.x1,b.y1,b.x2,b.y2)) continue;
                if(match>=0){idle("Several buttons match.");return;}
                match=i;
            }
            if(match<0){idle("Name the button again. It may have moved.");return;}
            if(label.toLowerCase(Locale.ROOT).contains("other")){
                if(screen.buttons.size()!=2){idle("Which other button?");return;}
                match=1-match;
            }
        } else {
            List<String> names=new ArrayList<>();
            for(Node node:screen.buttons) names.add(node.label);
            match=model.select(label,names,!pointing.isEmpty());
            if(match==-2){idle("Several buttons match. Try a longer label.");return;}
            if(match<0 && action.kind.equals("seek") && pages<5 && !screen.text.toString().equals(previousPage)){
                previousPage=screen.text.toString();
                AccessibilityNodeInfo root=service.getRootInActiveWindow();
                if(root!=null) {
                    try {
                        if(target.equals(root.getPackageName()+" / "+root.getWindowId()) && new AccessibleScreen(target).scrollForward(root,0)){
                            pages++;
                            working("Looking for "+label);
                            int next=reset();
                            ui.postDelayed(() -> {
                                if(!rules.current(next)) return;
                                if(target.equals(window())) capture(next,target);
                                else idle("Screen changed. Search stopped.");
                            },520);
                            return;
                        }
                    } catch(RuntimeException ignored) {
                        // Android may invalidate the target during an accessibility event.
                    } finally {root.recycle();}
                }
            }
            if(match<0){idle("I couldn’t find that button on this screen.");return;}
        }
        Node b=screen.buttons.get(match);
        if(!pointing.isEmpty()){
            focus(b);
            if(pending.isEmpty()) completed("");
            else {
                int next=reset();
                ui.postDelayed(() -> advance(next),400);
            }
            pointAt(b);
        } else runAction(token,"click #"+(match+1),screen.buttons,target);
    }
    private void focus(Node b) {
        context.focus(b.label,b.x1,b.y1,b.x2,b.y2,SystemClock.elapsedRealtime());
        keepContext();
    }
    private void runAction(int token,String a,List<Node> nodes,String target) {
        if (!rules.current(token)) return;
        if (target.isEmpty() || !target.equals(window())) { idle("Screen changed. Ask again."); return; }
        if (!LiveRules.allowed(a,nodes.size())) { idle("No supported action found."); return; }
        Node button=null;
        if (a.startsWith("open ")) {
            working("Finding app");
            READS.execute(() -> {
                try {
                    String app=Offline.resolve(service,a.substring(5));
                    ui.post(() -> {
                        if (!rules.current(token)) return;
                        if (app==null) { idle("No unique match. Use the full app name."); return; }
                        perform(token,a,target,app,null);
                    });
                } catch (RuntimeException e) {
                    ui.post(() -> { if (rules.current(token)) idle("Can’t open this app."); });
                }
            });
            return;
        } else if (a.startsWith("click ")) {
            button=nodes.get(Integer.parseInt(a.substring(7))-1);
            if (button.label.isEmpty() || !button.clickable) { idle("Unlabeled control. Tap it manually."); return; }
            if (LiveRules.manual(button.label)) { idle("Finish this sensitive step yourself."); return; }
        }
        perform(token,a,target,null,button);
    }
    private void perform(int token,String a,String target,String pkg,Node button) {
        if (!rules.current(token)) return;
        int next=reset();
        if (!target.equals(window())) { idle("Screen changed. Ask again."); return; }
        try {
            if (!apply(a,pkg,button)) { idle("Control unavailable. Ask again."); return; }
        } catch (RuntimeException e) { idle("Android blocked this action."); return; }
        if (button!=null) {
            context.enter(target,SystemClock.elapsedRealtime());
            focus(button);
            context.tapped(button.label,SystemClock.elapsedRealtime());
        }
        else context.clear();
        if(pkg!=null && pending.isEmpty()){
            boolean voice=handsFree();
            if(voice)expectVoiceApp(pkg);
            String label=LaunchWatch.label(service,pkg,a.substring(5));
            new LaunchWatch(service,pkg,target,result->{
                if(!rules.current(next) || HarnessService.live!=this)return;
                if(result!=LaunchState.Result.READY){idle(LaunchState.message(result,label));return;}
                if(voice)awaitVoiceApp(next,0);
                else completed(LaunchState.message(result,label));
            });
            return;
        }
        if(pkg!=null && handsFree()){
            expectVoiceApp(pkg);
            awaitVoiceApp(next,0);return;
        }
        if (pkg!=null || a.equals("home") || a.equals("back")) endTalk();
        if(pending.isEmpty()) completed("");
        else {
            expectedApp=pkg!=null?pkg:target.split(" / ",2)[0];
            working("Next step");
            ui.postDelayed(() -> advance(next),pkg!=null?550:a.startsWith("swipe ")?480:350);
        }
        if(button!=null) marker.show(button,false);
    }
    private void expectBrowser(String query){
        ComponentName browser=PhoneActions.googleSearch(query).resolveActivity(service.getPackageManager());
        if(browser!=null && !"android".equals(browser.getPackageName()))expectVoiceApp(browser.getPackageName());
    }
    private void awaitVoiceApp(int token,int attempt){
        if(!rules.current(token))return;
        String target=window();
        if(!handoff.isEmpty() && !target.startsWith(handoff+" / ") && attempt<24 && !locked() && !LiveRules.systemPrompt(target)){
            ui.postDelayed(()->awaitVoiceApp(token,attempt+1),100);return;
        }
        if(!arrive(target)){idle("Voice paused.");return;}
        if(pending.isEmpty())completed("");
        else{expectedApp=ScreenCapture.packageOf(target);advance(token);}
    }
    private boolean clickInWindow(String expected,Node button){
        return clickInWindow(expected,button,new AccessibleScreen(expected));
    }
    private boolean clickInWindow(String expected,Node button,AccessibleScreen screen){
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null)return false;
        try{
            return expected.equals(root.getPackageName()+" / "+root.getWindowId()) &&
                expected.equals(window()) && screen.click(root,button);
        }finally{root.recycle();}
    }
    private boolean apply(String a,String pkg,Node button) {
        if (pkg!=null) {
            Intent i=service.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i==null) return false;
            service.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true;
        }
        if(button!=null)return clickInWindow(window(),button);
        if (a.equals("back")) return HarnessService.globalBack();
        if (a.equals("home")) return HarnessService.globalHome();
        if (a.startsWith("type ")) {
            AccessibilityNodeInfo focus=service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focus==null || !(focus.getPackageName()+" / "+focus.getWindowId()).equals(window()) || !focus.isEditable() || focus.isPassword() || !focus.isVisibleToUser()) return false;
            Bundle b=new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,a.substring(5));
            return focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
        }
        android.util.DisplayMetrics m=service.getResources().getDisplayMetrics();
        int x=m.widthPixels/2,y=m.heightPixels/4;
        return HarnessService.swipe(x,a.endsWith("up")?3*y:y,x,a.endsWith("up")?y:3*y,350);
    }
    private static final class DetailLookup {
        final String window;
        final VisibleValue.Query query;
        final VisibleValue answer;
        final long until;
        DetailLookup(String window,VisibleValue.Query q,VisibleValue answer){
            this.window=window;this.query=q;this.answer=answer;until=SystemClock.elapsedRealtime()+60000;
        }
        boolean valid(String current){
            return DetailText.current(window,current,until,SystemClock.elapsedRealtime());
        }
    }
    private DetailLookup detailLookup;
    private boolean localRequest(String raw,boolean spoken){
        String text=raw.trim();
        DetailLookup prior=detailLookup;
        detailLookup=null;
        if(locked())return false;
        if(text.matches("(?i)^if .*\\b(?:text|message|sms)\\b.*")){
            TimeCondition condition=TimeCondition.parse(text);
            if(condition==null || condition.limit<0){
                idle("Specify one time today with AM or PM, before or after, and the draft wording.");return true;
            }
            String source=window();
            int token=sessionPrepare(spoken);
            sessionWorking("Check the time","Reading today’s result");
            READS.execute(()->{
                RowReader rows=RowReader.read(service,source);
                VisibleValue value=rows==null?null:VisibleValue.find(condition.query,rows.rows);
                ui.post(()->{
                    if(!rules.current(token))return;
                    if(!source.equals(window()) || locked()){idle("Source changed. No draft.");return;}
                    switch(condition.evaluate(value)){
                        case MATCH:reviewValue(new DetailLookup(source,condition.query,value),
                            condition.recipient,condition.body,spoken);break;
                        case NO:completed(value.answer()+". That doesn’t meet your condition. No draft.");break;
                        default:completed("Which time today? Show a single local time with AM or PM.");
                    }
                });
            });
            return true;
        }
        if(text.matches("(?i).*(?:checklist|to.do list).*\\b(?:messages?|conversation|thread|updates?)\\b.*")){
            int token=sessionPrepare(spoken);
            String source=window();
            sessionWorking("Checklist","Reading selected messages");
            READS.execute(()->{
                SelectedMessages picked=SelectedMessages.read(service,source,5);
                ui.post(()->{
                    if(!rules.current(token))return;
                    if(locked() || !source.equals(window()) || picked==null){
                        idle("Select up to five messages in one conversation.");return;
                    }
                    idle("");
                    try{service.startActivity(new Intent(service,ChecklistActivity.class)
                        .putStringArrayListExtra("lines",picked.lines).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
                    catch(RuntimeException blocked){idle("Couldn’t open the checklist review.");}
                });
            });
            return true;
        }
        if(CalendarDraft.requested(text)){
            int token=sessionPrepare(spoken);
            String source=window();
            sessionWorking("Invitation","Reading selected text");
            READS.execute(()->{
                SelectedMessages picked=SelectedMessages.read(service,source,1);
                ui.post(()->{
                    if(!rules.current(token))return;
                    if(locked() || !source.equals(window()) || picked==null ||
                        CalendarDraft.fromMessage(picked.lines.get(0))==null){
                        idle("Select one invitation with a title, then its date and time on the next line.");return;
                    }
                    idle("");
                    try{service.startActivity(new Intent(service,InvitationActivity.class)
                        .putExtra("request",picked.lines.get(0)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
                    catch(RuntimeException blocked){idle("Couldn’t open the invitation review.");}
                });
            });
            return true;
        }
        RowScan scan=RowScan.parse(text);
        if(scan!=null){
            String source=window();
            int token=sessionPrepare(spoken);
            sessionWorking(text,"Collecting visible matches");
            listScan=scan;
            scanList(scan,source,token);
            return true;
        }
        if(RowTotal.requested(text)){
            String source=window();
            int token=sessionPrepare(spoken);
            sessionWorking("Selected items","Checking line prices");
            READS.execute(()->{
                RowReader page=RowReader.read(service,source);
                List<String> prices=new ArrayList<>();
                if(page!=null)for(Node row:page.sources)if(row.selected)prices.add(row.label);
                String total=RowTotal.calculate(text,prices);
                ui.post(()->{
                    if(!rules.current(token))return;
                    if(locked() || page==null || !window().equals(source)){idle("Show a clear selection first.");return;}
                    completed(total);
                });
            });
            return true;
        }
        String deliverable=DeadlinePair.request(text);
        if(deliverable!=null){
            int token=sessionPrepare(spoken);
            String source=window(),pkg=ScreenCapture.packageOf(source);
            sessionWorking("Compare deadlines","Reading one selected update");
            READS.execute(()->{
                SelectedMessages selected=SelectedMessages.read(service,source,1);
                DeadlinePair.Update update=selected==null?null:DeadlinePair.parse(pkg,
                    LaunchWatch.label(service,pkg,pkg),selected.lines.get(0),deliverable);
                ui.post(()->{
                    if(!rules.current(token))return;
                    if(locked() || !source.equals(window())){deadlines.clear();idle("Selection changed.");return;}
                    completed(deadlines.accept(update,SystemClock.elapsedRealtime()));
                    ui.removeCallbacks(expireDeadlines);expireDeadlines.run();
                });
            });
            return true;
        }
        DetailText sms=DetailText.parse(text);
        if(sms!=null){
            if(prior==null || !prior.valid(window()) || !sms.matches(prior.answer)){
                idle("Check one visible value and specify a single recipient first.");return true;
            }
            reviewValue(prior,sms.to,prior.answer.value,spoken);
            return true;
        }
        boolean show=text.matches("(?i)(?:show|mark|highlight|point (?:it )?out)(?: me)? (?:the |that |its )?(?:source|row|result|it)[.!]?");
        VisibleValue.Query query=show && prior!=null?prior.query:VisibleValue.Query.parse(text);
        if(show && prior==null){idle("Ask for the value again to see its source.");return true;}
        if(query==null)return false;
        String source=window();
        int token=sessionPrepare(spoken);
        sessionWorking(text,"Checking the visible result");
        READS.execute(()->{
            RowReader page=RowReader.read(service,source);
            VisibleValue value=page==null?null:VisibleValue.find(query,page.rows);
            ui.post(()->{
                if(!rules.current(token))return;
                if(value==null || locked() || !source.equals(window()) ||
                        show && (!prior.valid(source) || !value.same(prior.answer))){
                    idle("The source changed or isn’t visible. Ask again.");return;
                }
                if(value.index<0){completed(value.answer());return;}
                DetailLookup saved=show?prior:new DetailLookup(source,query,value);
                detailLookup=saved;
                ui.postDelayed(()->{if(detailLookup==saved)detailLookup=null;},60000);
                completed(value.answer()+(show?"":"\nSay “show source” to highlight it."));
                if(show)marker.show(page.sources.get(value.index),true);
            });
        });
        return true;
    }
    private void reviewValue(DetailLookup value,String recipient,String body,boolean spoken){
        int token=sessionPrepare(spoken);
        sessionWorking("Text message","Checking the source");
        READS.execute(()->{
            RowReader page=RowReader.read(service,value.window);
            boolean same=page!=null && VisibleValue.find(value.query,page.rows).same(value.answer);
            ui.post(()->{
                if(!rules.current(token))return;
                if(!same || !value.valid(window()) || locked()){idle("The source changed. Nothing opened.");return;}
                idle("");
                Intent review=new Intent(service,MessageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("channel","sms").putExtra("recipient",recipient).putExtra("body",body)
                    .putExtra("spoken",spoken).putExtra("source",value.answer.answer())
                    .putExtra("origin",value.window).putExtra("until",value.until)
                    .putExtra("field",value.query.field).putExtra("subject",value.query.subject)
                    .putExtra("evidence",value.answer.evidence);
                try{service.startActivity(review);}catch(RuntimeException e){idle("Can’t open message review.");}
            });
        });
    }
    private void scanList(RowScan scan,String source,int token){
        if(!rules.current(token))return;
        READS.execute(()->{
            RowReader page=RowReader.list(service,source);
            boolean more=page!=null && scan.collect(page.rows,page.canScroll());
            boolean moved=more && !page.incomplete() && page.advance(service,source,rules,token);
            ui.post(()->{
                if(!rules.current(token))return;
                if(!source.equals(window()) || locked()){idle("Partial list · Screen changed.");return;}
                if(moved)ui.postDelayed(()->scanList(scan,source,token),600);
                else completed(scan.report(page==null || page.incomplete() || more));
            });
        });
    }
    // The SMS dialog can obscure its source. Wait for it to close, then verify the original window.
    void reviewedSms(Intent review,String number,String body){
        int ticket=sessionPrepare(false);
        sessionWorking("Message review","Rechecking the source");
        ui.postDelayed(()->verifySms(ticket,review,number,body,0),320);
    }
    private void verifySms(int ticket,Intent review,String number,String body,int retry){
        if(!rules.current(ticket) || HarnessService.live!=this)return;
        String source=review.getStringExtra("origin"),active=window();
        if(locked() || HarnessService.current()!=service || SystemClock.elapsedRealtime()>=review.getLongExtra("until",0)){
            idle("Source expired. Nothing opened.");return;
        }
        if(retry<8 && (active.isEmpty() || active.startsWith(service.getPackageName()+" / "))){
            ui.postDelayed(()->verifySms(ticket,review,number,body,retry+1),150);return;
        }
        if(!source.equals(active)){idle("Source changed. Nothing opened.");return;}
        READS.execute(()->{
            RowReader page=RowReader.read(service,source);
            VisibleValue value=page==null?null:VisibleValue.find(new VisibleValue.Query(
                review.getStringExtra("field"),review.getStringExtra("subject")),page.rows);
            ui.post(()->{
                if(!rules.current(ticket) || HarnessService.live!=this)return;
                if(value==null || value.index<0 || !value.evidence.equals(review.getStringExtra("evidence"))
                    || !DetailText.current(source,window(),review.getLongExtra("until",0),SystemClock.elapsedRealtime())
                    || locked() || HarnessService.current()!=service){
                    idle("Source changed. Nothing opened.");return;
                }
                try{
                    service.startActivity(AssistantActions.compose("sms",number,body).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    idle("Review in Messages. Nothing sent.");
                }catch(RuntimeException denied){idle("Couldn’t open Messages.");}
            });
        });
    }
    private final DeadlinePair deadlines=new DeadlinePair();
    private final Runnable expireDeadlines=new Runnable(){
        public void run(){
            if(HarnessService.live!=LivePanel.this || locked()){deadlines.clear();return;}
            if(deadlines.active(SystemClock.elapsedRealtime()))ui.postDelayed(this,500);
        }
    };
}
