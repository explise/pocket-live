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
final class LivePanel {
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
    private final LiveContext context=new LiveContext();
    private final Runnable expire=context::clear;
    private final Runnable shrink=() -> idle("");
    private boolean compact;
    private int remainingTurns;
    private boolean guided;
    private String voiceWindow="";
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
    private final Runnable nextTurn=() -> resumeTalk();
    private void endTalk() {
        ui.removeCallbacks(nextTurn);
        remainingTurns=0;
        guided=false;
    }
    private void resumeTalk() {
        if (HarnessService.live!=this || !guided || editing || dictating) return;
        if (!voiceWindow.equals(window())) {
            idle("");
            return;
        }
        startVoice();
    }
    private void completed(String response) {
        boolean again=guided && remainingTurns>0 && !voiceWindow.isEmpty() && voiceWindow.equals(window());
        int left=remainingTurns;
        idle(response);
        if (again) {
            compact=false;
            guided=true;
            remainingTurns=left-1;
            status("Follow-up mic in a moment · × to stop");
            layout();
            ui.postDelayed(nextTurn,response.isEmpty()?900:2600);
        }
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
    private String goal;
    private English model;
    private English.Step action;
    private final Deque<English.Step> pending=new ArrayDeque<>();
    private String expectedApp;
    private int attempts,pages;
    private String previousPage;
    private final BroadcastReceiver lock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { HarnessService.stopLive(); }
    };

