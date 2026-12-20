package com.pocketharness.live;
import java.util.Locale;

/** One final spoken reply can only operate the visible action it was requested for. */
enum Decision {
    SHARE("Share with DeepSeek"), OPEN("Open the draft");
    enum Reply { ACCEPT, CANCEL, UNKNOWN }
    final String phrase;
    Decision(String phrase){this.phrase=phrase;}
    Reply parse(String words){
        String s=words==null?"":words.trim().toLowerCase(Locale.US).replaceFirst("[.!]$","").replaceAll(" +"," ");
        if(s.matches("no|no thanks|cancel|never mind|stop|stop listening|don't|do not|(?:don't|do not) (?:share|open).*"))
            return Reply.CANCEL;
        if(s.equals(phrase.toLowerCase(Locale.US)) || (this==SHARE && s.equals("share with deep seek")))
            return Reply.ACCEPT;
        return Reply.UNKNOWN;
    }
}
