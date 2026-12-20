package com.pocketharness.live;

import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;

/** Translation and outgoing preview share one native, scrollable accessibility panel. */
final class ChatCard extends ScrollView {
    interface Listener {
        void close();
        void use(String draft,boolean insert);
        void changed();
    }
    private final LiveStyle style;
    private final Translation data;
    private final Listener listener;
    final ChatSelection source;
    private final LinearLayout content;
    private int index=-1;
    ChatCard(HarnessService context,LiveStyle style,Translation data,ChatSelection source,Listener listener){
        super(context);
        this.style=style;this.data=data;this.source=source;this.listener=listener;
        content=new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(style.dp(14),0,style.dp(12),style.dp(12));
        addView(content);
        render();
    }
    private void text(String value,int size,int color,boolean strong){
        TextView label=style.label(value,size,color);
        label.setTypeface(style.font(strong));
        label.setPadding(0,style.dp(4),0,style.dp(8));
        label.setLineSpacing(style.dp(2),1);
        content.addView(label);
    }
    private void render(){
        content.removeAllViews();
        LinearLayout header=new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        String topic=index<0?data.language+" → English":"English → "+data.language;
        header.addView(style.topic(topic,LiveStyle.MINT),new LinearLayout.LayoutParams(0,-2,1));
        ImageButton close=style.icon(R.drawable.ic_stop_live,"Dismiss translation",false);
        close.setOnClickListener(v->listener.close());header.addView(close);
        content.addView(header);
        if(index<0){
            text(data.english,24,Color.WHITE,true);
            text("Suggested replies",14,LiveStyle.LILAC,true);
            for(int i=0;i<data.meanings.size();i++){
                int choice=i;
                android.view.View line=new android.view.View(getContext());
                line.setBackgroundColor(0x30ffffff);
                content.addView(line,new LinearLayout.LayoutParams(-1,style.dp(1)));
                TextView reply=style.label(data.meanings.get(i),16,Color.WHITE);
                reply.setPadding(0,style.dp(10),0,style.dp(10));
                reply.setMinHeight(style.dp(52));reply.setGravity(Gravity.CENTER_VERTICAL);
                reply.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,R.drawable.ic_reply_next,0);
                reply.setCompoundDrawablePadding(style.dp(8));
                reply.setOnClickListener(v->choose(choice));
                content.addView(reply);
            }
        }else{
            text(data.meanings.get(index),16,LiveStyle.MUTED,false);
            text(data.drafts.get(index),24,Color.WHITE,true);
            LinearLayout actions=new LinearLayout(getContext());
            actions.setPadding(0,style.dp(10),0,0);
            TextView apply=style.action(source.insertable()?"Insert draft":"Copy draft");
            apply.setOnClickListener(v->listener.use(data.drafts.get(index),source.insertable()));
            TextView back=style.action("Other replies");
            back.setBackground(style.surface(0xff393745,24));back.setTextColor(Color.WHITE);
            back.setOnClickListener(v->choose(-1));
            for(TextView button:new TextView[]{apply,back}){
                button.setPadding(style.dp(8),0,style.dp(8),0);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                if(button==back)lp.leftMargin=style.dp(8);
                actions.addView(button,lp);
            }
            content.addView(actions);
        }
        scrollTo(0,0);
    }
    private void choose(int choice){
        index=choice;render();listener.changed();
        announceForAccessibility(choice<0?"Suggested replies":data.drafts.get(choice));
    }
    boolean answer(String text){
        String reply=text.trim().replaceFirst("[.!?]+$","");
        if(index>=0 && reply.equalsIgnoreCase("other replies")){choose(-1);return true;}
        if(index>=0 && reply.equalsIgnoreCase(source.insertable()?"insert draft":"copy draft")){
            listener.use(data.drafts.get(index),source.insertable());return true;
        }
        int choice=Ordinal.index(reply,data.meanings.size());
        if(index<0 && choice>=0){choose(choice);return true;}
        return false;
    }
    @Override protected void onMeasure(int w,int h){
        int max=Math.min(style.dp(370),getResources().getDisplayMetrics().heightPixels/2);
        super.onMeasure(w,MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST));
    }
}
