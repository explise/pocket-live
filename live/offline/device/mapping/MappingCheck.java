package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.util.Base64;
import java.util.*;

/** Synthetic inputs only. No accessibility, contacts, screenshots, network or intent launches. */
public final class MappingCheck extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private static void require(boolean ok,String check) {
        if (!ok) throw new AssertionError(check);
    }
    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            Bitmap source = Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888);
            source.eraseColor(Color.WHITE);
            Canvas canvas = new Canvas(source);
            Paint brush = new Paint();
            int[] colors = { Color.BLUE, Color.GREEN, Color.RED };
            List<ScreenBinding.Anchor> anchors = new ArrayList<>();
            for (int i=0; i<3; i++) {
                int left = i*200+10;
                brush.setColor(colors[i]);
                canvas.drawRect(left,40,left+180,250,brush);
                anchors.add(new ScreenBinding.Anchor("n"+(i+1),"Unlabeled icon","icon","",
                    left+10,70,left+190,280,"","",0,0,0,0,false,""));
            }
            Rect window = new Rect(10,30,610,330);
            ScreenBinding safe = new ScreenBinding("t","go",1,"example / 1","d",0,100,anchors,true);
            ScreenBinding blocked = new ScreenBinding("t","go",1,"example / 1","d",0,100,anchors);
            require(WindowImage.render(source,window,blocked)==null,"blocked image");
            require(WindowImage.render(source,new Rect(0,0,300,300),safe)==null,"dimension mismatch");
            String image = WindowImage.render(source,window,safe);
            byte[] jpeg = Base64.decode(image.substring(image.indexOf(',')+1),Base64.DEFAULT);
            Bitmap decoded = BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
            require(decoded.getWidth()==600 && decoded.getHeight()==300,"image size");
            require(Color.green(decoded.getPixel(300,120))>220 && Color.red(decoded.getPixel(300,120))<30,"green region");
            for (int i=0; i<3; i++) require(Color.red(decoded.getPixel(13+i*200,29))<100,"marker offset");
            require(source.getPixel(13,29)==Color.WHITE,"source unchanged");
            require(safe.navigationTarget("Tap search icon","n2")==null,"no arbitrary click");
            String q = "C++ & Android #1";
            Intent search = PhoneActions.googleSearch(q);
            require(Intent.ACTION_VIEW.equals(search.getAction()) && q.equals(search.getData().getQueryParameter("q"))
                && "www.google.com".equals(search.getData().getHost()),"search encoding");
            Intent sms = AssistantActions.compose("sms","+1 212 555 0100","test");
            require(Intent.ACTION_SENDTO.equals(sms.getAction()) && "smsto:+12125550100".equals(sms.getDataString())
                && "test".equals(sms.getStringExtra("sms_body")),"sms compose");
            for(String kind : new String[]{"whatsapp","telegram"}) {
                Intent share = AssistantActions.compose(kind,"","test");
                require(Intent.ACTION_SEND.equals(share.getAction()) && share.getPackage()!=null
                    && "test".equals(share.getStringExtra(Intent.EXTRA_TEXT)),"chat compose");
            }
            require(YouTubePlayback.matches("Play video","Play"),"video control");
            require(YouTubePlayback.matches("Pause","Pause"),"pause control");
            for(String label:new String[]{"Play next","Play all","Playlist","Pause","Play ad",""})
                require(!YouTubePlayback.matches(label,"Play"),"unrelated control");
            out.putString("mapping","PASS");
            finish(Activity.RESULT_OK,out);
        } catch(Throwable error) {
            out.putString("mapping",error.toString());
            finish(Activity.RESULT_CANCELED,out);
        }
    }
}
