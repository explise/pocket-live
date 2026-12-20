package com.pocketharness.live;

/** Pure transition logic. System UI contents and the user's answer are never inputs. */
final class PermissionWait {
    enum Step { NORMAL, WAIT, RESUME, STOP }
    private long limit=-1,blankUntil=-1;
    private boolean waiting,ended;
    Step check(String window,String app,long now,boolean initial){
        if(ended)return Step.STOP;
        boolean controller=window.startsWith("com.android.permissioncontroller / ") ||
            window.startsWith("com.google.android.permissioncontroller / ");
        if(!waiting && !controller)return Step.NORMAL;
        if(!initial || (limit>=0 && now>=limit))return stop();
        if(controller){
            if(limit<0)limit=now+25000;
            waiting=true;
            blankUntil=now+900;
            return Step.WAIT;
        }
        if(window.isEmpty() && now<blankUntil)return Step.WAIT;
        if(!window.startsWith(app+" / ") || LiveRules.systemPrompt(window))return stop();
        waiting=false;
        return Step.RESUME;
    }
    private Step stop(){ended=true;return Step.STOP;}
}
