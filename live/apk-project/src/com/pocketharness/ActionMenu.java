package com.pocketharness.live;

import java.util.*;

/** One immutable capability snapshot per model turn. Parsing still checks argument safety. */
final class ActionMenu {
    final Set<String> tools;
    final List<String> directions;
    final Map<String,String> targets;

    ActionMenu(AppGoal goal, ScreenBinding screen, AgentTrace trace) {
        Set<String> names = new LinkedHashSet<>(Arrays.asList("wait", "stop"));
        List<String> scroll = new ArrayList<>();
        Map<String,String> ids = new LinkedHashMap<>();
        if (goal.clarifications.available()) names.add("ask");
        if (screen.scrollUp) scroll.add("up");
        if (screen.scrollDown) scroll.add("down");
        if (!scroll.isEmpty()) names.add("scroll");
        if (trace.canBack() && !screen.hasEditor) names.add("back");
        if (goal.media && !goal.searched) names.add("search_app");
        for (ScreenBinding.Anchor a : screen.anchors) {
            if (AgentStep.tappable(goal, a) && !trace.triedTap(screen, a.id)) ids.put(a.id, "tap");
            else if (a.itemRole.equals("search")) ids.put(a.id, "search");
            if (AgentStep.evidence(goal, screen, a)) names.add("finish");
        }
        names.addAll(ids.values());
        tools = Collections.unmodifiableSet(names);
        directions = Collections.unmodifiableList(scroll);
        targets = Collections.unmodifiableMap(ids);
    }

    // Derive hints from this observation only. Never echo a rejected model reply,
    // a stale id, a failed query, or a screen label back as an instruction.
    Map<String,Object> recovery(AgentTrace trace){
        if(!trace.retrying())return Collections.emptyMap();
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("reason","No verified progress. Replan from the current controls. Do not tap headings.");
        for(String tool:Arrays.asList("tap","search")){
            List<String> allowed=new ArrayList<>();
            for(Map.Entry<String,String> entry:targets.entrySet()){
                if(tool.equals(entry.getValue()) && entry.getKey().matches("n[0-9]{1,5}"))
                    allowed.add(entry.getKey());
                if(allowed.size()==12)break;
            }
            if(!allowed.isEmpty())result.put(tool,allowed);
        }
        if(tools.contains("back"))result.put("back","If this branch is unrelated, go back.");
        return result;
    }

    boolean permits(AgentStep step) {
        if (step == null || !tools.contains(step.tool)) return false;
        switch (step.tool) {
            case "tap": case "search": return step.tool.equals(targets.get(step.id));
            case "scroll": return directions.contains(step.text);
            default: return true;
        }
    }

    // Only automatic recovery needs this stricter check. A model may choose
    // explicit back to exit a dead end after seeing the actual screen.
    boolean canAutoBack(ScreenBinding screen) {
        if (!tools.contains("back") || tools.contains("finish")) return false;
        for (ScreenBinding.Anchor a : screen.anchors) {
            if (a.itemRole.matches("search|switch") || AgentStep.risky(a.itemLabel)
                    || (a.clickable && AgentStep.risky(a.targetLabel))) return false;
        }
        return true;
    }

    boolean deadEnd(AgentTrace trace) {
        return tools.contains("back") && targets.isEmpty() && directions.isEmpty()
            && !tools.contains("finish") && trace.waitedWithoutChange();
    }
}
