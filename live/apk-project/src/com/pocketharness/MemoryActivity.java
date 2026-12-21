package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MemoryActivity extends Activity {
    private static final int MINT=0xffa5efdd, DIM=0xffb9c5c6;
    private LiveStyle style;
    private LinearLayout list;
    static void open(Context c){
        if(DeviceMemory.locked(c))return;
        Intent i=new Intent(c,MemoryActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if(!(c instanceof Activity))i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{c.startActivity(i);}catch(ActivityNotFoundException|SecurityException blocked){
            Toast.makeText(c,"Open Memory from Pocket Live.",Toast.LENGTH_SHORT).show();
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        style=new LiveStyle(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xff101314);
        if(android.os.Build.VERSION.SDK_INT>=30){
            scroll.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets bars=insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
        }
        list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        int edge=Math.max(dp(20),(getResources().getDisplayMetrics().widthPixels-dp(510))/2);
        list.setPadding(edge,dp(16),edge,dp(32));
        scroll.addView(list);
        setContentView(scroll);
    }
    @Override protected void onResume(){super.onResume();render();}
    private int dp(int n){return style.dp(n);}
    private TextView label(String text,int size,int color,boolean bold){
        TextView v=style.label(text,size,color);
        v.setTypeface(style.font(bold));v.setLineSpacing(dp(3),1);
        return v;
    }
    private TextView button(String text,int color,View.OnClickListener onClick){
        TextView v=label(text,15,color,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));
        v.setPadding(dp(10),0,dp(10),0);v.setOnClickListener(onClick);return v;
    }
    private void render(){
        if(DeviceMemory.locked(this)){finish();return;}
        Map<String,String> entries=DeviceMemory.snapshot(this);
        list.removeAllViews();
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label("Memory",29,Color.WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(button("Done",MINT,v->finish()));
        list.addView(head);
        if(entries==null){
            list.addView(label(DeviceMemory.UNAVAILABLE,16,DIM,false));
            list.addView(button("Try again",MINT,v->render()));
            return;
        }
        TextView intro=label(entries.size()+" of "+MemoryBook.LIMIT+" saved on this device",14,DIM,false);
        intro.setPadding(0,0,0,dp(18));list.addView(intro);
        LinearLayout hint=new LinearLayout(this);hint.setOrientation(LinearLayout.VERTICAL);
        hint.setBackground(style.surface(0xff1a302c,20));hint.setPadding(dp(18),dp(16),dp(18),dp(16));
        hint.addView(label("Try saying",14,MINT,true));
        TextView example=label("“Remember that my project is Atlas”",17,Color.WHITE,false);
        example.setPadding(0,dp(6),0,dp(6));hint.addView(example);
        hint.addView(label("Ask “What is my project?” or say “Forget my project”.",14,DIM,false));
        list.addView(hint);
        for(boolean profile:new boolean[]{true,false}){
            boolean first=true;
            for(Map.Entry<String,String> item:entries.entrySet()){
                String key=item.getKey(),value=item.getValue();
                if(profile!=MemoryBook.profile(key))continue;
                if(first){
                    TextView title=label(profile?"About you":"Notes & facts",16,MINT,true);
                    title.setPadding(0,dp(26),0,dp(10));list.addView(title);first=false;
                }
                LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(16),dp(14),dp(12),0);card.setBackground(style.surface(0xff1d2223,18));
                card.addView(label(key,14,DIM,true));card.addView(label(value,18,Color.WHITE,false));
                LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.END);
                TextView edit=button("Edit",MINT,v->edit(key,value));
                edit.setContentDescription("Edit "+key);
                actions.addView(edit);
                TextView forget=button("Forget",0xffffb6a6,v->confirm(key));
                forget.setContentDescription("Forget "+key);actions.addView(forget);card.addView(actions);
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
                params.bottomMargin=dp(8);list.addView(card,params);
            }
        }
        TextView privacy=label("Encrypted on this device. Memories stay separate from cloud prompts. Temporary screen selections expire on their own.",13,DIM,false);
        privacy.setPadding(0,dp(18),0,dp(12));list.addView(privacy);
        if(!entries.isEmpty())list.addView(button("Clear saved memories",0xffffb6a6,v->confirm(null)));
    }
    private AlertDialog.Builder dialog(){
        return new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert).setNegativeButton("Cancel",null);
    }
    private void show(AlertDialog d){
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
    }
    private void confirm(String key){
        show(dialog().setTitle(key==null?"Clear all saved memories?":"Forget “"+key+"”?")
            .setMessage("This cannot be undone. Your whiteboards will stay untouched.")
            .setPositiveButton("Forget",(d,w)->{
                boolean ok=key==null?DeviceMemory.clear(this)
                    :!DeviceMemory.UNAVAILABLE.equals(DeviceMemory.write(this,
                        new MemoryBook.Request(MemoryBook.Kind.DELETE,key,"")).text);
                if(!ok)Toast.makeText(this,DeviceMemory.UNAVAILABLE,Toast.LENGTH_LONG).show();
                render();
            }).create());
    }
    private void edit(String key,String value){
        EditText field=new EditText(this);field.setSaveEnabled(false);field.setText(value);field.selectAll();
        field.setSingleLine();field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if(android.os.Build.VERSION.SDK_INT>=26)field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog d=dialog().setTitle(key).setView(field).setPositiveButton("Save",null).create();
        show(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String next=field.getText().toString().trim();
            MemoryBook.Result reply=DeviceMemory.write(this,new MemoryBook.Request(MemoryBook.Kind.SAVE,key,next));
            Map<String,String> current=DeviceMemory.snapshot(this);
            if(current==null || !next.equals(current.get(key))){field.setError(reply.text);return;}
            d.dismiss();render();
        });
    }
}
