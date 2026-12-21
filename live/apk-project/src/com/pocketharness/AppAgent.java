package com.pocketharness.live;

import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** One cancellable, app-scoped task. Every model step is grounded again before dispatch. */
final class AppAgent {
    interface ResultOwner {
        boolean awaitingResult();
        void resultVerified(String label,ScreenFrame frame,ScreenBinding binding,GoCredential.Binding provider,boolean spoken);
    }
    private static final ExecutorService WORK=Executors.newFixedThreadPool(2);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HarnessService service;
    private final LivePanel panel;
    private final AppGoal goal;
    private final ResultOwner resultOwner;
    private final String session=UUID.randomUUID().toString();
    private final GoCredential.Binding provider;
    private String pkg, previous="", destination="";
    private ScreenBinding destinationBefore;
    private String outgoingWindow="";
    private int turns, waits;
    private String prompt,lastPicture="";
    private final List<String> route=new ArrayList<>();
    private String pendingTool="";
    private GoalPlan plan;
    private SpokenPair options;
    private ScreenBinding.Anchor choice;
    private void rememberRoute(){
        if(provider!=null && current())panel.navigation.remember(pkg,provider.provider,provider.consentRevision,
            SystemClock.elapsedRealtime(),route);
    }
    private final AgentTrace trace=new AgentTrace();
    private final TaskHistory history=new TaskHistory();
    private boolean entered, wasSilent, spoken;
    private String question="", questionWindow="", pictureDigest="";
    private long deadline, remaining;
    private TurnTiming timing=TurnTiming.OFF;
    private final Runnable timeout=()->finish(TurnTiming.Outcome.TIMEOUT,"I couldn’t verify the result in time.");
    private final Runnable answerTimeout=()->finish(TurnTiming.Outcome.TIMEOUT,"No answer received. Task stopped.");
    private volatile AgentSession.Ticket ticket;
    private volatile boolean cancelled;
    private volatile VisualGateway.Transport transport;

    AppAgent(HarnessService service,LivePanel panel,AppGoal goal){
        this(service,panel,goal,null);
    }

    AppAgent(HarnessService service,LivePanel panel,AppGoal goal,ResultOwner resultOwner){
        ticket=panel.agentSession.ticket();
        this.service=service;this.panel=panel;this.goal=goal;this.resultOwner=resultOwner;
        provider=goal.image==null && Hybrid.visualAllowed(service)?GoCredential.binding(Hybrid.prefs(service)):null;
    }

    void cancel(){
        timing.finish(TurnTiming.Outcome.CANCELLED);
        cancelled=true;
        ui.removeCallbacksAndMessages(null);
        VisualGateway.Transport pending=transport;
        if(pending!=null)pending.cancel();
    }

    private void finish(String message){
        finish(TurnTiming.Outcome.FAILED,message);
    }

    private void finish(TurnTiming.Outcome outcome,String message){
        finish(outcome,message,null,null);
    }

    private void finish(TurnTiming.Outcome outcome,String message,ScreenBinding verified,String label){
        if(cancelled)return;
        if(panel.agentSession.ticket()!=ticket && panel.agentSession.state()!=AgentSession.State.EXPIRED)return;
        AgentSession.State reason;
        if(service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())
            reason=AgentSession.State.LOCKED;
        else if(provider!=null && (!Hybrid.visualAllowed(service) ||
                !GoCredential.current(Hybrid.prefs(service),provider)))
            reason=AgentSession.State.PROVIDER_CHANGED;
        else if(outcome==TurnTiming.Outcome.SUCCESS)reason=AgentSession.State.COMPLETED;
        else if(outcome==TurnTiming.Outcome.TIMEOUT)reason=AgentSession.State.EXPIRED;
        else if(outcome==TurnTiming.Outcome.CANCELLED)reason=AgentSession.State.CANCELLED;
        else reason=AgentSession.State.FAILED;
        boolean remember=reason==AgentSession.State.COMPLETED && verified!=null && provider!=null
            && current() && PlannerContext.verifiedLookup(goal,label,verified.digest);
        panel.agentSession.end(ticket,reason);
        timing.finish(outcome);
        cancel();
        panel.taskFinished(pkg,message);
        // Voice arrival transfers only ordinary chat. Bind the new result afterwards.
        if(remember && verified.window.equals(ScreenCapture.activeWindow(service)))
            panel.rememberExchange(panel.conversationScope(provider,verified.window),goal.request,label,verified.digest);
    }

