package com.pocketharness.live;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Build;
import android.view.Gravity;
import android.widget.*;

final class LiveStyle {
    static final int PANEL=0xff1c1a26, INK=0xff181724, MUTED=0xffccc9da;
    static final int MINT=0xffabf5df, LILAC=0xffc6beff, AMBER=0xffffda99, CORAL=0xffffacaa;
    private final Context context;
    LiveStyle(Context c) { context=c; }
    int dp(int n) { return Math.round(n*context.getResources().getDisplayMetrics().density); }
    GradientDrawable surface(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    Drawable accent() {
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xffcaffeb,0xff84ffd2});
        fill.setCornerRadius(dp(24));
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33113837),fill,null);
    }
    Typeface font(boolean strong) {
        if (Build.VERSION.SDK_INT>=26) return context.getResources().getFont(strong?R.font.strong:R.font.body);
        return strong?Typeface.DEFAULT_BOLD:Typeface.DEFAULT;
    }
    TextView label(String text,int size,int color) {
        TextView v=new TextView(context);
        v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setTypeface(font(false));
        return v;
    }
    TextView topic(String text,int accent){
        TextView label=label(text,14,MUTED);
        label.setTypeface(font(true));
        Drawable mark=context.getDrawable(R.drawable.ic_live).mutate();
        mark.setTint(accent);
        mark.setBounds(0,0,dp(24),dp(24));
        label.setCompoundDrawablesRelative(mark,null,null,null);
        label.setCompoundDrawablePadding(dp(8));
        label.setGravity(Gravity.CENTER_VERTICAL);
        return label;
    }
    TextView action(String text) {
        TextView v=label(text,15,INK);
        v.setGravity(Gravity.CENTER); v.setMinHeight(dp(48)); v.setTypeface(font(true));
        v.setBackground(accent()); v.setPadding(dp(20),0,dp(20),0);
        return v;
    }
    ImageButton icon(int drawable,String description,boolean filled) {
        ImageButton b=new ImageButton(context);
        b.setImageResource(drawable); b.setColorFilter(0xffffffff);
        b.setContentDescription(description);
        b.setBackground(surface(filled?0xff303132:0x00000000,24));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        return b;
    }
}
