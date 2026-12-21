package com.pocketharness.live;

/** Pure Java verification of a visible destination claim. */
final class Postcondition {
    enum Verdict { VERIFIED, PENDING, FAILED, AMBIGUOUS }

    static Verdict destination(ScreenBinding before,ScreenBinding after,String target){
        if(before==null || after==null || !before.provider.equals(after.provider) || before.consentRevision!=after.consentRevision || target==null || target.trim().isEmpty())return Verdict.FAILED;
        boolean sameWindow= before.window.equals(after.window);
        if(sameWindow && before.digest.equals(after.digest))return Verdict.PENDING;
        int all=matches(after,target,false);
        for(ScreenBinding.Anchor a:after.anchors)
            if(a.itemLabel.equalsIgnoreCase(target) && (a.itemRole.matches("icon|region|search|switch|photo")
                    || AgentStep.risky(a.itemLabel)))return Verdict.AMBIGUOUS;
        int unique=matches(after,target,true);
        int prior=sameWindow?matches(before,target,true):0;
        if(all==0)return Verdict.FAILED;
        if(all>1 || unique!=1 || prior>0)return Verdict.AMBIGUOUS;
        return Verdict.VERIFIED;
    }

    private static int matches(ScreenBinding screen,String target,boolean nonClickable){
        if(screen==null)return 0;
        int count=0;
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!a.itemLabel.equalsIgnoreCase(target))continue;
            if(nonClickable && a.clickable)continue;
            count++;
        }
        return count;
    }
}