    private boolean current(){
        return !cancelled && panel.agentSession.current(ticket) && service==HarnessService.current() &&
            !service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked() &&
            (provider==null || (Hybrid.visualAllowed(service) && GoCredential.current(Hybrid.prefs(service),provider)));
    }

    void start(boolean spoken,long submitted){
        timing=TurnTiming.submitted(spoken,provider==null?TurnTiming.Mode.LOCAL:TurnTiming.Mode.LIVE,submitted);
        this.spoken=spoken;
        deadline=SystemClock.elapsedRealtime()+90000;
        ui.postDelayed(timeout,90000);
        try{
            if(!current()){finish("Unlock your phone first.");return;}
            if(goal.draftResult && (provider==null || resultOwner==null)){
                finish("Connect a provider and enable screen text to use a result.");return;
            }
            if(Hybrid.sensitive(goal.request)){finish("Keep private codes out of app tasks.");return;}
            if(goal.image!=null){
                pictureDigest=goal.image.expectedDigest;
                questionWindow=ScreenCapture.activeWindow(service);
                pkg=ScreenCapture.packageOf(questionWindow);
                if(pkg.isEmpty() || pkg.equals(service.getPackageName()) || pkg.matches("(?i).*(bank|wallet|payment|password|authenticator|systemui|permissioncontroller).*")){
                    finish("Use the floating bar over the picture you want.");return;
                }
                panel.sessionWorking(goal.request,"Looking for pictures");
                observe(0);return;
            }
            boolean foreground="this app".equals(goal.app);
            if(foreground && provider==null){finish("Screen sharing is unavailable.");return;}
            pkg=foreground?ScreenCapture.packageOf(ScreenCapture.activeWindow(service)):
                goal.media?AppGoal.YOUTUBE:Offline.resolve(service,goal.app);
            if(pkg==null || pkg.isEmpty() || pkg.equals(service.getPackageName()) || pkg.matches("(?i).*(bank|wallet|payment|password|authenticator|systemui|permissioncontroller).*")){
                finish("I couldn’t find a suitable app.");return;
            }
            panel.expectVoiceApp(pkg);
            panel.sessionWorking(goal.request,foreground?"Checking this app":"Opening "+goal.app);
            boolean alreadyOpen=pkg.equals(ScreenCapture.packageOf(ScreenCapture.activeWindow(service)));
            if(!alreadyOpen){
                if(foreground){finish("The app changed. Task stopped.");return;}
                Intent launch=service.getPackageManager().getLaunchIntentForPackage(pkg);
                if(launch==null){finish("Couldn’t find "+goal.app+".");return;}
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            observe(alreadyOpen && !goal.media && !goal.draftResult?0:400);
        }catch(RuntimeException blocked){finish("Couldn’t open "+goal.app+".");}
    }

    boolean waiting(){return !cancelled && !question.isEmpty();}
    String question(){return question;}
    String pauseCategory(){
        if(!waiting() || !sameSource() || provider==null || goal.media || goal.image!=null
                || goal.draftResult || options!=null || turns!=1 || !goal.clarifications.context().isEmpty()
                || !pendingTool.isEmpty())return "";
        return SearchCheckpoint.category(goal.topic);
    }
    QuestionChoices choices(){return options==null?null:options.display;}
    List<ScreenBinding.Anchor> choiceAnchors(){
        return options==null?Collections.emptyList():options.anchors();
    }
    boolean sameSource(){
        return current() && questionWindow.equals(ScreenCapture.activeWindow(service))
            && ScreenCapture.unsafeWindow(service,questionWindow)==null;
    }

    private void ask(String text,ScreenBinding screen){
        if(!goal.clarifications.accepts(text) || Hybrid.sensitive(text)){
            finish("I need more information to continue.");return;
        }
        AgentSession.Ticket next=panel.agentSession.ask(ticket,text);
        if(next==null){finish(TurnTiming.Outcome.TIMEOUT,"Task expired.");return;}
        ticket=next;
        question=text;
        questionWindow=screen.window;
        remaining=Math.max(1,deadline-SystemClock.elapsedRealtime());
        ui.removeCallbacks(timeout);
        ui.postDelayed(answerTimeout,panel.agentSession.waitMillis(ticket));
        panel.askForDetail(this,spoken);
    }

    void answer(String text,boolean byVoice){
        if(!waiting())return;
        if(Clarifications.cancel(text)){finish(TurnTiming.Outcome.CANCELLED,"Task cancelled.");return;}
        if(!sameSource()){finish("The app or provider changed. Task stopped.");return;}
        if(options!=null && options.select(text)==null){
            panel.showQuestion(false,"Say first, second, or the exact name.");return;
        }
        if(Hybrid.sensitive(text) || !goal.clarifications.answer(question,text)){
            panel.showQuestion(false,"Give a short answer without private details.");return;
        }
        AgentSession.Ticket next=panel.agentSession.answer(ticket,text);
        if(next==null){finish(TurnTiming.Outcome.TIMEOUT,"Task expired.");return;}
        ticket=next;
        if(options==null && goal.image==null){
            int index=goal.clarifications.context().size();
            String slot=TaskHistory.slot(question,text,index);
            boolean correction=RecentTurns.correction(text);
            history.answer(slot,text,correction,SystemClock.elapsedRealtime());
        }
        choice=options==null?null:options.select(text);
        if(choice==null)options=null;
        question="";if(goal.image==null)questionWindow="";
        spoken=byVoice;
        ui.removeCallbacks(answerTimeout);
        deadline=SystemClock.elapsedRealtime()+remaining;
        ui.postDelayed(timeout,remaining);
        trace.clarified();plan=null;
        previous="";waits=0;
        panel.sessionWorking(goal.request,"Checking the screen again");
        observe(250);
    }

    private void deliver(AgentSession.Ticket expected,Runnable callback){
        ui.post(()->{
            if(cancelled || expected!=ticket)return;
            if(!panel.agentSession.current(expected)){finish(TurnTiming.Outcome.TIMEOUT,"Task expired.");return;}
            callback.run();
        });
    }

    private void observe(long delay){
        final AgentSession.Ticket expected=ticket;
        ui.postDelayed(()->WORK.execute(()->{
            try{
                if(expected!=ticket)return;
                if(!current()){deliver(expected,()->finish("Task cancelled."));return;}
                String window=ScreenCapture.activeWindow(service);
                ScreenCapture.Capture snapshot=pkg.equals(ScreenCapture.packageOf(window)) &&
                    (goal.image==null || questionWindow.equals(window))?
                    ScreenCapture.capture(service,window,session,provider==null?"go":provider.provider,
                        provider==null?0:provider.consentRevision,SystemClock.elapsedRealtime(),goal.image!=null):null;
                deliver(expected,()->observed(snapshot));
            }catch(RuntimeException error){deliver(expected,()->finish("Couldn’t read the current screen."));}
        }),delay);
    }

    private void observed(ScreenCapture.Capture snapshot){
        if(cancelled)return;
        if(!current()){finish(TurnTiming.Outcome.CANCELLED,"Task cancelled.");return;}
        if(snapshot==null || !snapshot.ok()){
            if(goal.image!=null){
                finish(snapshot!=null && "empty_screen".equals(snapshot.failure)?
                    "I couldn’t find a labeled picture I can tap here.":"I can’t use this screen for a picture tap.");return;
            }
            if(snapshot==null && entered){finish("You switched apps. Stopped.");return;}
            if(snapshot!=null && !"empty_screen".equals(snapshot.failure) && !"window_changed".equals(snapshot.failure)){
                finish("This screen can’t be used for this task.");return;
            }
            if(++waits>28){finish("Check for an Android prompt in "+goal.app+" and try again.");return;}
            observe(250);return;
        }
        timing.mark(TurnTiming.Phase.OBSERVED);
        entered=true;
        ScreenBinding screen=snapshot.binding;
        if(goal.image!=null){
            if(!pictureDigest.isEmpty() && !pictureDigest.equals(screen.digest)){
                finish("The pictures changed. Try again.");return;
            }
            pictureDigest=screen.digest;
            final AgentSession.Ticket expected=ticket;
            WORK.execute(()->choose(snapshot,expected));return;
        }
        // A new Activity can publish its controls while the transition still
        // moves their bounds. Get one settled frame before spending a model turn.
        if(!outgoingWindow.isEmpty()){
            boolean transitioning=!outgoingWindow.equals(screen.window);
            outgoingWindow="";
            if(transitioning){observe(220);return;}
        }
        boolean changed=!screen.digest.equals(previous);
        if(goal.selected){
            if(!changed && waits++<7){observe(300);return;}
            if(changed){
                panel.sessionWorking(goal.request,"Checking playback");
                YouTubePlayback.verifySelection(wasSilent,result->{
                    if(!cancelled)finish(TurnTiming.Outcome.UNVERIFIED,result);
                });
                return;
            }
            goal.selected=false;
            goal.history.add("No change after selection. Try another result.");
        }
        if(!changed && waits++<4){observe(250);return;}
        if(changed && !pendingTool.isEmpty())route.add(pendingTool);
        if(!pendingTool.isEmpty())history.attempt(pendingTool,changed?"changed":"unchanged",!changed,SystemClock.elapsedRealtime());
        pendingTool="";
        if(!destination.isEmpty()){
            String target=destination;
            Postcondition.Verdict verdict=Postcondition.destination(destinationBefore,screen,target);
            destination="";
            destinationBefore=null;
            if(verdict==Postcondition.Verdict.VERIFIED){
                rememberRoute();
                timing.mark(TurnTiming.Phase.VERIFIED);
                finish(TurnTiming.Outcome.SUCCESS,goal.exactLookup(target)
                    ?"On screen · "+target:"Opened "+target+".",screen,target);return;
            }
            if(verdict==Postcondition.Verdict.AMBIGUOUS){
                finish(TurnTiming.Outcome.UNVERIFIED,"I couldn’t verify which page opened.");return;
            }
        }
        trace.observed(changed);
        if(trace.stalled() || ++turns>AgentTrace.MAX_STEPS){
            finish("I couldn’t make further progress in "+goal.app+".");return;
        }
        waits=0;
        panel.sessionWorking(goal.request,goal.media?"Choosing a video":"Checking "+goal.app);
        final AgentSession.Ticket expected=ticket;
        WORK.execute(()->choose(snapshot,expected));
    }

    private AgentStep localStep(ScreenBinding screen){
        String action=goal.local(goal.choices(screen),screen);
        switch(action){
            case "search":return new AgentStep("search_app","",goal.topic.isEmpty()?"popular videos":goal.topic);
            case "scroll":return new AgentStep("scroll","","down");
            case "stop":return new AgentStep("stop","","");
            default:return new AgentStep("tap",action,"");
        }
    }

    private static final class HistoryUnavailable extends Exception {}

    private AgentStep plan(ScreenCapture.Capture snapshot)throws Exception{
        ScreenBinding screen=snapshot.binding;
        AgentStep visible=goal.visibleLookup(screen);
        if(visible!=null && !Hybrid.sensitive(screen.anchor(visible.id).itemLabel))return visible;
        List<java.util.Map<String,String>> recent=PlannerContext.prior(panel.recent,
            panel.conversationScope(provider,screen.window),screen.digest,SystemClock.elapsedRealtime(),
            current() && !goal.draftResult);
        JSONObject context=recent.isEmpty()?null:new JSONObject().put("recent",new org.json.JSONArray(recent));
        JSONObject input=VisualGateway.input(goal.request,snapshot.frame,context,null,"[]");
        ActionMenu menu=new ActionMenu(goal,screen,trace);
        SpokenPair pair=SpokenPair.recovery(goal,screen,trace,menu,SystemClock.elapsedRealtime());
        if(pair!=null && !Hybrid.sensitive(pair.display.line)){
            options=pair;
            return new AgentStep("ask","",pair.display.line);
        }
        if(!goal.media && menu.deadEnd(trace) && menu.canAutoBack(screen))return new AgentStep("back","","");
        input.put("tools",new org.json.JSONArray(menu.tools));
        java.util.Map<String,Object> recovery=menu.recovery(trace);
        if(!recovery.isEmpty())input.put("recovery",new JSONObject(recovery));
        if(!trace.parentOptions().isEmpty())
            input.put("parentOptions",new org.json.JSONArray(trace.parentOptions()));
        if(!menu.directions.isEmpty())input.put("directions",new org.json.JSONArray(menu.directions));
        if(!goal.clarifications.context().isEmpty())
            input.put("clarifications",new org.json.JSONArray(goal.clarifications.context()));
        org.json.JSONArray items=input.getJSONArray("items");
        for(int i=0;i<items.length();i++){
            JSONObject row=items.getJSONObject(i);
            row.remove("order");
            String action=menu.targets.get(row.getString("id"));
            if(action!=null)row.put("can",action);
        }
        TaskHistory.Result compact=history.reduce(SystemClock.elapsedRealtime());
        if(compact.status!=TaskHistory.Status.READY)throw new HistoryUnavailable();
        input.put("app",goal.app).put("history",new org.json.JSONArray(compact.json));
        List<String> hint=panel.navigation.hint(pkg,provider.provider,provider.consentRevision,SystemClock.elapsedRealtime());
        if(!hint.isEmpty())input.put("previousRoute",new org.json.JSONArray(hint));
        if(prompt==null)prompt=GoGateway.read(service.getAssets().open("action.txt"),8000);
        VisualGateway.Transport client=new VisualGateway.HttpTransport(service,snapshot.frame,snapshot.binding);
        if(client instanceof VisualGateway.HttpTransport)((VisualGateway.HttpTransport)client).timed(timing);
        transport=client;
        if(cancelled)throw new InterruptedException();
        if(screen.imageSafe && !screen.digest.equals(lastPicture) && client instanceof VisualGateway.HttpTransport){
            ((VisualGateway.HttpTransport)client).allowFirstImage();
            lastPicture=screen.digest;
        }
        if(plan!=null)input.put("plan",new JSONObject().put("stages",new org.json.JSONArray(plan.stages))
            .put("progress",plan.progress));
        String reply=client.complete(service,session,provider,prompt,input);
        GoalPlan.Reply result=GoalPlan.parse(reply,goal,screen,trace,menu);
        AgentStep step=result.action;
        if(step==null)return null;
        options=result.options;
        plan=result.plan;
        if(step.tool.equals("stop") && !goal.media && menu.canAutoBack(screen))
            return new AgentStep("back","","");
        return step;
    }

    private void retry(String message){retry(ticket,message);}

    private void retry(AgentSession.Ticket expected,String message){
        retry(expected,message,null);
    }
    private void retry(AgentSession.Ticket expected,String message,ScreenBinding invalid){
        deliver(expected,()->{
            if(cancelled)return;
            if(invalid==null)trace.rejected(message);
            else trace.invalid(message,invalid);
            observe(180);
        });
    }

    private void choose(ScreenCapture.Capture snapshot,AgentSession.Ticket expected){
        if(expected!=ticket || cancelled)return;
        if(cancelled)return;
        try{
            final AgentStep step;
            if(choice!=null){
                step=options.resolve(choice,snapshot.binding,goal,trace);
                if(step==null){
                    deliver(expected,()->{
                        if(cancelled)return;
                        options=null;choice=null;
                        if(!current() || !snapshot.binding.window.equals(ScreenCapture.activeWindow(service))){
                            finish("The app changed. Task stopped.");return;
                        }
                        ask("Which item do you want now, by name?",snapshot.binding);
                    });
                    return;
                }
            }else step=goal.image!=null?goal.image.choose(goal,snapshot.binding):provider==null?localStep(snapshot.binding):plan(snapshot);
            if(step==null && goal.image!=null){
                deliver(expected,()->ask("Which picture should I tap, counting from the top left?",snapshot.binding));
                return;
            }
            if(step==null){retry(expected,"Invalid or unsafe action. Use only available tools and current ids.",snapshot.binding);return;}
            if(step.tool.equals("stop")){
                deliver(expected,()->finish("I couldn’t find a safe match in "+goal.app+"."));return;
            }
            if(cancelled)return;
            ScreenCapture.Recheck fresh=ScreenCapture.recheck(service,snapshot.frame,snapshot.binding,SystemClock.elapsedRealtime());
            deliver(expected,()->{
                if(cancelled)return;
                if(fresh.status!=ScreenCapture.Status.SAME || (step.tool.equals("scroll") &&
                        !(step.text.equals("up")?fresh.binding.scrollUp:fresh.binding.scrollDown))){
                    if(goal.image!=null){finish("The pictures changed. Try again.");return;}
                    trace.rejected("Screen changed before execution. Replan from new ids.");observe(160);return;
                }
                timing.mark(TurnTiming.Phase.DECISION);
                execute(step,fresh.binding,fresh.frame,expected);
            });
        }catch(HistoryUnavailable overflow){
            deliver(expected,()->finish("Please restate the task with only the essential details."));
        }catch(VisualGateway.SourceChanged changed){retry(expected,"Screen moved. Observe it again.");}
        catch(java.net.SocketTimeoutException timeout){deliver(expected,()->finish(TurnTiming.Outcome.TIMEOUT,"I couldn’t verify the next step in "+goal.app+"."));}
        catch(VisualJson.Error malformed){retry(expected,"Use exactly one valid JSON tool call.");}
        catch(Exception unavailable){deliver(expected,()->finish("I couldn’t verify the next step in "+goal.app+"."));}
        finally{transport=null;}
    }

    private void execute(AgentStep step,ScreenBinding screen,ScreenFrame freshFrame,AgentSession.Ticket expected){
        if(expected!=ticket || cancelled)return;
        if(!current() || screen.window==null || !screen.window.equals(ScreenCapture.activeWindow(service)) ||
                ScreenCapture.unsafeWindow(service,screen.window)!=null){finish("The screen changed. Stopped.");return;}
        if(!step.dispatchable(goal,screen,trace)){finish("This action is unavailable.");return;}
        if(plan!=null && !step.tool.equals("ask"))panel.sessionWorking(goal.request,plan.caption());
        if(step.tool.equals("ask")){ask(step.text,screen);return;}
        choice=null;options=null;
        if(!trace.reserve(step,screen)){retry("Repeated action blocked. Choose another path.");return;}
        ScreenBinding.Anchor a=screen.anchor(step.id);
        if(step.tool.equals("finish")){
            if(goal.draftResult){
                if(resultOwner!=null && resultOwner.awaitingResult())
                    verifyResult(step,screen,freshFrame,a);
                else
                    finish("The result is no longer active.");
                return;
            }
            rememberRoute();
            timing.mark(TurnTiming.Phase.VERIFIED);
            finish(TurnTiming.Outcome.SUCCESS,"On screen · "+a.itemLabel,screen,a.itemLabel);return;
        }
        boolean dispatched=false;
        boolean video=goal.media && a!=null && AppGoal.video(a);
        try{
            switch(step.tool){
                case "wait":dispatched=true;break;
                case "back":
                    panel.sessionWorking(goal.request,"Going back");
                    dispatched=trace.canBack() && !screen.hasEditor && HarnessService.globalBack();
                    break;
                case "search_app":
                    if(!goal.media || Hybrid.sensitive(step.text))break;
                    panel.sessionWorking(goal.request,"Searching "+goal.app);
                    service.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(step.text)))
                        .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    dispatched=true;
                    break;
                default:
                    AccessibilityNodeInfo root=ScreenCapture.rootFor(service,screen.window);
                    if(root==null && goal.image!=null){finish("The picture disappeared.");return;}
                    if(root==null){
                        history.attempt(step.tool,"failed",true,SystemClock.elapsedRealtime());
                        trace.executed(step,screen,false);
                        deliver(ticket,()->observe(180));
                        return;
                    }
                    try{
                        switch(step.tool){
                            case "scroll":
                                panel.sessionWorking(goal.request,"Looking "+step.text);
                                dispatched=new AccessibleScreen(screen.window).scroll(root,0,step.text.equals("down"));
                                break;
                            case "search":
                                if(Hybrid.sensitive(step.text))break;
                                HarnessService.Node field=new HarnessService.Node();
                                field.x1=a.x1;field.y1=a.y1;field.x2=a.x2;field.y2=a.y2;
                                panel.sessionWorking(goal.request,"Searching "+goal.app);
                                dispatched=new AccessibleScreen(screen.window).search(root,field,step.text);
                                break;
                            case "tap":
                                panel.sessionWorking(goal.request,video?"Opening video":"Opening "+a.targetLabel);
                                if(video)wasSilent=!service.getSystemService(android.media.AudioManager.class).isMusicActive();
                                dispatched=click(root,a,screen.window);
                                // A matching page title completes navigation, but a draft still needs
                                // a verified result ID and explicit review.
                                if(dispatched && !goal.media && !goal.draftResult &&
                                        (goal.topic.equalsIgnoreCase(a.targetLabel) || goal.exactLookup(a.targetLabel))){
                                    destination=a.targetLabel;
                                    destinationBefore=screen;
                                }
                                break;
                        }
                    }finally{root.recycle();}
            }
        }catch(RuntimeException blocked){dispatched=false;}
        timing.dispatched(step.tool,dispatched);
        if(goal.image!=null){
            if(dispatched)panel.rememberPictures(screen);
            finish(dispatched?TurnTiming.Outcome.UNVERIFIED:TurnTiming.Outcome.FAILED,dispatched?"Tapped the picture.":"I couldn’t tap that picture.");return;}
        if(provider!=null && dispatched && !video && step.tool.equals("tap"))outgoingWindow=screen.window;
        previous=screen.digest;
        pendingTool=dispatched?step.tool:"";
        if(!dispatched)history.attempt(step.tool,"failed",true,SystemClock.elapsedRealtime());
        trace.executed(step,screen,dispatched);
        if(provider==null)goal.record(step.tool.equals("search_app")?"search":step.tool.equals("scroll")?"scroll":step.id,screen,dispatched);
        if(step.tool.equals("search_app"))goal.searched=true;
        goal.selected=video && dispatched;
        observe(!dispatched?150:step.tool.equals("wait")?800:video?650:300);
    }

    // A review label leaves the source app only after a fresh same-screen check.
    private void verifyResult(final AgentStep step,final ScreenBinding screen,final ScreenFrame frame,
                              final ScreenBinding.Anchor anchor){
        if(!current() || frame==null || screen==null || anchor==null ||
                !screen.window.equals(ScreenCapture.activeWindow(service)) ||
                ScreenCapture.unsafeWindow(service,screen.window)!=null){
            finish("The result changed. Stopped.");return;
        }
        final AgentSession.Ticket expected=ticket;
        final String label=anchor.itemLabel;
        WORK.execute(()->{
            ScreenCapture.Recheck checked;
            try{
                if(!current() || !screen.window.equals(ScreenCapture.activeWindow(service)))
                    checked=new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"window");
                else
                    checked=ScreenCapture.recheck(service,frame,screen,SystemClock.elapsedRealtime());
            }catch(RuntimeException failure){
                checked=new ScreenCapture.Recheck(ScreenCapture.Status.STALE,null,null,"unavailable");
            }
            final ScreenCapture.Recheck settled=checked;
            deliver(expected,()->{
                if(cancelled)return;
                if(!current()){finish(TurnTiming.Outcome.CANCELLED,"Task cancelled.");return;}
                if(settled.status!=ScreenCapture.Status.SAME || settled.frame==null || settled.binding==null ||
                        !settled.frame.window.equals(ScreenCapture.activeWindow(service)) ||
                        ScreenCapture.unsafeWindow(service,settled.frame.window)!=null){
                    finish("The result changed. Stopped.");return;
                }
                ScreenFrame.Item item=settled.frame.find(step.id);
                ScreenBinding.Anchor fresh=settled.binding.anchor(step.id);
                if(item==null || fresh==null || !item.label.equals(label) || !item.label.equals(anchor.itemLabel) ||
                        settled.binding.uniqueDraftSource(item.label)!=fresh ||
                        fresh.clickable || AgentStep.risky(item.label) || !goal.matchesEvidence(item.label)){
                    finish("The result changed. Stopped.");return;
                }
                if(goal.draftResult && resultOwner!=null && resultOwner.awaitingResult()){
                    // The source is known, but the destination still needs user review.
                    timing.finish(TurnTiming.Outcome.UNVERIFIED);
                    cancel();
                    resultOwner.resultVerified(item.label,settled.frame,settled.binding,provider,spoken);
                    return;
                }
                timing.mark(TurnTiming.Phase.VERIFIED);
                finish(TurnTiming.Outcome.SUCCESS,"On screen · "+item.label);
            });
        });
    }

    private boolean click(AccessibilityNodeInfo root,ScreenBinding.Anchor a,String window){
        if(a==null || !a.clickable || LiveRules.manual(a.targetLabel))return false;
        // Virtual views (including YouTube cards) may be absent from text search.
        // Repeat the same bounded traversal as capture and require one exact target.
        List<AccessibilityNodeInfo> found=new ArrayList<>();
        int[] remaining={500};
        try{
            collect(root,a,found,remaining,0);
            if(found.size()!=1 || remaining[0]<0 || !current() ||
                !window.equals(ScreenCapture.activeWindow(service)))return false;
            AccessibilityNodeInfo target=found.get(0);
            return target.refresh() && matches(target,a) && target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }finally{for(AccessibilityNodeInfo n:found)n.recycle();}
    }

    private void collect(AccessibilityNodeInfo n,ScreenBinding.Anchor a,List<AccessibilityNodeInfo> found,int[] remaining,int depth){
        if(--remaining[0]<0 || depth>30 || found.size()>1 || !n.isVisibleToUser() || n.isPassword() ||
            n.isEditable() || !pkg.contentEquals(String.valueOf(n.getPackageName())))return;
        if(matches(n,a))found.add(AccessibilityNodeInfo.obtain(n));
        for(int i=0;i<n.getChildCount() && remaining[0]>=0;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child==null)continue;
            try{collect(child,a,found,remaining,depth+1);}finally{child.recycle();}
        }
    }

    private boolean matches(AccessibilityNodeInfo n,ScreenBinding.Anchor a){
        if(!n.isVisibleToUser() || !n.isClickable() || !n.isEnabled() || n.isEditable() || n.isCheckable()
            || n.isPassword() || !pkg.contentEquals(String.valueOf(n.getPackageName()))
            || !a.targetRole.equals(String.valueOf(n.getClassName())))return false;
        Rect rect=new Rect();n.getBoundsInScreen(rect);
        android.util.DisplayMetrics metrics=service.getResources().getDisplayMetrics();
        if(!rect.intersect(0,0,metrics.widthPixels,metrics.heightPixels) ||
            !rect.equals(new Rect(a.tx1,a.ty1,a.tx2,a.ty2)))return false;
        if(!a.resource.isEmpty()){
            return provider!=null && Hybrid.imagesAllowed(service) && n.getChildCount()==0
                && android.text.TextUtils.isEmpty(n.getText()) && android.text.TextUtils.isEmpty(n.getContentDescription())
                && a.resource.equals(n.getViewIdResourceName())
                && a.targetLabel.equals(ScreenBinding.navigationLabel(pkg,a.resource));
        }
        CharSequence value=n.getText();
        if(value==null || value.length()==0)value=n.getContentDescription();
        if(value==null || !ScreenCapture.targetLabel(value).equals(a.targetLabel))return false;
        if((provider!=null || goal.image!=null) && (AgentStep.risky(value.toString()) ||
            (n.getContentDescription()!=null && AgentStep.risky(n.getContentDescription().toString()))))return false;
        return !value.toString().matches("(?is).*\\b(ad|sponsored|buy|subscribe|install|purchase|join|send|delete|share|pay|allow|confirm)\\b.*");
    }
}
