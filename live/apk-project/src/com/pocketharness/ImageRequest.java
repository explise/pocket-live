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
        if(goal==null || screen==null)return null;
        if(!expectedDigest.isEmpty() && !expectedDigest.equals(screen.digest))return null;
        List<Map<String,String>> answers=goal.clarifications.context();
        String rawQuery=answers.isEmpty()?description:answers.get(answers.size()-1).get("answer");
        String query=rawQuery==null?"":rawQuery.toLowerCase(Locale.ROOT);
        if(!answers.isEmpty()){
            // Spoken/typed corrections refine the same task; strip conversational
            // prefixes before reading an ordinal or description.
            String previous;
            do{
                previous=query;
                query=query.replaceFirst("^(?:(?:no|nope|actually|i meant|instead|wait|sorry)(?:[, ]+|$))+","").trim();
            }while(!query.equals(previous));
        }
        List<String> words=new ArrayList<>();
        int ordinal=0;
        boolean any=query.isEmpty();
        for(String word:query.split("[^\\p{L}0-9]+")){
            if(word.isEmpty())continue;
            if(word.matches("any|random|some")){any=true;continue;}
            if(word.matches("a|an")){if(query.equals(word))any=true;continue;}
            if(word.equals("one") && ordinal!=0)continue;
            if(word.matches("the|on|of|visible|number|photo|picture|image|thumbnail|please|this|that|or|and"))continue;
            int position=Math.max(ORDER.indexOf(word),NUMBERS.indexOf(word))+1;
            if(word.matches("[1-9][0-9]?(?:st|nd|rd|th)?"))position=Integer.parseInt(word.replaceAll("[a-z]",""));
            if(word.equals("last"))position=-1;
            if(position!=0){
                if(ordinal!=0)return null;
                ordinal=position;
            }else words.add(word);
        }
        List<ScreenBinding.Anchor> matches=new ArrayList<>();
        for(ScreenBinding.Anchor a:candidates(goal,screen)){
            List<String> label=Arrays.asList(a.targetLabel.toLowerCase(Locale.ROOT).split("[^\\p{L}0-9]+"));
            if(!label.containsAll(words))continue;
            matches.add(a);
        }
        if(ordinal<0)ordinal=matches.size();
        ScreenBinding.Anchor target;
        if(ordinal!=0){
            if(ordinal>matches.size())return null;
            target=matches.get(ordinal-1);
        }else if(any){
            if(matches.isEmpty())return null;
            target=matches.get(0);
        }else if(matches.size()==1){
            target=matches.get(0);
        }else{
            return null;
        }
        return AgentStep.tappable(goal,target)?new AgentStep("tap",target.id,""):null;
    }

    /**
     * Safe photo targets in deterministic English reading order. Identical
     * clickable parents are collapsed; distinct thumbnails with the same label
     * remain separate candidates. No label is inferred from bitmap content.
     */
    private static List<ScreenBinding.Anchor> candidates(AppGoal goal,ScreenBinding screen){
        List<ScreenBinding.Anchor> safe=new ArrayList<>();
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!a.itemRole.equals("photo"))continue;
            if(!AgentStep.tappable(goal,a))continue;
            safe.add(a);
        }
        List<ScreenBinding.Anchor> ordered=readingOrder(safe);
        Map<String,ScreenBinding.Anchor> unique=new LinkedHashMap<>();
        for(ScreenBinding.Anchor a:ordered){
            String key=a.targetLabel+"|"+a.tx1+","+a.ty1+","+a.tx2+","+a.ty2;
            ScreenBinding.Anchor existing=unique.get(key);
            if(existing==null || a.id.compareTo(existing.id)<0)unique.put(key,a);
        }
        return new ArrayList<>(unique.values());
    }

    private static List<ScreenBinding.Anchor> readingOrder(List<ScreenBinding.Anchor> input){
        List<ScreenBinding.Anchor> sorted=new ArrayList<>(input);
        sorted.sort(ImageRequest::compareTopLeft);
        List<List<ScreenBinding.Anchor>> rows=new ArrayList<>();
        for(ScreenBinding.Anchor anchor:sorted){
            List<ScreenBinding.Anchor> row=null;
            for(List<ScreenBinding.Anchor> candidate:rows){
                if(sameRow(candidate.get(0),anchor)){row=candidate;break;}
            }
            if(row==null){row=new ArrayList<>();rows.add(row);}
            row.add(anchor);
        }
        rows.sort((firstRow,secondRow)->{
            ScreenBinding.Anchor a=firstRow.get(0),b=secondRow.get(0);
            int top=Integer.compare(top(a),top(b));
            if(top!=0)return top;
            return Integer.compare(left(a),left(b));
        });
        List<ScreenBinding.Anchor> result=new ArrayList<>();
        for(List<ScreenBinding.Anchor> row:rows){
            row.sort((a,b)->{
                int x=Integer.compare(left(a),left(b));
                if(x!=0)return x;
                return compareTopLeft(a,b);
            });
            result.addAll(row);
        }
        return result;
    }

    private static boolean sameRow(ScreenBinding.Anchor a,ScreenBinding.Anchor b){
        int topA=top(a),bottomA=bottom(a),topB=top(b),bottomB=bottom(b);
        int minHeight=Math.min(bottomA-topA,bottomB-topB);
        if(minHeight<=0)return topA==topB;
        int overlap=Math.min(bottomA,bottomB)-Math.max(topA,topB);
        return overlap>=Math.max(1,Math.round(minHeight*0.45f));
    }

    private static int compareTopLeft(ScreenBinding.Anchor a,ScreenBinding.Anchor b){
        int top=Integer.compare(top(a),top(b));
        if(top!=0)return top;
        int x=Integer.compare(left(a),left(b));
        if(x!=0)return x;
        int bottom=Integer.compare(bottom(a),bottom(b));
        if(bottom!=0)return bottom;
        int right=Integer.compare(right(a),right(b));
        if(right!=0)return right;
        int label=a.targetLabel.compareTo(b.targetLabel);
        if(label!=0)return label;
        return a.id.compareTo(b.id);
    }

    private static int left(ScreenBinding.Anchor a){return a.x2>a.x1?a.x1:a.tx1;}
    private static int top(ScreenBinding.Anchor a){return a.y2>a.y1?a.y1:a.ty1;}
    private static int right(ScreenBinding.Anchor a){return a.x2>a.x1?a.x2:a.tx2;}
    private static int bottom(ScreenBinding.Anchor a){return a.y2>a.y1?a.y2:a.ty2;}
}