    LivePanel(HarnessService service) {
        this.service = service;
        marker=new LiveMarker(service);
        wm = service.getSystemService(WindowManager.class);
        lp = new LayoutParams(-2,-2,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.softInputMode=LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        restingY=dp(32);
        style=new LiveStyle(service);
        card=new LinearLayout(service);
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
        GradientDrawable shell=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff22272a,0xff13171a});
        shell.setCornerRadius(dp(31));
        shell.setStroke(dp(1),0xff41484a);
        card.setBackground(shell);
        card.setOnTouchListener((v,e) -> {
            if (e.getActionMasked()==MotionEvent.ACTION_OUTSIDE && editing) collapse();
            return false;
        });
        caption=style.label("",13,LiveStyle.MUTED);
        caption.setPadding(dp(14),dp(7),dp(14),dp(4));
        caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(caption);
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
            endTalk();
            if (dictating) { if (voiceActivity!=null) voiceActivity.finishSpeech(); else collapse(); }
            else startVoice();
        });
        mic.setOnLongClickListener(v -> {
            if (dictating || editing || !compact) return false;
            voiceWindow=window();
            if (voiceWindow.isEmpty() || LiveRules.systemPrompt(voiceWindow)) return false;
            endTalk();
            guided=true;
            remainingTurns=2;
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
        cancel.setOnClickListener(v -> idle(""));
        summary=new LinearLayout(service);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setMinimumHeight(dp(48));
        summary.setPadding(dp(6),0,dp(8),0);
        headline=style.label("",16,Color.WHITE);
        headline.setTypeface(style.font(true));
        detail=style.label("",12,0xffa4dcd4);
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
                        if (!dragging && Math.abs(e.getRawY()-y)<ViewConfiguration.get(service).getScaledTouchSlop()) break;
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
        field.setHint(dictating?"Speak now…":editing?"Type a command…":"Ask Pocket Live");
        if (ready && send.getVisibility()==View.GONE) {
            send.setScaleX(.8f); send.setScaleY(.8f);
            send.animate().scaleX(1).scaleY(1).setDuration(130).start();
        }
        send.setVisibility(ready?View.VISIBLE:View.GONE);
        mic.setContentDescription(dictating?"Finish dictation":"Dictate command. Hold for up to three turns.");
        mic.setBackground(ready?style.surface(Color.TRANSPARENT,24):style.accent());
        mic.setColorFilter(ready?Color.WHITE:LiveStyle.INK);
    }
    void show() {
        compose(false,"");
        wm.addView(card,lp);
        card.setAlpha(0f);
        card.setScaleX(.96f); card.setScaleY(.96f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        service.registerReceiver(lock,new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }
    private void stopVoice() {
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
    private void layout() {
        lp.width=Math.min(dp(compact?158:440),service.getResources().getDisplayMetrics().widthPixels-dp(28));
        int maxY=service.getResources().getDisplayMetrics().heightPixels-dp(message.getVisibility()==View.VISIBLE?300:170);
        lp.y=editing?dp(10):Math.max(dp(4),Math.min(restingY,maxY));
        if (card.isAttachedToWindow()) wm.updateViewLayout(card,lp);
        card.setVisibility(View.VISIBLE);
    }
    private void status(String s) {
        caption.setText(s);
        caption.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void compose(boolean focus,String note) {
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
        reset();
        stopVoice();
        compose(true,"");
    }
    private void collapse() {
        endTalk();
        reset();
        stopVoice();
        defocus();
        compose(false,"");
    }
    private void startVoice() {
        int token=reset();
        defocus();
        stageVoice(token);
        voicePrefix=field.command();
        dictating=true;
        compose(false,guided?"Voice follow-ups · Starting…":"Starting microphone…");
        try {
            service.startActivity(new Intent(service,GoalActivity.class)
                .putExtra("session",id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            ui.postDelayed(() -> {
                if (rules.current(token) && dictating && voiceActivity==null) voiceDone("Voice unavailable · Tap to type");
            },3000);
            ui.postDelayed(() -> {
                if (rules.current(token) && dictating) {
                    stopVoice();
                    voiceDone(field.command().isEmpty()?"No speech detected · Tap to type":"Speech interrupted · Draft saved");
                }
            },30000);
        } catch (RuntimeException e) { voiceDone("Voice unavailable · Tap to type"); }
    }
    boolean wantsVoice() { return dictating; }
    void transcript(String s) {
        if (!dictating) return;
        fieldText(voicePrefix.isEmpty()?s:voicePrefix+" "+s);
        ui.removeCallbacks(previewLater);
        marker.clear();
        ui.postDelayed(previewLater,180);
    }
    void voiceStatus(String s) { if (dictating) status(guided?"Voice "+(3-remainingTurns)+" of 3 · "+s:s); }
    void voiceDone(String s) {
        reset();
        endTalk();
        dictating=false;
        compose(false,s);
    }
    void voiceFinal() {
        if (!dictating || HarnessService.live!=this) return;
        dictating=false;
        if (LiveRules.endTalk(field.command())) {
            fieldText("");
            idle("");
            return;
        }
        submit();
    }
    private void submit() {
        if (dictating || field.command().isEmpty()) return;
        String text=field.command();
        defocus();
        fieldText("");
        begin(text);
    }
    private void working(String phase) {
        compact=false;
        headline.setText(goal);
        detail.setText(phase+"…");
        if (cancel.getParent()==row) { card.setVisibility(View.VISIBLE); return; }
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
        reset();
        pending.clear();
        if (text.isEmpty()) { goal=null; compose(false,""); }
        else result(text);
    }
    private static final java.util.concurrent.ExecutorService READS=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int reset() {
        preview=Collections.emptyList();
        ui.removeCallbacks(previewLater);
        ui.removeCallbacks(shrink);
        marker.clear();

        return rules.reset();
    }
    private void dispatchPhone(PhoneCommand command,int token,int retry) {
        if(!rules.current(token)) return;
        String target=window();
        if(target.isEmpty() && retry<10){
            ui.postDelayed(() -> dispatchPhone(command,token,retry+1),65);
            return;
        }
        if(target.isEmpty() || LiveRules.systemPrompt(target) || (guided && !target.equals(voiceWindow))){
            idle("Switch to an unlocked app first.");
            return;
        }
        String result=PhoneActions.run(service,command);
        if(result.equals("No compatible app found.") && command.kind.matches("calendar|calculator|browser|email|camera")){
            runAction(token,"open "+command.kind,Collections.emptyList(),target);
            return;
        }
        completed(result);
    }
    void resize(){ layout(); }
    private void begin(String text) {
        int token=reset();
        pending.clear();
        expectedApp=null;
        goal=text;
        working("Understanding");
        READS.execute(() -> {
            try {
                PhoneCommand phone=PhoneCommand.parse(text,Calendar.getInstance());
                if(phone!=null){
                    ui.post(() -> { dispatchPhone(phone,token,0); });
                    return;
                }
                English engine=Offline.english(service);
                List<English.Step> plan=engine.plan(text);
                ui.post(() -> {
                    if (!rules.current(token)) return;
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
        if (guided && !target.equals(voiceWindow)) { idle("App changed. Voice paused."); return; }
        context.enter(target,SystemClock.elapsedRealtime());
        switch(action.kind){
            case "recall": completed(context.recall(action.arg)); return;
            case "open": runAction(token,"open "+action.arg,Collections.emptyList(),target);return;
            case "type": runAction(token,"type "+action.arg,Collections.emptyList(),target);return;
            case "nav": runAction(token,action.arg,Collections.emptyList(),target);return;
            default: capture(token,target);
        }
    }
    private String window() {
        if (service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return "";
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if (root==null) return "";
        try {
            if (root.getPackageName()==null || service.getPackageName().contentEquals(root.getPackageName())) return "";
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
            completed(answer);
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
            marker.show(b,true);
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
        if (pkg!=null || a.equals("home") || a.equals("back")) endTalk();
        if(pending.isEmpty()) completed("");
        else {
            expectedApp=pkg!=null?pkg:target.split(" / ",2)[0];
            working("Next step");
            ui.postDelayed(() -> advance(next),pkg!=null?550:a.startsWith("swipe ")?480:350);
        }
        if(button!=null) marker.show(button,false);
    }
    private boolean apply(String a,String pkg,Node button) {
        if (pkg!=null) {
            Intent i=service.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i==null) return false;
            service.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true;
        }
        if (button!=null) {
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if (root==null) return false;
            try {
                return new AccessibleScreen(window()).click(root,button);
            } finally { root.recycle(); }
        }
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
}
