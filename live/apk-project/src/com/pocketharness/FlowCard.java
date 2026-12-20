package com.pocketharness.live;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.List;

final class FlowCard extends ScrollView {
    interface Choice {void select(int index);}
    private final LiveStyle style;
    private final TextView cue;
    void cue(String text){
        cue.setText(text);
        cue.setVisibility(VISIBLE);
    }
    FlowCard(Context c,LiveStyle s,String tag,String title,String sub,List<String> choices,Runnable dismiss,Choice listener){
        this(c,s,tag,title,sub,choices,null,dismiss,listener);
    }
    FlowCard(Context c,LiveStyle s,String tag,String title,String sub,List<String> choices,List<String> details,Runnable dismiss,Choice listener){
        super(c);style=s;
        LinearLayout group=new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(s.dp(13),s.dp(9),s.dp(13),s.dp(11));
        addView(group);
        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas canvas){
                canvas.translate(getWidth()/2f,getHeight()/2f);float r=getWidth()/28f;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(r*1.05f);
                for(int i=0;i<26;i++){
                    p.setColor(Color.HSVToColor(new float[]{(345+(float)Math.cos(i*.242)*54+360)%360,.51f,1f}));
                    canvas.drawOval(-5*r,-13*r,5*r,3*r,p);canvas.rotate(360f/26);
                }
            }
        },s.dp(28),s.dp(28));
        TextView topic=s.label(tag,14,0xffffdecb);topic.setPadding(s.dp(8),0,0,0);
        header.addView(topic,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton close=s.icon(R.drawable.ic_stop_live,choices.isEmpty()?"Cancel task":"Close panel",false);
        close.setOnClickListener(v->dismiss.run());
        close.setColorFilter(0xffddd9e4);
        header.addView(close);
        group.addView(header);
        cue=s.label("",14,0xffa5efdd);
        cue.setPadding(0,s.dp(4),0,s.dp(5));
        cue.setVisibility(GONE);group.addView(cue);
        boolean time=title.matches("[0-9]{1,2}:[0-9]{2} [AP]M") && choices.size()>0;
        boolean wide=getResources().getConfiguration().screenWidthDp>=360 && getResources().getConfiguration().fontScale<=1.12f;
        TextView heading=s.label(title,time?46:25,Color.WHITE);
        heading.setTypeface(s.font(true));heading.setLetterSpacing(-.034f);
        heading.setPadding(0,s.dp(5),0,s.dp(4));if(time){
            android.text.SpannableString display=new android.text.SpannableString(title);
            display.setSpan(new android.text.style.RelativeSizeSpan(.48f),title.length()-3,title.length(),0);
            heading.setText(display);
            heading.setTypeface(s.font(false));heading.setLetterSpacing(-.045f);
            LinearLayout timeRow=new LinearLayout(c);
            timeRow.setGravity(Gravity.CENTER_VERTICAL);
            timeRow.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
            if(wide)timeRow.addView(new Dawn(c),s.dp(108),s.dp(72));
            group.addView(timeRow);
        }else group.addView(heading);
        TextView body=s.label(sub,15,0xffcdcbd9);body.setLineSpacing(s.dp(2),1);group.addView(body);
        if(choices.isEmpty()){
            ProgressBar bar=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(true);
            bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xffffc49c));
            group.addView(bar,-1,s.dp(24));
        }
        LinearLayout pair=null;
        if(time && wide && choices.size()==2){
            pair=new LinearLayout(c);
            pair.setPadding(0,s.dp(16),0,0);
            group.addView(pair,-1,-2);
        }
        for(int i=0;i<choices.size();i++){
            int index=i;
            if(details!=null){
                LinearLayout item=new LinearLayout(c);
                item.setOrientation(LinearLayout.HORIZONTAL);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setMinimumHeight(s.dp(56));
                item.setPadding(s.dp(16),s.dp(11),s.dp(14),s.dp(11));
                item.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x40ffe7ce),
                    s.surface(0xff393744,18),null));
                LinearLayout copy=new LinearLayout(c);
                copy.setOrientation(LinearLayout.VERTICAL);
                TextView main=s.label(choices.get(i),16,0xfff9f6ff);
                main.setTypeface(s.font(true));copy.addView(main);
                if(!details.get(i).isEmpty()){
                    TextView note=s.label(details.get(i),13,0xffcecbd9);
                    note.setPadding(0,s.dp(2),0,0);
                    copy.addView(note);
                }
                item.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
                item.addView(new View(c){
                    final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
                    protected void onDraw(Canvas canvas){
                        pen.setStyle(Paint.Style.STROKE);pen.setColor(0xffffdecb);
                        pen.setStrokeWidth(s.dp(2));pen.setStrokeCap(Paint.Cap.ROUND);
                        canvas.translate(getWidth()/2f,getHeight()/2f);
                        canvas.drawLine(-s.dp(2),-s.dp(5),s.dp(3),0,pen);
                        canvas.drawLine(s.dp(3),0,-s.dp(2),s.dp(5),pen);
                    }
                },s.dp(20),s.dp(24));
                item.setOnClickListener(v->listener.select(index));
                item.setFocusable(true);
                LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
                rowParams.topMargin=s.dp(i==0?13:7);group.addView(item,rowParams);continue;
            }
            TextView action=s.action(choices.get(i));
            boolean accent=choices.size()==1 || time && i==0;
            action.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x35a593cf),
                s.surface(accent?0xffffefe1:0xff393744,accent?25:18),null));
            action.setTextColor(accent?0xff26222a:0xfffaf8ff);
            action.setOnClickListener(v->listener.select(index));
            if(pair!=null){
                LinearLayout.LayoutParams button=new LinearLayout.LayoutParams(0,-2,1);
                action.setPadding(s.dp(6),0,s.dp(6),0);
                if(i==0)button.leftMargin=s.dp(8);
                pair.addView(action,0,button);
                continue;
            }
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.topMargin=s.dp(i==0?17:9);group.addView(action,lp);
        }
    }
    @Override protected void onMeasure(int w,int h){
        super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.min(style.dp(340),getResources().getDisplayMetrics().heightPixels/2),MeasureSpec.AT_MOST));
    }
}
