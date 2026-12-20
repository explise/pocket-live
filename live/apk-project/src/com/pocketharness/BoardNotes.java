package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class BoardNotes {
    enum Request { CREATE, RESUME, SHOW, NEW_LIST, SHOW_LIST, RESUME_LIST, NONE }
    static Request request(String raw){
        String s=raw.trim().toLowerCase(Locale.US).replaceFirst("[.?!]$","").replaceAll("\\s+"," ")
            .replaceFirst("^(?:please |can you |could you )+","");
        if(s.matches("(?:(?:open|make|create|start) (?:a )?(?:new )?|new )check ?list"))return Request.NEW_LIST;
        if(s.matches("(?:resume|continue) (?:the |my )?check ?list"))return Request.RESUME_LIST;
        if(s.matches("(?:open|show|view) (?:the |my )?(?:latest |last )?check ?list"))return Request.SHOW_LIST;
        if(s.matches("open (?:the |my )?white ?board(?: and take notes)?"))return Request.RESUME;
        if(s.matches("(?:show|open|view) (?:my |the )?(?:latest |last |previous )?(?:notes|white ?board|board)"))return Request.SHOW;
        if(s.matches("(?:continue|resume) (?:taking notes|my notes|the white ?board|dictation)"))return Request.RESUME;
        if(s.matches("(?:(?:open|make|create|start) (?:a )?(?:new )?|new )white ?board(?: and (?:start )?take notes| and start taking notes)?|(?:start )?taking notes|take (?:some )?notes(?: for me| while i (?:talk|speak))?"))return Request.CREATE;
        return Request.NONE;
    }
    // A draft request can select all notes or exactly one. Never guess a missing index.
    private static final Pattern DRAFT = Pattern.compile(
        "^(?:please )?(?:draft|write|compose) (?:an? )?(?:e-?mail|mail) (?:from|using|with) "
        + "(?:(?:(?:my|the|this|these) )?(?:(?:last|latest|current) )?(?:white ?board(?: notes)?|board(?: notes)?|notes)"
        + "|((?:the )?(?:note (?:number )?[a-z0-9]+|[a-z0-9]+ note))(?: (?:from|on) (?:my |the |this )?(?:latest |last )?(?:white ?board|board))?)$");
    static String draftSelection(String raw){return draftSelection(raw,false);}
    static String draftSelection(String raw,boolean spoken){
        Matcher request=DRAFT.matcher(raw.trim().toLowerCase(Locale.US).replaceFirst("[.?!]$","").replaceAll("\\s+"," "));
        if(!request.matches())return null;
        String selection=request.group(1);
        // English ASR often transcribes "two" as "to". Only resolve it in spoken draft review.
        if(spoken && "note to".equals(selection))return "note two";
        return selection==null?"all":selection;
    }
    String selectedNotes(String selection){
        if(selection==null || notes.isEmpty())return null;
        if(!selection.equals("all")){
            int index=position(selection,notes.size());
            return index<0 || index>=notes.size()?null:notes.get(index);
        }
        StringBuilder body=new StringBuilder();
        for(int i=0;i<notes.size();i++){
            if(i>0)body.append('\n');
            if(checklist)body.append(checked.get(i)?"[x] ":"[ ] ");
            body.append(notes.get(i));
        }
        return body.toString();
    }
    static boolean stop(String s){
        return s.trim().toLowerCase(Locale.US).matches("(?:done|all done|stop|stop listening|stop taking notes|finish|save (?:the )?(?:notes|board)|finish notes)[.!]?");
    }
    static boolean finishBoard(String text){
        return stop(text) && !text.trim().toLowerCase(Locale.US).startsWith("stop");
    }
    String title="Untitled";
    final ArrayList<String> notes=new ArrayList<>();
    boolean checklist;
    final BitSet checked=new BitSet();
    final BitSet choices=new BitSet();
    private boolean pendingCheck;
    private static final class State {
        final ArrayList<String> notes;
        final String title;
        final BitSet checked;
        final boolean checklist;
        State(BoardNotes b){
            notes=new ArrayList<>(b.notes);title=b.title;checked=(BitSet)b.checked.clone();checklist=b.checklist;
        }
    }
    private final ArrayDeque<State> undo=new ArrayDeque<>();
    void resetUndo(){undo.clear();clearChoice();}
    void snapshot(){
        clearChoice();
        if(undo.size()>=40)undo.removeLast();
        undo.push(new State(this));
    }
    void replace(int i,String value){
        if(!notes.get(i).equals(value))checked.clear(i);
        notes.set(i,value);
    }
    String mark(int index,boolean done){
        clearChoice();
        if(index<0 || index>=notes.size())return "missing";
        if(checklist && checked.get(index)==done)return "unchanged";
        snapshot();checklist=true;checked.set(index,done);
        return done?"checked":"reopened";
    }
    private static final String[] NUM={"one|first","two|second","three|third","four|fourth","five|fifth","six|sixth","seven|seventh","eight|eighth","nine|ninth","ten|tenth","eleven|eleventh","twelve|twelfth","thirteen|thirteenth","fourteen|fourteenth","fifteen|fifteenth","sixteen|sixteenth","seventeen|seventeenth","eighteen|eighteenth","nineteen|nineteenth","twenty|twentieth"};
    private int position(String phrase){return position(phrase,notes.size());}
    static int position(String phrase,int count){
        String n=phrase.replaceFirst("^(?:the )?(?:(?:item|note|task) )?(?:number )?","").replaceFirst(" (?:one|note|item|task)$","");
        if(n.matches("last"))return count-1;
        if(n.matches("[1-9][0-9]{0,3}"))return Integer.parseInt(n)-1;
        for(int i=0;i<NUM.length;i++)if(n.matches(NUM[i]))return i;
        return -1;
    }
    private static String words(String s){return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+"," ").trim();}
    private String checkByName(String phrase,boolean done){
        int at=position(phrase);
        if(at>=0)return mark(at,done);
        String key=words(phrase).replaceFirst("^the ","");
        if(key.length()<2 || key.matches(".*\\b(?:and|or|then|except|not|all)\\b.*"))return "missing";
        BitSet exact=new BitSet();
        for(int i=0;i<notes.size();i++){
            String row=words(notes.get(i));
            if(row.equals(key))exact.set(i);
            if((" "+row+" ").contains(" "+key+" "))choices.set(i);
        }
        if(!exact.isEmpty()){clearChoice();choices.or(exact);}
        if(choices.cardinality()==0)return "missing";
        if(choices.cardinality()==1)return mark(choices.nextSetBit(0),done);
        pendingCheck=done;return "choose";
    }
    static String clean(String s){
        s=s.trim().replaceAll("\\s+"," ");
        for(String d:new String[]{"monday","tuesday","wednesday","thursday","friday","saturday","sunday","i"})
            s=s.replaceAll("\\b"+d+"\\b",Character.toUpperCase(d.charAt(0))+d.substring(1));
        return s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    private Pattern pendingPhrase;
    private String pendingValue;
    void clearChoice(){
        choices.clear();
        pendingPhrase=null;
        pendingValue=null;
    }
    private String correct(int i){
        Matcher match=pendingPhrase.matcher(notes.get(i));
        if(!match.find()){clearChoice();return "missing";}
        int start=match.start(),end=match.end();
        if(match.find()){
            clearChoice();
            return "repeated";
        }
        String old=notes.get(i);
        String value=clean(old.substring(0,start)+pendingValue+old.substring(end));
        clearChoice();
        if(value.equals(old))return "unchanged";
        snapshot();
        replace(i,value);
        return "edit";
    }
    private String correctPhrase(String phrase,String value,boolean last){
        clearChoice();
        pendingPhrase=Pattern.compile("(?<![\\p{L}\\p{N}])"+Pattern.quote(phrase)+"(?![\\p{L}\\p{N}])",Pattern.CASE_INSENSITIVE);
        pendingValue=value;
        for(int i=last?Math.max(0,notes.size()-1):0;i<notes.size();i++)
            if(pendingPhrase.matcher(notes.get(i)).find())choices.set(i);
        if(choices.isEmpty()){clearChoice();return "missing";}
        return choices.cardinality()>1?"choose":correct(choices.nextSetBit(0));
    }
    private static final Pattern BREAK=Pattern.compile("(?i)(?:^|[,;:.!?]?\\s+)next note(?:[:,.]?\\s+|$)");
    // Low-confidence homophones need a second separator as supporting evidence.
    private static final Pattern HEARD_KNOW=Pattern.compile("(?i)\\bnext know\\b");
    private static String separators(String line){
        if(BREAK.matcher(line).find())return line.replaceAll("(?i)\\bnext (?:know|no)\\b","next note");
        Matcher heard=HEARD_KNOW.matcher(line);
        if(heard.find() && heard.find())return heard.replaceAll("next note");
        return line;
    }
    private String dictate(String line){
        String[] parts=BREAK.split(line.replaceFirst("(?i)^new note ",""));
        int before=notes.size();
        for(String raw:parts){
            String note=clean(raw);
            if(note.isEmpty())continue;
            if(notes.size()==before)snapshot();
            notes.add(note);
        }
        return notes.size()==before?"separator":"note";
    }
    String accept(String line){
        line=line.trim().replaceAll("\\s+"," ");
        String s=line.trim().toLowerCase(Locale.US);
        if(stop(s) || s.isEmpty()){clearChoice();return "stop";}
        if(!choices.isEmpty()){
            int index=position(s);
            // Ordinals refer to the highlighted subset. Cardinal numbers refer to the visible badges.
            if(index>=0 && s.matches("(?:the )?(?:[a-z]+(?:st|nd|rd|th)|last)(?: one| item| note| task)?")){
                int offset=s.contains("last")?choices.cardinality()-1:index;
                index=choices.nextSetBit(0);
                while(index>=0 && offset-->0)index=choices.nextSetBit(index+1);
                if(index<0){clearChoice();return "missing";}
            }
            if(index>=0 && choices.get(index))return pendingPhrase!=null?correct(index):mark(index,pendingCheck);
            clearChoice();
            if(s.matches("cancel|neither|never mind"))return "cancel";
            if(index>=0 || !s.matches("undo|undo that|on do that|scratch that"))return "missing";
        }
        Matcher literal=Pattern.compile("(?i)^(?:literal note|add this as one literal note)[:]? (.+)$").matcher(line);
        if(literal.matches()){snapshot();notes.add(clean(literal.group(1)));return "note";}
        line=separators(line);
        if(BREAK.matcher(line).find()){
            if(s.matches(".*\\b(?:the|my|our|your) next note\\b.*")){
                snapshot();notes.add(clean(line));return "note";
            }
            return dictate(line);
        }
        if(s.matches("(?:make|create|show)(?: this| it)? (?:a |the )?check ?list|(?:turn|convert) (?:this|it|these notes) into a check ?list|switch to (?:a )?check ?list")){
            if(checklist)return "unchanged";
            snapshot();checklist=true;return "list";
        }
        if(s.matches("(?:go back|switch|switch back) to (?:the )?(?:notes|sticky notes|white ?board)")){
            if(!checklist)return "unchanged";
            snapshot();checklist=false;return "board";
        }
        Matcher mark=Pattern.compile("^(?:check off (.+)|mark (.+?) (?:as )?(?:done|complete|completed)|(?:uncheck|reopen) (.+))$").matcher(s);
        if(mark.matches())return checkByName(mark.group(1)!=null?mark.group(1):mark.group(2)!=null?mark.group(2):mark.group(3),mark.group(3)==null);
        if(s.matches("undo|undo that|on do that|scratch that|undo last note")){
            if(undo.isEmpty())return "unchanged";
            State before=undo.pop();notes.clear();notes.addAll(before.notes);title=before.title;
            checked.clear();checked.or(before.checked);checklist=before.checklist;return "undo";
        }
        Matcher name=Pattern.compile("^(?:title the board|call this board|name this board|title) (.+)$").matcher(s);
        if(name.matches() && name.group(1).length()<=72){
            snapshot();title=clean(name.group(1));return "title";
        }
        Matcher edit=Pattern.compile("^(?:change|replace) ((?:the )?(?:(?:note|item|task) (?:number )?[a-z0-9]+|[a-z0-9]+ (?:note|item|task))) (?:to|with) (.+)$").matcher(s);
        if(edit.matches()){
            String target=edit.group(1);
            if(target.matches("(?:the )?(?:note|item|task) to"))target=target.replaceFirst(" to$"," two");
            int at=position(target);
            if(at<0 || at>=notes.size())return "missing";
            snapshot();replace(at,clean(edit.group(2)));return "edit";
        }
        Matcher repair=Pattern.compile("^actually[,]? make that (.+)$").matcher(s);
        if(repair.matches()){
            if(notes.isEmpty())return "missing";
            snapshot();replace(notes.size()-1,clean(repair.group(1)));return "edit";
        }
        Matcher phrase=Pattern.compile("^(in (?:the )?last note[,]? )?replace (.+?) with (.+)$").matcher(s);
        if(phrase.matches())return correctPhrase(phrase.group(2),phrase.group(3),phrase.group(1)!=null);
        return dictate(line);
    }
}
