package com.pocketharness.live;

import static com.pocketharness.live.PlaybackIntent.*;

public final class PlaybackIntentTest {
    public static void main(String[] args){
        for(String text:new String[]{"stop","stop listening","stop speaking","do not stop speaking",
                "don't stop speaking","start speaking","stop sign","stop speaking later",null})
            assert classify(false,text)==NONE;
        assert classify(true,"stop speaking")==MUTE;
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
