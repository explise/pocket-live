package com.pocketharness.live;

/** Incomplete speech may revoke sharing, never authorize an action. */
final class PlaybackIntent {
    static final int NONE=0, MUTE=1, OFFLINE=2, NEGATED=-1, END=3;
    // Both recognizers need the contrary phrases as well as the commands.
    static final String MUTE_PHRASES="\"stop speaking\",\"please stop speaking\",\"stop speaking please\","
        +"\"stop talking\",\"please stop talking\",\"stop talking please\","
        +"\"start speaking\",\"start talking\",\"don't stop speaking\",\"do not stop speaking\","
        +"\"don't stop talking\",\"do not stop talking\",\"never stop speaking\",\"never stop talking\"";
    static boolean narratesMute(String line){
        String words=line.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+"," ");
        return words.contains("stop speaking") || words.contains("stop talking");
    }
    static int classify(boolean complete,String words){
        if(words==null)return NONE;
        String text=words.trim().toLowerCase(java.util.Locale.ROOT);
        if(text.equals("stop sharing") || text.equals("go offline"))return OFFLINE;
        if(!complete)return NONE;
        if(text.equals("stop speaking") || text.equals("stop talking")
                || text.equals("please stop speaking") || text.equals("please stop talking")
                || text.equals("stop speaking please") || text.equals("stop talking please"))return MUTE;
        if(text.equals("stop listening") || text.equals("stop"))return END;
        if(text.contains("stop speaking") || text.contains("start speaking") || text.contains("stop sign")
                || text.contains("stop talking") || text.contains("start talking"))
            return NEGATED;
        return NONE;
    }
}
