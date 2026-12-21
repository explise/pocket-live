package com.pocketharness.live;

import java.util.regex.Pattern;

/** Last resort after local tools and named-app routing. Never choose an app by guessing. */
final class PlannerRoute {
    private static final Pattern ACTION=Pattern.compile(
        "(?i)^(?:please )?(?:find|locate|look for|search for|navigate to|go to|take me to|head to|jump to|"
        +"browse|view|filter by|sort by|select|choose|tap|click|pull up|bring up|scroll (?:up |down )?to) (?:the )?(.{2,120})$");
    private static final Pattern BLOCK=Pattern.compile(
        "(?i)[@;?<>:/]|\\b(?:don['’]?t|never|not|no|stop|cancel|wait|instead|without|or|then|and|"
        +"pay|buy|confirm|send|delete|remove|post|share|install|allow|grant|approve|sign in|log in|"
        +"passcodes?|secrets?|recipients?|verification code|api[ _-]?key|phone number|password|pin|otp|token|email|message|draft|alarm|timer|permission|passwords|transfer|"
        +"subscribe|order|submit|call|save|publish|download|upload|account|bank|credentials)\\b");
    static String target(String raw){
        if(raw==null || raw.length()>300 || raw.matches("(?s).*\\p{C}.*") || LiveRules.cancelled(raw))return "";
        String s=raw.trim().replaceAll(" +"," ").replaceFirst("[.!]+$","");
        if(BLOCK.matcher(s).find())return "";
        s=s.replaceFirst("(?i)^(?:in |on )this (?:app|screen|page),? ","")
            .replaceFirst("(?i) (?:in|on) this (?:app|screen|page)$","");
        java.util.regex.Matcher m=ACTION.matcher(s);
        if(!m.matches())return "";
        String target=m.group(1);
        if(target.matches("(?i)(?:it|that|this|them|one|something|anything|whatever|here|there|again|that one|this one|something else|anything else|somewhere|anywhere|(?:first|second|third|last|other) one)")
                || target.matches("(?i).*\\b(?:in|on|using|inside|from|with)\\b.*"))return "";
        return target;
    }
}
