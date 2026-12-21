package com.pocketharness.live;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import android.view.WindowManager.LayoutParams;
import com.pocketharness.live.HarnessService.Node;

/** Single outlines pass through touches. Numbered choices own only their badge targets. */
final class LiveMarker {
    private final HarnessService owner;
    private final WindowManager wm;
    private View active;
    private final List<View> pins=new ArrayList<>();
    void number(List<Node> nodes,LiveStyle style,FlowCard.Choice choice,Rect panel){
        clear();
        int size=style.dp(48),dot=style.dp(30);
        int width=owner.getResources().getDisplayMetrics().widthPixels;
        int height=owner.getResources().getDisplayMetrics().heightPixels;
        List<Rect> placed=new ArrayList<>();
        for(int i=0;i<nodes.size();i++){
            Node n=nodes.get(i);
            int x=Math.min(width-size,n.x2-size),y=(n.y1+n.y2-size)/2;
            Rect bounds=new Rect(x,y,x+size,y+size);
            if(x<n.x1 || y<0 || y+size>height || Rect.intersects(panel,bounds)){clear();return;}
            for(Rect other:placed)if(Rect.intersects(bounds,other)){clear();return;}
            placed.add(bounds);
            FrameLayout pin=new FrameLayout(owner);
            TextView badge=MarkedChoices.badge(style,i);badge.setElevation(style.dp(2));
            pin.addView(badge,new FrameLayout.LayoutParams(dot,dot,Gravity.CENTER));
            pin.setContentDescription("Option "+(i+1)+", "+n.label);
            int index=i;pin.setOnClickListener(v->choice.select(index));
            LayoutParams params=new LayoutParams(size,size,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE|LayoutParams.FLAG_NOT_TOUCH_MODAL|LayoutParams.FLAG_LAYOUT_IN_SCREEN|
                LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
            params.gravity=Gravity.TOP|Gravity.LEFT;params.x=x;params.y=y;
            try{wm.addView(pin,params);}catch(RuntimeException failed){clear();return;}
            pins.add(pin);
            badge.setScaleX(.8f);badge.setScaleY(.8f);badge.setAlpha(.1f);
            badge.animate().alpha(1f).scaleX(1).scaleY(1).setStartDelay(i*35L).setDuration(155).start();
        }
    }
    void guide(List<ScreenBinding.Anchor> anchors,LiveStyle style,Rect panel){
        clear();
        int size=style.dp(28);
        android.util.DisplayMetrics screen=owner.getResources().getDisplayMetrics();
        int[][] positions=QuestionChoices.badges(anchors,screen.widthPixels,screen.heightPixels,size,
            panel.left,panel.top,panel.right,panel.bottom);
        if(positions==null)return;
        for(int i=0;i<2;i++){
            TextView pin=MarkedChoices.badge(style,i);
            pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams p=new LayoutParams(size,size,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE|LayoutParams.FLAG_NOT_TOUCHABLE|
                LayoutParams.FLAG_LAYOUT_IN_SCREEN|LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
            p.gravity=Gravity.TOP|Gravity.LEFT;
            p.x=positions[i][0];p.y=positions[i][1];
            try{wm.addView(pin,p);}catch(RuntimeException failed){clear();return;}
            pins.add(pin);
        }
    }
    int attachedCount(){
        int count=0;
        for(View pin:pins)if(pin.isAttachedToWindow())count++;
        return count;
    }
    LiveMarker(HarnessService owner) {
        this.owner=owner;
        wm=owner.getSystemService(WindowManager.class);
    }
    void clear() {
        for(View pin:pins)if(pin.isAttachedToWindow())wm.removeViewImmediate(pin);
        pins.clear();
        if (active==null) return;
        View v=active;
        active=null;
        v.animate().cancel();
        if (v.isAttachedToWindow()) wm.removeViewImmediate(v);
    }
    void show(Node n,boolean point) {
        clear();
        int unit=Math.max(1,Math.round(owner.getResources().getDisplayMetrics().density));
        int width=n.x2-n.x1, height=n.y2-n.y1;
        if (width<=0 || height<=0) return;
        View v=new View(owner);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable shape=new GradientDrawable();
        shape.setCornerRadius(Math.min(height/2f,14*unit));
        shape.setStroke(2*unit,0xff009b89);
        shape.setColor(point?0x2835eccb:0x5547e7cc);
        v.setBackground(shape);
        LayoutParams p=new LayoutParams(width,height,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE|LayoutParams.FLAG_NOT_TOUCHABLE|LayoutParams.FLAG_LAYOUT_IN_SCREEN|
            LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;
        p.x=n.x1; p.y=n.y1;
        try { wm.addView(v,p); } catch (RuntimeException unavailable) { return; }
        active=v;
        v.setAlpha(.45f);
        v.animate().alpha(1).setDuration(105).start();
        v.postDelayed(() -> {
            if (active==v) v.animate().alpha(0).setDuration(220)
                .withEndAction(() -> { if (active==v) clear(); }).start();
        },point?2900:190);
    }
}
