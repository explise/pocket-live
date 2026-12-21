package com.pocketharness.live;

import java.util.List;

/** Text ranges refer only to local labels resolved from this observation. */
final class QuestionChoices {
    final String line,prompt;
    private final String[] names;
    final int first,separator,second;
    private boolean used;

    QuestionChoices(String prompt,List<String> labels) throws VisualJson.Error {
        if(labels==null || labels.size()!=2 || prompt==null || !prompt.endsWith("?")
                || labels.get(0)==null || labels.get(1)==null || labels.get(0).equalsIgnoreCase(labels.get(1)))
            throw new VisualJson.Error("ambiguous choices");
        for(String label:labels)if(!label.matches("[A-Za-z0-9][A-Za-z0-9 '()-]{0,35}") || AgentStep.risky(label))
            throw new VisualJson.Error("unsafe choice");
        this.prompt=prompt;
        names=labels.toArray(new String[2]);
        String prefix=prompt.substring(0,prompt.length()-1)+" — ";
        first=prefix.length();
        String left=prefix+"1. "+labels.get(0);
        separator=left.length();
        second=separator+4;
        line=left+" or 2. "+labels.get(1)+"?";
    }

    String label(int index){return names[index];}

    synchronized boolean claim(){
        if(used)return false;
        used=true;
        return true;
    }
}
