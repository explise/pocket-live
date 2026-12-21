package com.pocketharness.live;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;
import java.util.List;
import com.pocketharness.live.HarnessService.Node;

final class MarkedChoices extends ScrollView {
    private static final int MINT=0xffa4f3dc;
    final TextView title;
    final ImageButton voice;
    final int count;
    final FlowCard.Choice choose;
    MarkedChoices(Context c,LiveStyle s,String app,List<Node> rows,FlowCard.Choice choose,Runnable listen,Runnable close){
        super(c);
        this.choose=choose;count=rows.size();
        setVerticalScrollBarEnabled(false);
        LinearLayout content=new LinearLayout(c);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(s.dp(8),s.dp(5),s.dp(8),s.dp(8));addView(content);
        LinearLayout head=new LinearLayout(c);head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text=new LinearLayout(c);text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(s.dp(7),0,0,s.dp(6));
        TextView source=s.label(app,13,MINT);source.setTypeface(s.font(true));source.setSingleLine();
        text.addView(source);
        title=s.label("Which one?",23,0xfffbfcff);title.setTypeface(s.font(true));title.setLetterSpacing(-.025f);
        text.addView(title);
        head.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        voice=s.icon(R.drawable.ic_mic,"Say a number",false);voice.setColorFilter(MINT);
        voice.setOnClickListener(v->listen.run());head.addView(voice);
        ImageButton cancel=s.icon(R.drawable.ic_stop_live,"Cancel choice",false);
        cancel.setColorFilter(0xffd6d4df);cancel.setOnClickListener(v->close.run());head.addView(cancel);
        content.addView(head);
        for(int i=0;i<count;i++)addOption(content,s,i,rows.get(i).label);
    }

    MarkedChoices(Context c,LiveStyle s,QuestionChoices question,FlowCard.Choice pick){
        super(c);
        choose=pick;count=2;voice=null;
        LinearLayout content=new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(s.dp(8),s.dp(2),s.dp(8),s.dp(8));
        addView(content,new ScrollView.LayoutParams(-1,-2));
        title=s.label(question.prompt,17,0xfffafafa);
        title.setTypeface(s.font(true));
        title.setPadding(s.dp(6),0,s.dp(6),s.dp(5));
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(title);
        for(int i=0;i<count;i++)addOption(content,s,i,question.label(i));
    }

    private void addOption(LinearLayout content,LiveStyle s,int i,String name){
        LinearLayout line=new LinearLayout(getContext());line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(s.dp(12),s.dp(10),s.dp(13),s.dp(10));
        line.setMinimumHeight(s.dp(54));
        line.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44a4f3dc),s.surface(0xff363440,17),null));
        line.addView(badge(s,i),s.dp(30),s.dp(30));
        TextView label=s.label(name,16,0xfff7f6fa);
        label.setTypeface(s.font(true));label.setPadding(s.dp(12),0,0,0);
        line.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        line.setContentDescription("Option "+(i+1)+", "+name);
        line.setFocusable(true);line.setOnClickListener(v->choose.select(i));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=s.dp(6);content.addView(line,lp);
    }
    static TextView badge(LiveStyle s,int i){
        TextView b=s.label(Integer.toString(i+1),16,0xff10372f);
        b.setTypeface(s.font(true));b.setGravity(Gravity.CENTER);b.setIncludeFontPadding(false);
        android.graphics.drawable.GradientDrawable shape=s.surface(MINT,30);
        shape.setStroke(s.dp(1),0xff297868);b.setBackground(shape);
        return b;
    }
    void listening(boolean active){
        if(voice==null)return;
        title.setText(active?"Say a number":"Which one?");
        voice.setImageResource(active?R.drawable.ic_finish_voice:R.drawable.ic_mic);
        voice.setContentDescription(active?"Finish speaking":"Say a number");
    }
    @Override protected void onMeasure(int width,int height){
        super.onMeasure(width,MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().heightPixels*2/5,MeasureSpec.AT_MOST));
    }
}
