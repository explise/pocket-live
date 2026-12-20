package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** A single tap in the current window. Does not launch an app or call a provider. */
final class ImageRequest {
    private static final Pattern COMMAND=Pattern.compile(
        "^(?:click|tap|press|open|select|pick) (?:on )?(?:any one of (?:these|the) (?:images|pictures|photos)|"+
        "(?:([\\p{L}0-9 -]{1,70}) )?(?:image|picture|photo|pic|thumbnail)(?: (?:of |number )?([\\p{L}0-9 -]{1,70}))?)$");
    private static final List<String> ORDER=Arrays.asList("first","second","third","fourth","fifth","sixth","seventh","eighth","ninth","tenth");
    private static final List<String> NUMBERS=Arrays.asList("one","two","three","four","five","six","seven","eight","nine","ten");
    String expectedDigest="";
    private final String description;
    private ImageRequest(String description){this.description=description;}

    static ImageRequest parse(String command){
        String s=command.toLowerCase(Locale.ROOT).replaceFirst(" (?:here|on (?:this |the |my )?(?:page|screen)|please)$","");
        if(s.matches(".*\\b(?:and|then|except|not|without|before|after|instead|or|from|using|search|find)\\b.*"))return null;
        Matcher m=COMMAND.matcher(s);
        if(!m.matches())return null;
        return new ImageRequest(((m.group(1)==null?"":m.group(1))+" "+(m.group(2)==null?"":m.group(2))).trim());
    }

    static boolean picture(String cls,String label,int width,int height,int screenWidth){
        if(label.isEmpty() || label.equalsIgnoreCase("Images"))return false;
        if(label.matches("(?iu)^(?:image|photo|picture|thumbnail)(?: of\\b.*|[: ,–-]+\\d+|[:–-] .+)?$"))return true;
        return (cls.endsWith("ImageView") || cls.endsWith("ImageButton")) &&
            Math.min(width,height)>=screenWidth/6;
    }

    AgentStep choose(AppGoal goal,ScreenBinding screen){
        List<Map<String,String>> answers=goal.clarifications.context();
        String query=answers.isEmpty()?description:answers.get(answers.size()-1).get("answer").toLowerCase(Locale.ROOT);
        List<String> words=new ArrayList<>();
        int ordinal=0;
        boolean any=query.isEmpty();
        for(String word:query.split("[^\\p{L}0-9]+")){
            if(word.isEmpty())continue;
            if(word.matches("any|random|some")){any=true;continue;}
            if(word.matches("a|an")){if(query.equals(word))any=true;continue;}
            if(word.equals("one") && ordinal!=0)continue;
            if(word.matches("the|on|of|visible|number|photo|picture|image|thumbnail|please|this|that"))continue;
            int position=Math.max(ORDER.indexOf(word),NUMBERS.indexOf(word))+1;
            if(word.matches("[1-9][0-9]?(?:st|nd|rd|th)?"))position=Integer.parseInt(word.replaceAll("[a-z]",""));
            if(word.equals("last"))position=-1;
            if(position!=0){
                if(ordinal!=0)return null;
                ordinal=position;
            }else words.add(word);
        }
        List<ScreenBinding.Anchor> matches=new ArrayList<>();
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!a.itemRole.equals("photo"))continue;
            List<String> label=Arrays.asList(a.targetLabel.toLowerCase(Locale.ROOT).split("[^\\p{L}0-9]+"));
            if(!label.containsAll(words))continue;
            if(ordinal==0 && !AgentStep.tappable(goal,a))continue;
            matches.add(a);
        }
        if(ordinal==0 && words.isEmpty() && matches.size()>1 && answers.isEmpty()){
            ScreenBinding.Anchor first=matches.get(0);
            long area=(long)(first.x2-first.x1)*(first.y2-first.y1);
            boolean dominant=true;
            for(int i=1;i<matches.size();i++){
                ScreenBinding.Anchor a=matches.get(i);
                if(area<2L*(a.x2-a.x1)*(a.y2-a.y1))dominant=false;
            }
            if(dominant)ordinal=1;
        }
        if(ordinal<0)ordinal=matches.size();
        if(ordinal==0 && (any || matches.size()==1))ordinal=1;
        if(ordinal<1 || ordinal>matches.size())return null;
        ScreenBinding.Anchor target=matches.get(ordinal-1);
        return AgentStep.tappable(goal,target)?new AgentStep("tap",target.id,""):null;
    }
}
