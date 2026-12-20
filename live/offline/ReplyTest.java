package com.pocketharness.live;
import java.io.FileInputStream;
public class ReplyTest {
    public static void main(String[] args)throws Exception {
        ReplyModel model=new ReplyModel(new FileInputStream("apk-project/assets/replies.bin"));
        for(String line:new String[]{"timer:Set a timer","alarm:Wake me up","power:What's my battery level?","help:What can you do?","media:Show media controls","controls:What can I tap?","other:Open Clock","other:Tap Timer","other:Do not set an alarm","other:Start a five minute timer","other:Set an alarm at 7 am","other:Go back"}) {
            String[] test=line.split(":");
            String category=model.choose(test[1]);
            if (!test[0].equals(category)) throw new AssertionError(line+" -> "+category);
        }
        System.out.println("Reply routing passed");
    }
}
