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
    private TextView response,overlay;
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
            public void onTextChanged(CharSequence s,int a,int b,int c){refresh();}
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
        root.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        TextView heading=text("Quick commands",15,MINT,true);
        heading.setPadding(dp(4),dp(14),0,dp(12));root.addView(heading);
        suggestion(root,R.drawable.ic_alarm,"Set an alarm","Choose a wake-up time","Set an alarm for 7 AM");
        suggestion(root,R.drawable.ic_timer,"Start a timer","Edit the number of minutes","Start a 10 minute timer");
        suggestion(root,R.drawable.ic_place,"Get directions","Enter a destination","Directions to ");
        suggestion(root,R.drawable.ic_search,"Search YouTube","Find a video or song","Search YouTube for ");
        TextView more=text("More commands",15,MINT,true);
        more.setGravity(Gravity.CENTER);more.setMinHeight(dp(48));more.setOnClickListener(v->examples());
        root.addView(more);
        setContentView(scroll);
        if(state!=null)input.replace(state.getString("draft",""));
        if(getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE))
            Offline.AUDIO.execute(()->{try{Offline.speech(getApplicationContext());}catch(Exception|LinkageError ignored){}});
    }
    private void examples(){
        if(busy)return;
        cancelVoice();
        String[] options={"What's my battery level?","Show my alarms","Open Wi-Fi settings","Open Bluetooth settings",
            "Open camera","Open storage","Volume up","Set volume to 40 percent","Pause music","Next song",
            "Find coffee near me","Search for the weather","Open Calculator","Open Calendar","Open browser","Open email","Open dial pad","Set a weekday alarm for 8 AM"};
        new AlertDialog.Builder(this).setTitle("Choose a command").setItems(options,(d,i)->{
            cancelVoice();input.replace(options[i]);response.setText("Tap ↑ to run.");
        }).show();
    }
    private void toggleOverlay(){
        if(busy)return;
        cancelVoice();
        if(HarnessService.live!=null){HarnessService.stopLive();overlay.setText("Float over apps");return;}
        if(!HarnessService.isEnabled()){
            new AlertDialog.Builder(this).setTitle("Control other apps")
                .setMessage("The floating bar uses Accessibility to read screen labels and tap controls. You can still use commands here without it.")
                .setPositiveButton("Open settings",(d,i)->{
                    try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                    catch(ActivityNotFoundException e){response.setText("Find Accessibility in Settings.");}
                }).setNegativeButton("Cancel",null).show();
            return;
        }
        HarnessService.startLive();moveTaskToBack(true);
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
    private void submit(){
        if(busy || speech!=null || !active || input.command().isEmpty())return;
        hideKeyboard();
        String raw=input.command().replace('’','\'');
        int token=++generation;
        busy=true;refresh();
        WORK.execute(()->{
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
            runOnUiThread(()->{
                if(token!=generation || !active)return;
                busy=false;
                String result;
                boolean clear=false;
                if(p!=null){
                    result=PhoneActions.run(this,p);
                    if(result.equals("No compatible app found.") && app!=null){
                        try{startActivity(app);result="Opening "+local.substring(5);}
                        catch(RuntimeException ignored){}
                    }
                    clear=!p.kind.equals("error") && !result.equals("No compatible app found.") && (p.clock==null || p.clock.seconds>0 || p.clock.hour>=0);
                }else if(app!=null){
                    try{startActivity(app);result="Opening "+local.substring(5);clear=true;}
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
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE)){
            response.setText("No microphone. Type a command.");return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},4);return;
        }
        hideKeyboard();response.setText("Starting microphone…");
        if(speech!=null || !active)return;
        speech=new Speech(this,new Speech.Listener(){
            public void partial(String s){input.replace(s);}
            public void status(String s){response.setText(s+" · Back to cancel");}
            public void failed(String s){cancelVoice();response.setText(s);}
            public void done(String s){cancelVoice();input.replace(s);submit();}
        });
        refresh();speech.start();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] result){
        super.onRequestPermissionsResult(code,permissions,result);
        if(code==4 && result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED)input.post(()->{if(active && input.command().isEmpty())listen();});
        else response.setText("Microphone off · Type a command");
    }
    @Override public void onBackPressed(){if(speech!=null)cancelVoice();else super.onBackPressed();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("draft",input.command());}
    @Override protected void onPause(){active=false;generation++;busy=false;cancelVoice();super.onPause();}
    @Override protected void onResume(){
        super.onResume();active=true;refresh();
        overlay.setText(HarnessService.live==null?"Float over apps":"Close floating bar");
    }
}
