package com.pocketharness.live;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Select the newest complete exchanges. Never trim a correction to fit. */
final class PlannerContext {
    private static final int LIMIT=3072;
    private static final Pattern PRIVATE=Pattern.compile(
        "(?iu)\\b(?:draft|compose|email|message|recipient|password|otp|approval|approved|authorize|permission|secret|bearer|screenshot|reasoning|node[ _-]?id|target[ _-]?id)\\b|[\\p{Cf}@]|https?://");
    private static boolean safe(String text){
        return text!=null && !PRIVATE.matcher(text).find()
            && !text.trim().matches("(?i)(yes|ok(?:ay)?|confirm|go ahead|approved)[.! ]*");
    }

    static boolean verifiedLookup(AppGoal goal,String label,String digest){
        return goal!=null && !goal.media && goal.image==null && !goal.draftResult
            && digest!=null && !digest.isEmpty() && safe(goal.request) && safe(label)
            && !Translation.privateText(goal.request) && TaskRun.cleanLabel(label)!=null
            && !AgentStep.risky(label) && goal.matchesEvidence(label);
    }

    static List<Map<String,String>> prior(RecentTurns turns,String scope,String digest,long now,boolean allowed){
        if(!allowed || scope==null || scope.isEmpty() || digest==null)return Collections.emptyList();
        List<Map<String,String>> available=turns.read(scope,digest,now);
        List<Map<String,String>> result=new ArrayList<>();
        for(int i=available.size()-1;i>=0;i--){
            Map<String,String> pair=available.get(i);
            if(!safe(pair.get("request")) || !safe(pair.get("answer")))break;
            result.add(0,pair);
            if(VisualJson.write(result).getBytes(StandardCharsets.UTF_8).length>LIMIT){
                result.remove(0);
                break;
            }
        }
        return result;
    }
}
