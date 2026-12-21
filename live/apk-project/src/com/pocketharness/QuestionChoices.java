package com.pocketharness.live;

import java.util.List;

/** Text ranges refer only to local labels resolved from this observation. */
final class QuestionChoices {
    final String line,prompt;
    private final String[] names;
    final int first,separator,second;
    private boolean used;

    QuestionChoices(String prompt,List<String> labels) throws VisualJson.Error {
        if(labels==null || labels.size()!=2 || prompt==null || prompt.length()<5 || prompt.length()>140
                || !prompt.equals(prompt.trim()) || prompt.indexOf('?')!=prompt.length()-1
                || prompt.matches("(?s).*[<>\\p{C}\\p{Zl}\\p{Zp}].*")
                || labels.get(0)==null || labels.get(1)==null || labels.get(0).equalsIgnoreCase(labels.get(1)))
            throw new VisualJson.Error("ambiguous choices");
        for(String label:labels)if(!label.equals(label.trim()) || label.contains("  ")
                || !label.matches("[A-Za-z0-9][A-Za-z0-9 '()-]{0,35}") || AgentStep.risky(label))
            throw new VisualJson.Error("unsafe choice");
        for(int i=0;i<2;i++){
            int spoken=Ordinal.index(labels.get(i),2);
            if(spoken>=0 && spoken!=i)throw new VisualJson.Error("conflicting ordinal");
        }
        this.prompt=prompt;
        names=labels.toArray(new String[2]);
        String prefix=prompt.substring(0,prompt.length()-1)+" — ";
        first=prefix.length();
        String left=prefix+"1. "+labels.get(0);
        separator=left.length();
        second=separator+4;
        line=left+" or 2. "+labels.get(1)+"?";
        if(line.length()>140)throw new VisualJson.Error("long choices");
    }

    String label(int index){return names[index];}

    // Both numbers or neither. Keep the original spoken order even if the
    // second option is physically higher on the screen.
    static int[][] badges(List<ScreenBinding.Anchor> anchors,int width,int height,int size,
                          int left,int top,int right,int bottom){
        if(anchors.size()!=2 || size<=0 || right<=left || bottom<=top)return null;
        int[][] points=new int[2][2];
        for(int i=0;i<2;i++){
            ScreenBinding.Anchor a=anchors.get(i);
            if(a.x1<0 || a.y1<0 || a.x2>width || a.y2>height ||
                    a.x2-a.x1<size || a.y2-a.y1<size)return null;
            if(a.x1<right && a.x2>left && a.y1<bottom && a.y2>top)return null;
            int x=a.x2-size,y=a.y1+(a.y2-a.y1-size)/2;
            if(i>0 && Math.abs(x-points[0][0])<size && Math.abs(y-points[0][1])<size)return null;
            points[i][0]=x;points[i][1]=y;
        }
        return points;
    }

    synchronized boolean claim(){
        if(used)return false;
        used=true;
        return true;
    }
}
