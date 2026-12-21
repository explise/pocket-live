package com.pocketharness.live;

import java.util.*;
import java.util.regex.Pattern;

/** Provider replies select a single operation. No coordinates, scripts, intents or app identifiers. */
final class AgentStep {
    final String tool,id,text;
    AgentStep(String tool,String id,String text){this.tool=tool;this.id=id;this.text=text;}

    private static final Pattern COMMIT=Pattern.compile("(?iu)\\b(send|submit|post|publish|reply|share|forward|call|dial|message|invite|"
        +"pay|purchase|checkout|buy|order|book now|reserve|cart|donate|subscribe|unsubscribe|trial|upgrade|join|rent|transfer|"
        +"delete|remove|erase|discard|clear|reset|uninstall|install|download|upload|save|edit|change|update|add|create|"
        +"allow|grant|enable|disable|toggle|agree|consent|accept|decline|approve|authorize|confirm|continue|cancel|apply|"
        +"sign in|log in|login|logout|sign out|log out|register|connect|pair|password|account|permission|security|"
        +"like|dislike|follow|unfollow|block|report|record|camera|microphone|sponsored|advertisement|ad|open link|visit site|"
        +"ok|yes|no|done|start trial|start now)\\b");

    static boolean risky(String label){
        return label==null || COMMIT.matcher(label).find() || label.matches("(?is).*(?:https?://|www\\.|@|\\p{Cf}).*");
    }

    static boolean tappable(AppGoal goal,ScreenBinding.Anchor a){
        if(a==null || !a.clickable || a.targetLabel.trim().isEmpty() || a.itemRole.matches("icon|region|switch|search")
            || a.targetRole.matches("(?i).*(Switch|Toggle|CheckBox|RadioButton|EditText|SeekBar).*")
            || risky(a.itemLabel) || risky(a.targetLabel))return false;
        if(goal.image!=null)return a.itemRole.equals("photo");
        if(goal.media)return AppGoal.video(a) || AppGoal.navigation(a.targetLabel);
        // Generic browsing opens labeled controls only. A grouped row with an
        // unrelated child action must not delegate its authority to that child.
        return a.itemLabel.equalsIgnoreCase(a.targetLabel) && !a.targetLabel.matches("(?i)play|pause|stop");
    }

    static String field(Map<?,?> map,String key){
        Object value=map.get(key);
        return value instanceof String?(String)value:"";
    }

    static boolean evidence(AppGoal goal, ScreenBinding screen, ScreenBinding.Anchor a) {
        return !goal.media && a!=null && !a.clickable && !a.itemRole.matches("icon|region|search|switch")
            && !risky(a.itemLabel) && goal.matchesEvidence(a.itemLabel)
            && (!goal.draftResult || screen.uniqueDraftSource(a.itemLabel)==a);
    }

    static AgentStep parse(String reply,AppGoal goal,ScreenBinding screen,boolean canBack) throws VisualJson.Error {
        return parseTool(VisualJson.parse(reply,768,3),goal,screen,canBack);
    }

    static AgentStep parseTool(Object raw,AppGoal goal,ScreenBinding screen,boolean canBack) {
        if(!(raw instanceof Map))return null;
        Map<?,?> m=(Map<?,?>)raw;
        String tool=field(m,"tool"),id=field(m,"id"),text=field(m,"text");
        ScreenBinding.Anchor a=screen.anchor(id);
        switch(tool){
            case "ask":
                if(m.size()!=2 || !goal.clarifications.accepts(text))return null;
                break;
            case "tap":
                if(m.size()!=2 || !tappable(goal,a))return null;
                break;
            case "search":
                if(m.size()!=3 || a==null || !a.itemRole.equals("search") || !literal(goal,text))return null;
                break;
            case "search_app":
                if(m.size()!=2 || !goal.media || goal.searched || !literal(goal,text))return null;
                break;
            case "scroll":
                if(m.size()!=2 || !(("up".equals(text) && screen.scrollUp) || ("down".equals(text) && screen.scrollDown)))return null;
                break;
            case "back":
                if(!canBack || m.size()!=1)return null;
                break;
            case "wait":case "stop":
                if(m.size()!=1)return null;
                break;
            case "finish":
                if(m.size()!=2 || !evidence(goal,screen,a))return null;
                break;
            default:return null;
        }
        return new AgentStep(tool,id,text);
    }

    private static boolean literal(AppGoal goal,String text){
        if(text.isEmpty() || text.length()>105 || !text.equals(text.trim()) ||
           text.matches("(?s).*[\\p{C}@;<>].*") || text.contains("://"))return false;
        if(goal.media && goal.topic.isEmpty() && text.equals("popular videos"))return true;
        return goal.request.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT)) || goal.clarifications.contains(text);
    }

    String key(ScreenBinding screen){
        ScreenBinding.Anchor a=screen.anchor(id);
        return screen.digest+"|"+tool+"|"+(a==null?"":a.targetLabel)+"|"+text;
    }

    String describe(ScreenBinding screen){
        ScreenBinding.Anchor a=screen.anchor(id);
        String label=a==null?"":a.itemLabel;
        return tool+" "+label.substring(0,Math.min(64,label.length()))+(text.isEmpty()?"":" "+text);
    }
}
