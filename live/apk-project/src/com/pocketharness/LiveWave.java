package com.pocketharness.live;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Render the home illustration once per size, with no idle animation loop. */
final class LiveWave extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] ribbons=new Path[23];
    private Shader light,gradient;
    LiveWave(Context context) { super(context); }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (w==0 || h==0) return;
        light=new RadialGradient(w*.52f,h*.5f,w*.42f,0x3032cab5,0x000c887b,Shader.TileMode.CLAMP);
        Matrix squash=new Matrix();
        squash.setScale(1f,h/(w*.86f),w*.52f,h*.5f);
        light.setLocalMatrix(squash);
        gradient=new LinearGradient(0,0,w,0,new int[]{0x007bc9fc,0xff6fa6fc,0xffd0fff6,0xff61eac4,0x004dd6b5},
                new float[]{0,.25f,.49f,.75f,1},Shader.TileMode.CLAMP);
        for (int i=0;i<ribbons.length;i++) {
            Path line=ribbons[i]=new Path();
            double t=i/22.0;
            for (int j=0;j<=160;j++) {
                double x=j/160.0, envelope=Math.exp(-16*(x-.5)*(x-.5));
                double wave=Math.sin(x*16+t*3.5)*(.22+.13*Math.cos(t*5))+.09*Math.cos(26*x-t*4);
                float y=(float)(h*(.5+wave*envelope));
                if (j==0) line.moveTo(0,y); else line.lineTo(w*j/160f,y);
            }
        }
    }
    @Override protected void onDraw(Canvas canvas) {
        ink.setShader(light); ink.setAlpha(255); ink.setStyle(Paint.Style.FILL);
        canvas.drawRect(0,0,getWidth(),getHeight(),ink);
        ink.setShader(gradient); ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(getResources().getDisplayMetrics().density*.8f);
        for (int i=0;i<ribbons.length;i++) {
            ink.setAlpha(i%6==0?210:94);
            canvas.drawPath(ribbons[i],ink);
        }
    }
}
