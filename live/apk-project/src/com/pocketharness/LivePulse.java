package com.pocketharness.live;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;

/** Decorative meter. State is announced by the adjacent label, never frame by frame. */
final class LivePulse extends View {
    enum Mode { OFF, INPUT, OUTPUT, WORK }
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private Mode mode=Mode.OFF;
    private long start, sampleTime;
    private float level, peak;

    LivePulse(Context context){
        super(context);
        density=getResources().getDisplayMetrics().density;
        ink.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
    }
    static boolean motion(Context c){
        if(Build.VERSION.SDK_INT>=26)return ValueAnimator.areAnimatorsEnabled();
        return Settings.Global.getFloat(c.getContentResolver(),Settings.Global.ANIMATOR_DURATION_SCALE,1)>0;
    }
    void mode(Mode next){
        if(mode==next)return;
        mode=next;
        peak=level=0;
        start=SystemClock.uptimeMillis();
        setVisibility(next==Mode.OFF?GONE:VISIBLE);
        invalidate();
    }
    void level(float value){
        if(mode!=Mode.INPUT)return;
        sampleTime=SystemClock.uptimeMillis();
        peak=Math.max(0,Math.min(1,value));
        postInvalidateOnAnimation();
    }
    @Override protected void onDraw(Canvas canvas){
        if(mode==Mode.OFF)return;
        long now=SystemClock.uptimeMillis();
        boolean moving=motion(getContext());
        float t=moving?(now-start)*.001f:0;
        float cx=getWidth()*.5f,cy=getHeight()*.5f;
        ink.setColor(mode==Mode.OUTPUT?LiveStyle.LILAC:LiveStyle.MINT);
        if(mode==Mode.WORK){
            ink.setStrokeWidth(3*density);
            float r=Math.min(60*density,cx*.65f);
            ink.setAlpha(50);
            canvas.drawLine(cx-r,cy,cx+r,cy,ink);
            ink.setAlpha(255);
            float x=(float)Math.sin(t*4)*r*.72f;
            canvas.drawLine(cx+x-r*.28f,cy,cx+x+r*.28f,cy,ink);
        }else{
            float target=now-sampleTime<160?peak:0;
            level+=(target-level)*(target>level?.56f:.17f);
            float step=Math.min(4.6f*density,cx/16);
            ink.setStrokeWidth(step*.58f);
            for(int i=-15;i<=15;i++){
                float envelope=1-i*i/256f;
                float wave=(float)Math.sin(i*.5f-t*6);
                float amplitude=mode==Mode.OUTPUT?.52f+.4f*wave:
                    level*(.5f+.5f*(float)Math.pow(Math.sin(i*1.17f+t*12),2));
                float h=density*(.45f+envelope*(1+10*amplitude));
                canvas.drawLine(cx+i*step,cy-h,cx+i*step,cy+h,ink);
            }
        }
        if(moving && isShown() && (mode!=Mode.INPUT || level>.01f))postInvalidateOnAnimation();
    }
}
