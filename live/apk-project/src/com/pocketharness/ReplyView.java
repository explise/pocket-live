package com.pocketharness.live;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** A bounded renderer inside the existing accessibility window. */
final class ReplyView extends ScrollView {
    interface Draft { void edit(String text); }
    private final LiveStyle style;
    ReplyView(Context context,LiveStyle s,LiveReply reply,Draft draft){
        super(context);
        style=s;
        setVerticalScrollBarEnabled(false);
        LinearLayout content=new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(s.dp(14),s.dp(8),s.dp(14),s.dp(8));
        addView(content);
        TextView tag=s.topic(reply.topic,reply.topic.equals("DeepSeek")?LiveStyle.LILAC:LiveStyle.MINT);
        tag.setTypeface(s.font(true));
        content.addView(tag);
        boolean conversation=reply.topic.equals("DeepSeek") && reply.title.equals("Answer");
        TextView title=s.label(conversation?reply.body:reply.title,24,Color.WHITE);
        if(conversation && reply.body.length()>100)title.setVisibility(GONE);
        title.setTypeface(s.font(true));
        title.setLetterSpacing(-.026f);
        title.setPadding(0,s.dp(9),0,s.dp(4));
        if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        content.addView(title);
        if(reply.progress>=0){
            ProgressBar bar=new ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);bar.setProgress(reply.progress);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffa7f2dc));
            bar.setContentDescription("Battery level");
            content.addView(bar,new LinearLayout.LayoutParams(-1,s.dp(18)));
        }
        TextView body=s.label(reply.body,16,conversation?Color.WHITE:LiveStyle.MUTED);
        body.setLineSpacing(s.dp(3),1);
        body.setTextIsSelectable(false);
        if(conversation)body.setPadding(0,s.dp(10),0,s.dp(4));
        if(!conversation || title.getVisibility()==GONE)content.addView(body);
        if(reply.suggestions.length==0)return;
        HorizontalScrollView strip=new HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setPadding(0,s.dp(12),0,0);
        LinearLayout actions=new LinearLayout(context);
        strip.addView(actions);
        content.addView(strip);
        boolean primary=true;
        for(String value:reply.suggestions){
            String label=value.replaceFirst("^Start a (\\d+) minute timer$","$1 min")
                    .replaceFirst("^Set an alarm for ","").replaceFirst("^Highlight ","");
            if(reply.topic.equals("Suggestion")){
                label=value.startsWith("Search for ")?"Edit web search":
                    value.startsWith("Play music for ")?"Edit music search":"Edit command";
            }
            TextView chip=s.label(label,15,primary?LiveStyle.INK:Color.WHITE);
            chip.setGravity(Gravity.CENTER);chip.setTypeface(s.font(true));
            chip.setMinimumHeight(s.dp(48));chip.setMinWidth(s.dp(66));
            chip.setMaxWidth(s.dp(220));chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setPadding(s.dp(14),0,s.dp(14),0);
            GradientDrawable surface=s.surface(primary?LiveStyle.MINT:0xff393745,24);
            primary=false;
            chip.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3353e9cf),surface,null));
            chip.setContentDescription("Edit command: "+value);
            chip.setOnClickListener(v -> draft.edit(value));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
            lp.rightMargin=s.dp(7);
            actions.addView(chip,lp);
        }
    }
    @Override protected void onMeasure(int w,int h){
        int max=Math.min(style.dp(300),getResources().getDisplayMetrics().heightPixels/2);
        super.onMeasure(w,MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST));
    }
}
