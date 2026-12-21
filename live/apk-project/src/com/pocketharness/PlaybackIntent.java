package com.pocketharness.live;

/** Incomplete speech may revoke sharing, never authorize an action. */
final class PlaybackIntent {
    static final int NONE=0, MUTE=1, OFFLINE=2, NEGATED=-1, END=3;
    static int classify(boolean complete,String words){
        if(words==null)return NONE;
        String text=words.trim().toLowerCase(java.util.Locale.ROOT);
        if(text.equals("stop sharing") || text.equals("go offline"))return OFFLINE;
        if(!complete)return NONE;
        if(text.equals("stop speaking"))return MUTE;
        if(text.equals("stop listening") || text.equals("stop"))return END;
        if(text.contains("stop speaking") || text.contains("start speaking") || text.contains("stop sign"))
            return NEGATED;
        return NONE;
    }
}
