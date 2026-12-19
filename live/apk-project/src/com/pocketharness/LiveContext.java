package com.pocketharness.live;

/** Short-lived reference to a control and the last model exchange. Never persisted. */
final class LiveContext {
    private String window="",label="",exchange="";
    private String lastTap="",lastQuestion="",lastAnswer="";
    private int left,top,right,bottom;
    private long expires;
    void clear() { window=label=exchange=lastTap=lastQuestion=lastAnswer=""; expires=0; }
    void enter(String target,long now) {
        if (target.isEmpty() || !window.equals(target) || now>=expires) clear();
        window=target;
    }
    void remember(String question,String answer,long now) {
        answered(question,answer,now);
        exchange=lastQuestion+" → "+lastAnswer;
    }
    void answered(String question,String answer,long now) {
        lastQuestion=shorten(question);
        lastAnswer=shorten(answer);
        exchange="";
        expires=now+90000;
    }
    private String shorten(String s) { return s.substring(0,Math.min(s.length(),200)); }
    String previous() { return exchange; }
    void focus(String name,int x1,int y1,int x2,int y2,long now) {
        label=name; left=x1; top=y1; right=x2; bottom=y2;
        expires=now+90000;
    }
    void tapped(String name,long now) {
        lastTap=shorten(name);
        expires=now+90000;
    }
    String recall(String text) {
        String s=text.trim().toLowerCase(java.util.Locale.ROOT).replaceFirst("[.?!]+$","");
        if (s.matches("what did i (just )?(tap|click|select)|what was my last tap"))
            return lastTap.isEmpty()?"No recent Live tap in this window.":"Last tap · "+lastTap;
        if (s.matches("what did i (just )?ask( you)?|what was my (previous|last) question"))
            return lastQuestion.isEmpty()?"No recent question in this window.":lastQuestion;
        if (s.matches("what (was your last answer|did you (just )?say)|repeat (your )?(last )?answer"))
            return lastAnswer.isEmpty()?"No recent answer in this window.":lastAnswer;
        return null;
    }
    boolean matches(String name,int x1,int y1,int x2,int y2) {
        return !label.isEmpty() && label.equals(name) && left==x1 && top==y1 && right==x2 && bottom==y2;
    }
}
