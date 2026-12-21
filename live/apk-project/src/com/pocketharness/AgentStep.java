package com.pocketharness.live;

import java.util.*;

/** Provider replies select a single operation. No coordinates, scripts, intents or app identifiers. */
final class AgentStep {
    final String tool,id,text;
    AgentStep(String tool,String id,String text){this.tool=tool;this.id=id;this.text=text;}

    static boolean risky(String label){
        return ActionGate.risky(label);
    }

    boolean dispatchable(AppGoal goal, ScreenBinding screen, AgentTrace trace) {
        ScreenBinding.Anchor a = screen.anchor(id);
        if (!ActionGate.permits(tool, id, text, a == null ? null : a.itemLabel,
                a == null ? null : a.targetLabel)) return false;
        if (!new ActionMenu(goal, screen, trace).permits(this)) return false;
        switch (tool) {
            case "finish": return evidence(goal, screen, a);
            case "search": case "search_app": return literal(goal, text);
            case "ask": return goal.clarifications.accepts(text);
            default: return true; // ActionGate and the local menu both allow this operation.
        }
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
        if(!ActionGate.query(text))return false;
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
