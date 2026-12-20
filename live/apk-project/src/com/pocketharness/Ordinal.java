package com.pocketharness.live;
import java.util.Locale;
final class Ordinal {
    private static final String[] WORDS={"1|one|first|1st","2|two|second|2nd","3|three|third|3rd","4|four|fourth|4th","5|five|fifth|5th"};
    static int index(String text,int count){
        if(count<2 || count>WORDS.length || text==null)return -1;
        String s=text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.!]$","").replaceAll(" +"," ")
            .replaceFirst("^(?:choose |pick |open )?(?:the )?(?:number |option |result )?","");
        if(s.matches("last( one)?"))return count-1;
        for(int i=0;i<count;i++)if(s.matches("(?:"+WORDS[i]+")(?: one| option| result)?"))return i;
        return -1;
    }
}
