package com.pocketharness.live;

import java.util.UUID;

/** Only an opaque nonce crosses the activity boundary. Never restore approval from an intent. */
final class BoardHandoff {
    private static BoardHandoff pending;
    private final String token=UUID.randomUUID().toString();
    private final String title,pkg;
    private final boolean checklist;
    private final long issued,deadline;

    private BoardHandoff(String title,String pkg,boolean checklist,long now,long deadline){
        this.title=title;
        this.pkg=pkg;
        this.checklist=checklist;
        this.issued=now;
        this.deadline=deadline;
    }

    static synchronized String offer(String title,String pkg,boolean checklist,long now,long deadline){
        // A new attempt supersedes the old review, even when rejected. Never
        // rewrite a title after the user has approved its exact value.
        pending=null;
        if(title==null || !title.equals(TaskRun.cleanLabel(title)) || pkg==null || pkg.trim().isEmpty()
                || now<0 || deadline<=now)
            throw new IllegalArgumentException("Expired or incomplete review");
        pending=new BoardHandoff(title,pkg,checklist,now,Math.min(deadline,now+15000));
        return pending.token;
    }

    static synchronized void revoke(String token){
        if(pending!=null && pending.token.equals(token))pending=null;
    }

    static synchronized String claim(String token,String pkg,boolean checklist,long now,boolean unlocked){
        BoardHandoff item=pending;
        if(item==null || !item.token.equals(token))return null;
        pending=null;
        if(!unlocked || now<item.issued || now>=item.deadline || item.checklist!=checklist
                || !item.pkg.equals(pkg))return null;
        return item.title;
    }
}
