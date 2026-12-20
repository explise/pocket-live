package com.pocketharness.live;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Private entry for runtime calendar access and for phones without the overlay enabled. */
public class EventActivity extends Activity implements CalendarAlarm.Host {
    private EventPlan plan;
    private FrameLayout frame;
    private boolean running;
    static void launch(Context c,String request){
        if(CalendarAlarm.allowed(c) && HarnessService.isEnabled()){
            if(HarnessService.live==null)HarnessService.startLive();
            if(HarnessService.live!=null){
                HarnessService.live.event(request);return;
            }
        }
        Intent intent=new Intent(c,EventActivity.class).putExtra("request",request);
        if(!(c instanceof Activity))intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(intent);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        plan=EventPlan.parse(getIntent().getStringExtra("request"));
        if(plan==null || state!=null){finish();return;}
        LiveStyle s=new LiveStyle(this);
        Window window=getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new ColorDrawable(0));
        frame=new FrameLayout(this);
        frame.setPadding(s.dp(12),s.dp(8),s.dp(12),s.dp(10));
        frame.setBackground(s.surface(0xff252330,30));
        setContentView(frame);
        window.setLayout(Math.min(s.dp(440),getResources().getDisplayMetrics().widthPixels-s.dp(24)),-2);
        if(CalendarAlarm.allowed(this))start();
        else requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR},13);
    }
    private void start(){
        if(HarnessService.isEnabled()){
            EventActivity.launch(this,getIntent().getStringExtra("request"));
            finish();return;
        }
        running=true;new CalendarAlarm(this,this,plan).start();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(code,permissions,grants);
        if(code!=13)return;
        if(CalendarAlarm.allowed(this))start();
        else{Toast.makeText(this,"Calendar access is off. No alarm set.",Toast.LENGTH_LONG).show();finish();}
    }
    @Override public boolean current(){return running && !isFinishing() && !isDestroyed();}
    @Override public void close(){running=false;finish();}
    @Override public void display(FlowCard view){frame.removeAllViews();frame.addView(view);}
}
