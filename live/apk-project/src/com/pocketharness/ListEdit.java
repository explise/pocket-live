package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class ListEdit {
    static int number(String word){
        String[] numbers={"1 one first","2 two second","3 three third","4 four fourth","5 five fifth"};
        for(int i=0;i<numbers.length;i++)
            if(Arrays.asList(numbers[i].split(" ")).contains(word.toLowerCase(Locale.US)))return i+1;
        return -1;
    }
    static int apply(List<String> items,String text,boolean removeOnly){
        Matcher m=Pattern.compile("(?i)^(remove|delete|change|replace) (?:the )?(?:(?:item|photo|picture|image) )?(\\w+)(?: (?:photo|picture|image|item))?(?: (?:to|with) (.+))?$").matcher(text.trim());
        if(!m.matches())return -1;
        int i=number(m.group(2));
        if(i<0 || i>=items.size() || items.get(i)==null)return -1;
        boolean remove=m.group(1).matches("(?i)remove|delete");
        String value=m.group(3);
        if(remove!=(value==null) || (!remove && (removeOnly || value.trim().isEmpty() || value.length()>500)))return -1;
        items.set(i,remove?null:value.trim());
        return i;
    }
    static LinkedHashMap<String,String> commitments(List<String> lines){
        LinkedHashMap<String,String> result=new LinkedHashMap<>();
        if(lines.size()>5)return result;
        for(String raw:lines){
            String line=raw.trim();
            if(line.length()>500 || line.contains("\n") || line.endsWith("?"))continue;
            String item=line.replaceFirst("(?i)^(?:todo|action item|task)\\s*:\\s*","");
            if(item.equals(line) && !line.matches("[A-Z][\\p{L}'-]+(?: [A-Z][\\p{L}'-]+)? (?i:will|needs to|agreed to) (?!not\\b).+"))continue;
            if(!item.isEmpty() && !item.matches("^[>“\"‘'].*"))result.put(item,line);
        }
        return result;
    }
}
