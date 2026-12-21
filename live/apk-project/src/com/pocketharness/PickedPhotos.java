package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class PickedPhotos {
    static ArrayList<String> select(String request,List<String> picked){
        if(picked.size()<2 || picked.size()>5 || picked.contains(null) || new HashSet<>(picked).size()!=picked.size())return null;
        String spec=request.toLowerCase(Locale.US).replaceFirst("^(?:please )?share ","")
            .replaceFirst("\\b(?:photos|pictures|images)\\b.*","").trim();
        ArrayList<String> result=new ArrayList<>();
        result.add(null);result.addAll(picked);
        if(spec.matches("(?:all |these |my |the )?(?:two|three|four|five|[2-5])?") || spec.matches("these|my|some|the|all"))return result;
        spec=spec.replaceFirst("^(?:just |only )?(?:the )?","");
        Set<Integer> keep=new HashSet<>();
        for(String word:spec.split("(?:, | and (?:the )?)")){
            int n=ListEdit.number(word);
            if(n<1 || n>picked.size() || !keep.add(n))return null;
        }
        for(int n=1;n<result.size();n++)if(!keep.contains(n))result.set(n,null);
        return result;
    }
    static ArrayList<String> remaining(List<String> items){
        ArrayList<String> result=new ArrayList<>();
        for(String value:items)if(value!=null)result.add(value);
        return result;
    }
}
