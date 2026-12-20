package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.*;

final class NoteRequest {
    final String name,extension,body;
    final boolean folder;
    private NoteRequest(String name,String ext,String body,boolean folder){
        this.name=name;extension=ext;this.body=body;this.folder=folder;
    }
    private static final Pattern START=Pattern.compile("(?i)^(?:please |can you |could you )*(?:create|make|add) (?:a )?(?:new )?(?:markor (note|folder)|(note|folder) in markor) (?:named|called|titled) (.+)$",Pattern.DOTALL);
    private static final Pattern CONTENT=Pattern.compile("(?i) (?:with (?:the )?(?:following )?(?:text|content)|saying|that says|containing)[: ]+");
    static NoteRequest parse(String input){
        Matcher m=START.matcher(input.trim());
        if(!m.matches())return null;
        boolean folder="folder".equalsIgnoreCase(m.group(1)!=null?m.group(1):m.group(2));
        String tail=m.group(3),title,body="",ext="";
        Matcher sep=CONTENT.matcher(tail);
        if(folder){
            if(sep.find())return null;
            title=tail.replaceFirst("[.]$","").trim();
        }else{
            if(!sep.find())return null;
            title=tail.substring(0,sep.start()).trim();
            body=tail.substring(sep.end()).trim();
            if(body.isEmpty() || body.length()>4000)return null;
            ext=".md";
            int dot=title.lastIndexOf('.');
            if(dot>=0){
                ext=title.substring(dot).toLowerCase(Locale.US);
                if(!ext.matches("[.](?:txt|md)"))return null;
                title=title.substring(0,dot);
            }
        }
        if(!title.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _'-]{0,99}") || !title.equals(title.trim()) ||
           title.matches("(?i).*\\b(?:then|and (?:delete|open|send|share|move|create))\\b.*"))return null;
        return new NoteRequest(title,ext,body,folder);
    }
}
