package com.pocketharness.live;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Decorative dial inside the alarm panel. */
final class Dawn extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader halo=new RadialGradient(60,53,57,
        new int[]{0xcbffad60,0x60ff8946,0x19ee6669,0x00ed5670},new float[]{0,.37f,.78f,1},Shader.TileMode.CLAMP);
    private final Shader sun=new LinearGradient(0,25,0,53,0xfffff1ca,0xffffa351,Shader.TileMode.CLAMP);
    private final Shader horizon=new LinearGradient(0,0,120,0,new int[]{0x00ffe7c0,0xffffdfb4,0x00ffe7c0},null,Shader.TileMode.CLAMP);
    Dawn(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    @Override protected void onDraw(Canvas canvas){
        float scale=Math.min(getWidth()/120f,getHeight()/76f);
        canvas.translate((getWidth()-120*scale)/2,0);
        canvas.scale(scale,scale);
        p.setColor(Color.WHITE);p.setShader(halo);
        canvas.drawRect(0,0,120,76,p);p.setShader(null);
        p.setStrokeCap(Paint.Cap.ROUND);
        canvas.save();canvas.rotate(-90,60,53);
        for(int i=0;i<=60;i++){
            boolean major=i%5==0;
            p.setStrokeWidth(major?1.25f:.72f);p.setColor(major?0xd6ffd7a9:0x80ffc78d);
            canvas.drawLine(60,6,60,major?13:9,p);canvas.rotate(3,60,53);
        }
        canvas.restore();
        p.setColor(Color.WHITE);p.setShader(sun);
        canvas.save();canvas.clipRect(0,0,120,53);canvas.drawCircle(60,53,24,p);canvas.restore();
        p.setShader(horizon);p.setStrokeWidth(1);canvas.drawLine(0,53,120,53,p);
        for(int i=0;i<6;i++){
            p.setAlpha(110-17*i);float half=25-i*3;
            canvas.drawLine(60-half,56+i*3,60+half,56+i*3,p);
        }
        p.setShader(null);
    }
}
