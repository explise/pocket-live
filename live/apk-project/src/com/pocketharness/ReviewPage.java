package com.pocketharness.live;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;

abstract class ReviewPage extends Activity {
    LiveStyle style;
    LinearLayout page;
    TextView status;
    String request;
    boolean locked(){return getSystemService(KeyguardManager.class).isKeyguardLocked();}
    boolean active(){return !isFinishing() && !isDestroyed() && !locked();}
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        request=getIntent().getStringExtra("request");
        if(request==null)request="";
        style=new LiveStyle(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView sc=new ScrollView(this);sc.setBackgroundColor(0xff15141d);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        int pad=style.dp(24);page.setPadding(pad,pad*3,pad,pad*3);
        sc.addView(page);setContentView(sc);
    }
    void header(String title,String hint){
        page.removeAllViews();
        page.addView(style.topic("Pocket Live",LiveStyle.MINT));
        TextView heading=style.label(title,28,Color.WHITE);heading.setTypeface(style.font(true));
        add(heading);status=style.label(hint,16,LiveStyle.MUTED);add(status);
    }
    void add(View v){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=style.dp(16);page.addView(v,lp);
    }
    TextView action(String title,Runnable run){
        TextView button=style.action(title);add(button);
        button.setOnClickListener(v->{if(active())run.run();});
        return button;
    }
    void cancelButton(){
        TextView b=style.label("Cancel",16,LiveStyle.MUTED);b.setGravity(Gravity.CENTER);
        b.setMinHeight(style.dp(48));b.setOnClickListener(v->finish());add(b);
    }
    EditText field(String hint,String value){
        EditText e=new EditText(this);e.setHint(hint);e.setHintTextColor(LiveStyle.MUTED);
        e.setTextColor(Color.WHITE);e.setTextSize(17);e.setText(value);e.setBackground(style.surface(0xff292733,16));
        int pad=style.dp(14);e.setPadding(pad,pad,pad,pad);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if(Build.VERSION.SDK_INT>=26)e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        add(e);return e;
    }
    void pick(Intent intent,int id){
        try{startActivityForResult(intent,id);}catch(RuntimeException blocked){status.setText("Android couldn’t open this picker.");}
    }
}
