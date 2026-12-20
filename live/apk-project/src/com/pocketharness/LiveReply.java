package com.pocketharness.live;

import android.os.BatteryManager;
import android.content.Context;
import java.util.*;
import java.io.IOException;

/** Local response schema. Generated content is always inert text. */
final class LiveReply {
    final String title, body, topic;
    final String[] suggestions;
    final int progress;
    private static ReplyModel model;
    LiveReply(String tag,String heading,String detail,int amount,String... drafts) {
        topic=tag;title=heading;body=detail;progress=amount;suggestions=drafts;
    }
    static LiveReply infer(Context ctx,String text) {
        if(PlanCard.requested(text))return PlanCard.infer(ctx,text);
        if(LiveRules.cancelled(text))return null;
        String q=text.trim();
        String kind;
        try {
            if(model==null)model=new ReplyModel(ctx.getAssets().open("replies.bin"));
            kind=model.choose(q);
        } catch(IOException e) { return null; }
        switch(kind) {
            case "power":
                BatteryManager b=ctx.getSystemService(BatteryManager.class);
                if(b==null)return null;
                int level=b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if(level<0 || level>100)return null;
                return new LiveReply("Battery",level+"% remaining",b.isCharging()?"Charging now":"Using battery power",level,"Open Settings");
            case "alarm":
                return new LiveReply("Alarm","What time should I wake you?","Pick a starting time or tell me one.",-1,
                    "Set an alarm for 7 AM","Set an alarm for 8 AM");
            case "timer":
                return new LiveReply("Timer","How long do you need?","Choose a duration or tell me one.",-1,
                    "Start a 5 minute timer","Start a 15 minute timer","Start a 30 minute timer");
            case "media":
                return new LiveReply("Playback","What would you like to hear?","Choose a command to edit.",-1,
                    "Pause music","Next song","Resume music");
            case "help":
                return new LiveReply("Quick start","How can I help?","Try one of these, or ask about this screen.",-1,
                    "Check my battery","What can I tap?","Set a timer");
            default:return null;
        }
    }
}
