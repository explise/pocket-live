package com.pocketharness.live;

import static com.pocketharness.live.PlaybackIntent.*;

public final class PlaybackIntentTest {
    public static void main(String[] args){
        assert narratesMute("Say ‘Stop talking’ to interrupt me.");
        assert narratesMute("Please STOP speaking.");
        assert !narratesMute("The next stop is downtown.");
        // If reflection tracking missed the reference, preserve a quiet
        // residual from a near-exact direct match. Keep mixed speech intact.
        short[] raw=new short[800],direct=new short[800];
        java.util.Arrays.fill(raw,(short)1000);
        java.util.Arrays.fill(direct,(short)700);
        ReplyEcho echo=new ReplyEcho();
        echo.filter(raw,raw.length,direct);
        assert raw[0]==1000;
        java.util.Arrays.fill(direct,(short)15);
        echo.filter(raw,raw.length,direct);
        assert java.util.Arrays.equals(raw,direct);
        for(String text:new String[]{"stop","stop listening","stop speaking","do not stop speaking",
                "don't stop speaking","start speaking","stop sign","stop speaking later",null})
            assert classify(false,text)==NONE;
        for(String phrase:new String[]{"stop speaking","stop talking","please stop talking","stop speaking please",
                "please stop speaking","stop talking please"}){
            assert classify(false,phrase)==NONE;
            assert classify(true,phrase)==MUTE;
            assert PlaybackIntent.MUTE_PHRASES.contains("\""+phrase+"\"");
        }
        for(String phrase:new String[]{"do not stop talking","never stop talking","don't stop speaking",
                "stop speaking later","start talking","please stop talking tomorrow"}){
            assert classify(false,phrase)==NONE;
            assert classify(true,phrase)==NEGATED;
        }
        assert classify(false,"go offline")==OFFLINE;
        assert classify(true,"stop listening")==END;
        assert classify(true,"do not stop speaking")==NEGATED;
        assert classify(true,"stop sign")==NEGATED;
        assert classify(true,"start speaking")==NEGATED;
        assert classify(true,"hello")==NONE;
        assert classify(false,"stop sharing")==OFFLINE;
        assert classify(true,"go offline")==OFFLINE;
        assert classify(true,"do not stop sharing")==NONE;
    }
}
