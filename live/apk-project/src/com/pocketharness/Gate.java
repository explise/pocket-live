package com.pocketharness.live;

import java.util.regex.Pattern;

/** Distinguish unsupported domains from phone requests with similar wording. */
final class Gate {
    private static final Pattern DIRECT=Pattern.compile(
        "(?i)\\b(?:flash ?light|torch|alarm|timer|wi-?fi|bluetooth|brightness|remind me|navigate|directions|calendar|pause|skip|next track|previous track|resume)\\b|^(?:please )?(?:launch|text|dial|search for|google|look up)\\b");
    static int route(String q,float[][] outputs,int count){
        if(count>1 || outputs.length!=6)return count;
        float[] scores=outputs[5];
        int top=Decoder.best(scores,0,scores.length);
        int tools=ToolSchema.names.length;
        if(top==tools+1)return count;
        if(count==1&&DIRECT.matcher(q).find())return count;
        if(top>tools+1){
            // The model has a separate index for each unsupported topic.
            // The topics end at the same decision, so combine their probabilities.
            float unsupported=0;
            for(int i=tools+2;i<scores.length;i++)unsupported+=scores[i];
            return unsupported>=0.52f?0:count;
        }
        if(top==tools)return count;
        if(count==1){
            int previous=Decoder.best(outputs[0],0,tools);
            if(previous==top||scores[top]<0.85f)return count;
            if(ToolSchema.names[previous].equals("media_control"))return count;
        }
        switch(ToolSchema.names[top]){
            case "set_alarm":case "cancel_alarm":case "set_volume":
                if(count==0)return 0;
                break;
            case "play_music":case "get_weather":case "web_search":
                if(count==0 && scores[top]<0.7f)return 0;
                break;
            default:return count;
        }
        outputs[0][top]=Float.POSITIVE_INFINITY;
        return 1;
    }
}
