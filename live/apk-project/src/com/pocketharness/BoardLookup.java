package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

final class BoardLookup {
    private static final String KIND="(white ?board|board|check ?list)";
    private static final Pattern PREFIX=Pattern.compile("^(start|create|make|open|show|view|resume|continue) (?:a |my |the )?(new )?"+KIND+" (?:called|named|titled) (.+)$");
    private static final Pattern SUFFIX=Pattern.compile("^(open|show|view|resume|continue) (?:my |the )?(.+?) "+KIND+"$");
    final String title;
    final boolean list,create,listen;
    private BoardLookup(String verb,String kind,String name,boolean fresh){
        title=BoardNotes.clean(name);
        list=kind.startsWith("check");
        create=fresh || verb.matches("create|make|start");
        listen=create || verb.matches("resume|continue");
    }
    static BoardLookup parse(String raw,boolean spoken){
        if(spoken){
            raw=raw.trim().replaceFirst("(?i)^started (?=(?:a )?(?:check ?list|white ?board|board) (?:called|named|titled) )","start ")
                .replaceFirst("(?i)^so (?=(?:my|the) .+ (?:check ?list|white ?board|board)[.!?]?$)","show ");
        }
        return parse(raw);
    }
    static BoardLookup parse(String raw){
        String s=raw.trim().toLowerCase(Locale.US).replaceAll("\\s+"," ").replaceFirst("[.?!]$","")
            .replaceFirst("^(?:please |can you |could you )+","");
        Matcher p=PREFIX.matcher(s),q=SUFFIX.matcher(s);
        String name,verb,kind;
        boolean fresh=false;
        if(p.matches()){
            name=p.group(4);verb=p.group(1);kind=p.group(3);fresh=p.group(2)!=null;
            if(fresh && verb.matches("resume|continue|show|view"))return null;
        }else if(q.matches()){
            name=q.group(2);verb=q.group(1);kind=q.group(3);
            if(name.matches("new|a|my|the|latest|previous|last|a new|white|check"))return null;
        }else return null;
        if(name.length()>72 || key(name).isEmpty() || name.matches(".*\\b(?:then|and (?:send|delete|share|open|email|text|take|start|call))\\b.*"))return null;
        return new BoardLookup(verb,kind,name,fresh);
    }
    private static String key(String s){
        return s.toLowerCase(Locale.US).replaceAll("['’]","").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static final class Entry {
        final String id,title,preview;
        final long time;
        final boolean list;
        Entry(String id,String title,String preview,long time,boolean list){
            this.id=id;this.title=title;this.preview=preview;this.time=time;this.list=list;
        }
    }
    List<Entry> find(List<Entry> all){
        List<Entry> exact=new ArrayList<>(),partial=new ArrayList<>();
        String query=key(title);
        for(Entry e:all){
            if(list && !e.list)continue;
            String n=key(e.title);
            if(n.equals(query))exact.add(e);
            else if((" "+n+" ").contains(" "+query+" "))partial.add(e);
        }
        List<Entry> found=exact.isEmpty()?partial:exact;
        found.sort((a,b)->Long.compare(b.time,a.time));
        return found;
    }
    boolean exact(Entry e){return key(e.title).equals(key(title));}
}
