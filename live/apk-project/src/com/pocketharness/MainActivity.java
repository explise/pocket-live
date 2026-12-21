package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int BG=0xff101314, MINT=0xffa5efdd, MUTED=0xffb9c5c6;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private LiveStyle style;
    private BoardVoice memoryVoice;
    private final AlarmQuestion alarmQuestion=new AlarmQuestion();
    private void stopMemorySpeech(){
        if(memoryVoice!=null){memoryVoice.close();memoryVoice=null;}
    }
    private TextView response,overlay,ai;
    private FrameLayout answer;
    private void clearAnswer(){
        if(answer==null)return;
        answer.removeAllViews();
        answer.setVisibility(View.GONE);
        response.setVisibility(View.VISIBLE);
    }
    private void showAnswer(LiveReply card){
        clearAnswer();
        response.setText("Edit your request or tap ↑ to run.");
        response.setVisibility(View.GONE);
        answer.setVisibility(View.VISIBLE);
        answer.addView(new ReplyView(this,style,card,draft->{
            if(busy || speech!=null || !active)return;
            input.replace(draft);
            input.requestFocus();
            input.setSelection(draft.length());
            response.setText("Edit the command or tap ↑ to run.");
            input.post(()->getSystemService(InputMethodManager.class).showSoftInput(input,0));
        }));
        answer.announceForAccessibility(card.title+" "+card.body);
    }
    private CommandField input;
    private ImageButton action,clear;
    private Speech speech;
    private boolean busy,active;
    private int generation;
    private int dp(int n){return style.dp(n);}
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=style.label(s,size,color);
        if(bold)t.setTypeface(style.font(true));
        t.setLineSpacing(dp(2),1);
        return t;
    }
    private void suggestion(LinearLayout root,int icon,String name,String example,String draft){
        LinearLayout r=row();
        r.setMinimumHeight(dp(62));
        r.setPadding(dp(12),dp(7),dp(12),dp(7));
        r.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x2245ceb0),style.surface(0xff191e20,18),null));
        ImageView glyph=new ImageView(this);
        glyph.setImageResource(icon);glyph.setColorFilter(MINT);
        r.addView(glyph,dp(26),dp(26));
        LinearLayout labels=new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(14),0,dp(8),0);
        labels.addView(text(name,16,Color.WHITE,true));
        labels.addView(text(example,13,MUTED,false));
        r.addView(labels,flex());
        ImageView arrow=new ImageView(this);
        arrow.setImageResource(R.drawable.ic_send);
        arrow.setRotation(-45);arrow.setColorFilter(MUTED);
        r.addView(arrow,dp(20),dp(20));
        r.setOnClickListener(v -> {
            if(busy)return;
            cancelVoice();
            input.replace(draft);
            input.requestFocus();
            if(draft.startsWith("Set an alarm"))input.setSelection(draft.indexOf('7'),draft.length());
            if(draft.startsWith("Start a"))input.setSelection(8,10);
            response.setText("Edit the command or tap ↑ to run.");
            input.post(() -> getSystemService(InputMethodManager.class).showSoftInput(input,0));
        });
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(7);root.addView(r,lp);
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        style=new LiveStyle(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(10),dp(18),dp(18));
        root.setFocusableInTouchMode(true);
        scroll.addView(root,new FrameLayout.LayoutParams(-1,-2));
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int side=Math.max(dp(18),(r-l-dp(500))/2);
            if(root.getPaddingLeft()!=side)root.setPadding(side,dp(10),side,dp(18));
        });
        LinearLayout bar=row();
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.ic_live);logo.setColorFilter(MINT);
        bar.addView(logo,dp(26),dp(26));
        TextView name=text("Pocket Live",19,Color.WHITE,true);
        name.setPadding(dp(8),0,0,0);bar.addView(name,flex());
        overlay=text("Float over apps",14,MINT,true);
        overlay.setMinHeight(dp(48));overlay.setGravity(Gravity.CENTER);
        overlay.setOnClickListener(v->toggleOverlay());
        bar.addView(overlay);root.addView(bar);
        root.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        root.addView(new LiveWave(this),-1,dp(86));
        TextView title=text("What do you need?",28,Color.WHITE,true);
        title.setLetterSpacing(-.035f);title.setGravity(Gravity.CENTER);
        title.setPadding(0,0,0,dp(20));root.addView(title);
        LinearLayout composer=row();composer.setPadding(dp(9),dp(7),dp(7),dp(7));
        android.graphics.drawable.GradientDrawable shell=style.surface(0xff202728,32);
        shell.setStroke(dp(1),0xff455957);composer.setBackground(shell);
        input=new CommandField(this,style);
        input.setSingleLine();input.setHint("Type or speak");
        input.setImeOptions(EditorInfo.IME_ACTION_GO|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v,id,e)->{
            if(id==EditorInfo.IME_ACTION_GO || (e!=null && e.getKeyCode()==KeyEvent.KEYCODE_ENTER)){
                if(e==null || e.getAction()==KeyEvent.ACTION_DOWN)submit();
                return true;
            }return false;
        });
        composer.addView(input,flex());
        action=style.icon(R.drawable.ic_mic,"Speak",true);
        action.setBackground(style.accent());action.setColorFilter(LiveStyle.INK);
        clear=style.icon(R.drawable.ic_stop_live,"Clear command",false);
        clear.setOnClickListener(v->{input.replace("");response.setText("Type or tap the microphone.");});
        clear.setColorFilter(MUTED);
        composer.addView(clear);
        composer.addView(action);
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){}
            public void onTextChanged(CharSequence s,int a,int b,int c){clearAnswer();refresh();}
        });
        action.setOnClickListener(v->{
            if(speech!=null)speech.finish();
            else if(input.command().isEmpty())listen();
            else submit();
        });
        root.addView(composer);
        response=text("English · Voice processed on this device",13,MUTED,false);
        response.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        response.setGravity(Gravity.CENTER);
        response.setMinHeight(dp(54));response.setPadding(0,dp(6),0,dp(6));root.addView(response);
        answer=new FrameLayout(this);
        answer.setVisibility(View.GONE);
        root.addView(answer,-1,-2);
        root.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        TextView heading=text("Quick commands",15,MINT,true);
        heading.setPadding(dp(4),dp(14),0,dp(12));LinearLayout commands=new LinearLayout(this);
        commands.setGravity(Gravity.CENTER_VERTICAL);
        commands.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        ai=text(Hybrid.label(this),14,MINT,false);
        ai.setPadding(dp(6),dp(14),dp(4),dp(12));
        ai.setOnClickListener(v->Hybrid.settings(this,ai));
        commands.addView(ai);root.addView(commands);
        suggestion(root,R.drawable.ic_alarm,"Set an alarm","Choose a wake-up time","Set an alarm for 7 AM");
        suggestion(root,R.drawable.ic_timer,"Start a timer","Edit the number of minutes","Start a 10 minute timer");
        suggestion(root,R.drawable.ic_place,"Get directions","Enter a destination","Directions to ");
        suggestion(root,R.drawable.ic_search,"Search YouTube","Find a video or song","Search YouTube for ");
        TextView more=text("More commands",15,MINT,true);
        more.setGravity(Gravity.CENTER);more.setMinHeight(dp(48));more.setOnClickListener(v->examples());
        LinearLayout foot=row();
        foot.addView(more,flex());
        android.widget.Switch hands=new android.widget.Switch(this);
        hands.setText("Voice on launch  ");hands.setTextColor(MINT);hands.setTextSize(14);
        hands.setMinimumHeight(dp(48));
        hands.setChecked(Hybrid.prefs(this).getBoolean("voice_launch",false));
        hands.setOnCheckedChangeListener((v,on)->{
            Hybrid.prefs(this).edit().putBoolean("voice_launch",on).apply();
            if(on){
                response.setText("Listens when opened and for numbered choices.");
                if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},51);
            }else cancelVoice();
        });
        foot.addView(hands);root.addView(foot);
        TextView memory=text("Memory  ·  Encrypted on this device",14,MINT,true);
        memory.setMinHeight(dp(48));memory.setGravity(Gravity.CENTER);
        memory.setOnClickListener(v->MemoryActivity.open(this));root.addView(memory);
        TextView privacy=text("Privacy & access",14,MINT,true);
        privacy.setMinHeight(dp(48));privacy.setGravity(Gravity.CENTER);
        privacy.setOnClickListener(v->privacyControls());root.addView(privacy);
        setContentView(scroll);
        if(state==null)armLaunch(getIntent());
        if(state!=null)input.replace(state.getString("draft",""));
        if(getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE))
            Offline.AUDIO.execute(()->{try{Offline.speech(getApplicationContext());}catch(Exception|LinkageError ignored){}});
    }
    private boolean launchPending;
    private void armLaunch(Intent intent){
        launchPending=Intent.ACTION_MAIN.equals(intent.getAction()) &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) && Hybrid.prefs(this).getBoolean("voice_launch",false);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);armLaunch(intent);
        if(hasWindowFocus())startOnLaunch();
    }
    private void startOnLaunch(){
        if(!launchPending)return;
        launchPending=false;
        input.post(()->{
            if(active && hasWindowFocus() && !busy && speech==null && input.command().isEmpty() &&
                !getSystemService(KeyguardManager.class).isKeyguardLocked() &&
                checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)listen();
        });
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus)startOnLaunch();
    }
    private void examples(){
        if(busy)return;
        cancelVoice();
        String[] options={"Open a whiteboard","Start a checklist","Show my checklist","Show my notes","Resume taking notes","Help me find notification history in Settings","Wake me up two hours before my flight","Run the stopwatch","Open Clock then tap Timer","Open Settings then tap Battery","Preview set timers for 5 and 15 minutes","What's my battery level?","Show my alarms","Open Wi-Fi settings","Open Bluetooth settings",
            "Open camera","Open storage","Mute media","Unmute media","What’s my media volume?","Volume up","Set volume to 40 percent","Pause music","Next song",
            "Find coffee near me","Search for the weather","Open Calculator","Open Calendar","Open browser","Open email","Open dial pad","Set a weekday alarm for 8 AM"};
        new AlertDialog.Builder(this).setTitle("Choose a command").setItems(options,(d,i)->{
            cancelVoice();input.replace(options[i]);response.setText("Tap ↑ to run.");
        }).show();
    }
    private void toggleOverlay(){
        if(busy)return;
        cancelVoice();
        if(HarnessService.live!=null){HarnessService.stopLive();overlay.setText("Float over apps");return;}
        if(HarnessService.isEnabled()){openOverlay();return;}
        requestAccess();
    }
    private void openOverlay(){
        HarnessService.startLive();
        if(HarnessService.live==null){response.setText("Wait for Accessibility to connect, then try again.");return;}
        overlay.setText("Close floating bar");
        moveTaskToBack(true);
    }
    private void requestAccess(){
        cancelVoice();stopMemorySpeech();hideKeyboard();
        AccessConsent.disclose(this,response,()->{
            if(HarnessService.isEnabled()){openOverlay();return;}
            try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
            catch(ActivityNotFoundException|SecurityException e){response.setText("Find Accessibility in Settings.");}
        });
    }
    private void privacyControls(){
        cancelVoice();stopMemorySpeech();hideKeyboard();
        SharedPreferences prefs=Hybrid.prefs(this);
        boolean approved=AccessConsent.granted(this);
        boolean screen=Hybrid.screenOptIn(prefs,true) || Hybrid.screenOptIn(prefs,false);
        String access=HarnessService.isEnabled()?"On":HarnessService.connected()?"Waiting for consent":"Off";
        String sharing=Hybrid.visualAllowed(this)?"On for "+Hybrid.providerName(GoCredential.direct(prefs)):
            screen?"Paused · saved choice":"Off";
        AlertDialog.Builder box=new AlertDialog.Builder(this).setTitle("Privacy & access");
        LinearLayout actions=new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(dp(22),dp(6),dp(22),dp(8));
        actions.addView(text("Accessibility  ·  "+access+"\n"+Hybrid.label(this)
            +"\nScreen text  ·  "+sharing+"\nApp images  ·  "+(Hybrid.imagesAllowed(this)?"On":"Off"),15,Color.WHITE,true));
        TextView guide=text("Turning off access stops floating controls and clears automatic screen sharing. "
            +"Going offline stops AI requests but keeps saved keys.",14,MUTED,false);
        guide.setPadding(0,dp(10),0,dp(14));actions.addView(guide);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(actions);
        AlertDialog dialog=box.setView(scroll).setNegativeButton("Close",null).create();
        if(approved || HarnessService.connected()){
            privacyAction(actions,dialog,"Turn off accessibility",()->{
                boolean saved=AccessConsent.withdraw(this);
                response.setText(saved?"Accessibility and screen sharing are off.":"Check Android Accessibility settings. Your choice couldn’t be saved.");
            });
        }
        if(!HarnessService.isEnabled())privacyAction(actions,dialog,"Review accessibility access",this::requestAccess);
        if(screen)privacyAction(actions,dialog,"Stop automatic screen sharing",()->{
            HarnessService.stopLive();
            boolean saved=prefs.edit().putBoolean(Hybrid.imageKey(false),false).putBoolean(Hybrid.imageKey(true),false)
            .putBoolean(Hybrid.visualKey(false),false)
                .putBoolean(Hybrid.visualKey(true),false)
                .putLong("provider_revision",GoCredential.nextRevision(prefs)).commit();
            response.setText(saved?"Automatic screen sharing is off for both providers.":"Couldn’t save your screen sharing settings.");
        });
        if(Hybrid.enabled(this))privacyAction(actions,dialog,"Go offline",()->{
            Hybrid.turnOff(this,true);
            response.setText("Cloud assistance is off.");
        });
        privacyAction(actions,dialog,"Connected service",()->LocalTools.open(this,"Manage service"));
        privacyAction(actions,dialog,"Provider settings",()->Hybrid.settings(this,ai));
        dialog.show();
    }
    private void privacyAction(LinearLayout parent,AlertDialog dialog,String label,Runnable action){
        TextView option=text(label,15,MINT,true);
        option.setMinHeight(dp(48));option.setGravity(Gravity.CENTER_VERTICAL);
        option.setOnClickListener(v->{
            dialog.dismiss();action.run();
            ai.setText(Hybrid.label(this));
            overlay.setText(HarnessService.live==null?"Float over apps":"Close floating bar");
        });
        parent.addView(option,-1,-2);
    }
    private void refresh(){
        boolean empty=input.command().isEmpty();
        action.setImageResource(speech!=null?R.drawable.ic_finish_voice:empty?R.drawable.ic_mic:R.drawable.ic_send);
        action.setContentDescription(speech!=null?"Finish speaking":empty?"Speak":"Run command");
        input.setEnabled(speech==null && !busy);
        action.setEnabled(!busy);
        clear.setVisibility(!empty && speech==null && !busy?View.VISIBLE:View.GONE);
    }
    private void hideKeyboard(){
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
    }
    private void askCloud(String request,boolean spoken){
        refresh();
        if(!Hybrid.enabled(this)){response.setText("Tap DeepSeek below to enable it.");return;}
        if(!HarnessService.isEnabled()){response.setText("Enable Float over apps for DeepSeek.");return;}
        if(HarnessService.live==null)HarnessService.startLive();
        if(HarnessService.live!=null && !HarnessService.live.visualSession().beginUtterance(request,spoken))
            HarnessService.live.cloud(request,spoken);
    }
    private void submit(){submit(false);}
    private void submit(boolean spoken){
        long submitted=System.nanoTime();
        if(busy || speech!=null || !active || input.command().isEmpty())return;
        BrightnessControl.cancel();
        hideKeyboard();
        clearAnswer();
        MarkorFlow.cancel();
        stopMemorySpeech();
        if(LocalTools.open(this,input.command())){input.replace("");alarmQuestion.clear();return;}
        String alarmText=input.command();
        long now=SystemClock.elapsedRealtime();
        ClockCommand answer=alarmQuestion.take(alarmText,Calendar.getInstance(),now);
        if(answer!=null){
            input.replace("");
            response.setText(PhoneActions.run(this,PhoneCommand.clock(answer)));
            return;
        }
        if(alarmQuestion.offer(alarmText,Calendar.getInstance(),now)){
            input.replace("");
            String prompt=alarmQuestion.prompt();
            response.setText(prompt);
            int ticket=++generation;
            input.postDelayed(()->{
                if(ticket==generation && alarmQuestion.pending()){
                    alarmQuestion.clear();response.setText("Alarm request expired.");
                }
            },60000);
            if(spoken){
                memoryVoice=new BoardVoice(this,ok->{
                    if(ticket!=generation || !active || !alarmQuestion.pending())return;
                    stopMemorySpeech();
                    if(ok && input.command().isEmpty())listen();
                });
                memoryVoice.say(prompt,null);
            }
            return;
        }
        if(RecentTurns.clearCommand(Hybrid.strip(input.command()))){
            if(HarnessService.live!=null)HarnessService.live.clearConversation();
            input.replace("");response.setText("Conversation cleared.");return;
        }
        if(VisualPlanner.offlineCommand(Hybrid.strip(input.command()))){
            Hybrid.turnOff(this,true);
            ai.setText(Hybrid.label(this));input.replace("");
            response.setText("Offline mode. Cloud assistance is off.");return;
        }
        if(RecallSlot.command(Hybrid.strip(input.command()))!=RecallSlot.Command.NONE){
            input.replace("");response.setText("Use the floating bar to remember a screen selection.");return;
        }
        String memoryReply=DeviceMemory.handle(this,input.command(),spoken);
        if(memoryReply!=null){
            input.replace("");response.setText(memoryReply);
            if(spoken && !Hybrid.sensitive(memoryReply)){
                memoryVoice=new BoardVoice(this,ok->stopMemorySpeech());
                memoryVoice.say(memoryReply,null);
            }
            return;
        }
        if(BoardActivity.reviewNotes(this,input.command(),null,spoken)){input.replace("");return;}
        AppGoal taskGoal=AppGoal.route(input.command(),Hybrid.visualAllowed(this));
        if(taskGoal!=null){
            if(!HarnessService.isEnabled()){response.setText("Turn on Float over apps to follow a task across screens.");return;}
            HarnessService.startLive();
            if(HarnessService.live!=null){
                input.replace("");response.setText("Following along in "+taskGoal.app);
                HarnessService.live.pursue(taskGoal,spoken,submitted);
            }
            return;
        }
        PhoneCommand playback=PhoneCommand.playback(input.command());
        if(playback!=null){
            input.replace("");
            if(playback.kind.startsWith("youtube")){
                response.setText("Checking YouTube…");
                YouTubePlayback.start(playback,result->{
                    if(!isDestroyed())response.setText(result);
                    if(!active)Toast.makeText(getApplicationContext(),result,Toast.LENGTH_SHORT).show();
                });
            }else response.setText(PhoneActions.run(this,playback));
            return;
        }
        String handled=AssistantActions.handle(this,input.command(),spoken);
        if(handled!=null){response.setText(handled);input.replace("");return;}
        if(MarkorFlow.start(this,input.command())){input.replace("");return;}
        if(BoardActivity.launch(this,input.command(),spoken)){input.replace("");return;}
        ContactDraft contact=ContactDraft.parse(input.command());
        if(contact!=null){
            if(ContactEditor.open(this,contact)){input.replace("");response.setText("Contact draft requested");}
            else response.setText("No contact editor available.");
            return;
        }
        if(ContactDraft.structuredRequest(input.command())){
            response.setText("Check the contact name, phone number and email.");return;
        }
        if(Hybrid.explicit(input.command()) || (Hybrid.enabled(this) && Hybrid.complex(input.command()))
                || (HarnessService.live!=null && HarnessService.live.continuingChat(input.command()))){
            askCloud(input.command(),spoken);return;
        }
        MailDraft draft=MailDraft.parse(input.command());
        if(draft!=null && !draft.name.isEmpty()){DraftActivity.launch(this,input.command());return;}
        if(draft!=null){
            if(MailComposer.open(this,draft)){input.replace("");response.setText("Draft requested · Nothing sent");}
            else response.setText("No mail app available. Your text is still here.");
            return;
        }
        String raw=input.command().replace('’','\'');
        if(EventPlan.parse(raw)!=null){
            EventActivity.launch(this,raw);
            input.replace("");response.setText("Check the event and wake-up time.");
            return;
        }
        int token=++generation;
        busy=true;refresh();
        WORK.execute(()->{
            if(PlanCard.requested(raw)){
                LiveReply card=PlanCard.infer(getApplicationContext(),raw);
                runOnUiThread(()->{
                    if(token!=generation || !active)return;
                    busy=false;
                    showAnswer(card);
                    refresh();
                });
                return;
            }
            ScreenGoal task=ScreenGoal.parse(raw);
            if(task!=null){
                task.spoken=spoken;
                String pkg=Offline.resolve(this,task);
                runOnUiThread(()->{
                    if(token!=generation || !active)return;
                    busy=false;refresh();
                    if(!HarnessService.isEnabled()){
                        response.setText("Enable Float over apps to follow steps in "+task.app+".");return;
                    }
                    Intent launch=pkg==null?null:task.setting!=null?Offline.settingsIntent(task.setting):getPackageManager().getLaunchIntentForPackage(pkg);
                    if(launch==null || pkg.equals(getPackageName())){response.setText(task.unavailable());return;}
                    try{
                        HarnessService.startLive();
                        if(HarnessService.live==null)throw new IllegalStateException();
                        startActivity(launch);
                        HarnessService.live.follow(raw,task,pkg);
                        input.replace("");response.setText("Following along in "+task.app);
                    }catch(RuntimeException failure){
                        HarnessService.stopLive();
                        response.setText("Couldn’t open "+task.app+".");
                    }
                });
                return;
            }
            PhoneCommand p=PhoneCommand.parse(raw,Calendar.getInstance());
            String local=LiveRules.cancelled(raw)?"":LiveRules.local(raw);
            Intent found=null;
            if((p==null || p.kind.matches("calendar|calculator|browser|email|camera")) && local.startsWith("open ") && LiveRules.allowed(local,0)){
                try{
                    String pkg=Offline.resolve(this,local.substring(5));
                    if(pkg!=null)found=getPackageManager().getLaunchIntentForPackage(pkg);
                }catch(RuntimeException ignored){}
            }
            Intent app=found;
            LiveReply suggestion=p==null && app==null && !local.startsWith("open ")?PlanCard.suggest(getApplicationContext(),raw):null;
            runOnUiThread(()->{
                if(token!=generation || !active)return;
                busy=false;
                if(p==null && app==null && Hybrid.enabled(this) && Hybrid.allowed(raw)){askCloud(raw,spoken);return;}
                if(suggestion!=null){showAnswer(suggestion);refresh();return;}
                String result;
                boolean clear=false;
                if(p!=null){
                    result=PhoneActions.run(this,p);
                    if(result.equals("No compatible app found.") && app!=null){
                        try{result=LaunchWatch.open(this,app,local.substring(5));}
                        catch(RuntimeException ignored){}
                    }
                    clear=!p.kind.equals("error") && !result.equals("No compatible app found.") && (p.clock==null || p.clock.seconds>0 || p.clock.hour>=0);
                }else if(app!=null){
                    try{result=LaunchWatch.open(this,app,local.substring(5));clear=true;}
                    catch(RuntimeException e){result="Couldn’t open this app.";}
                }else if(LiveRules.cancelled(raw)){result="Stopped.";clear=true;}
                else if(local.startsWith("open "))result="Use the app’s full name.";
                else result="Try More commands. For screen controls, tap Float over apps.";
                if(clear)input.replace("");
                response.setText(result);refresh();
            });
        });
    }
    private void cancelVoice(){
        if(speech!=null){speech.cancel();speech=null;refresh();response.setText("Listening stopped.");}
    }
    private void listen(){
        stopMemorySpeech();
        clearAnswer();
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE)){
            response.setText("No microphone. Type a command.");return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},4);return;
        }
        hideKeyboard();response.setText("Starting microphone…");
        if(speech!=null || !active)return;
        if(!alarmQuestion.pending() && HarnessService.isEnabled() && input.command().isEmpty()){
            if(HarnessService.live==null)HarnessService.startLive();
            if(HarnessService.live!=null){
                response.setText("Hands-free · Say “stop” to finish");
                HarnessService.live.startHandsFree();return;
            }
        }
        speech=new Speech(this,new Speech.Listener(){
            public void partial(String s){input.replace(s);}
            public void status(String s){response.setText(s+" · Back to cancel");}
            public void failed(String s){cancelVoice();response.setText(s);}
            public void done(String s){cancelVoice();input.replace(s);submit(true);}
        });
        refresh();speech.start();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] result){
        super.onRequestPermissionsResult(code,permissions,result);
        if(code==51){
            if(result.length==0 || result[0]!=PackageManager.PERMISSION_GRANTED){
                Hybrid.prefs(this).edit().putBoolean("voice_launch",false).apply();
                recreate();
            }
            return;
        }
        if(code==4 && result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED)input.post(()->{if(active && input.command().isEmpty())listen();});
        else response.setText("Microphone off · Type a command");
    }
    @Override public void onBackPressed(){if(speech!=null)cancelVoice();else super.onBackPressed();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("draft",input.command());}
    @Override protected void onPause(){alarmQuestion.clear();stopMemorySpeech();active=false;generation++;busy=false;cancelVoice();super.onPause();}
    @Override protected void onResume(){
        super.onResume();DeviceMemory.migrate(this);active=true;refresh();ai.setText(Hybrid.label(this));
        overlay.setText(HarnessService.live==null?"Float over apps":"Close floating bar");
    }
}
