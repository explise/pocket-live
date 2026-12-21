package com.pocketharness.live;
import java.util.*;

public final class MemoryBookTest {
    static Map<String,String> data=new TreeMap<>();
    static MemoryBook.Result ask(String s){
        MemoryBook.Request r=MemoryBook.parse(s,data);
        if(r==null)throw new AssertionError(s);
        return MemoryBook.apply(r,data);
    }
    public static void main(String[] args){
        for(String s:new String[]{"Open Gmail","Set a timer for 5 minutes","What is the largest planet?","Forget it","go offline"})
            assert MemoryBook.parse(s,data)==null:s;
        ask("Remember that my name is Jo.");
        assert ask("What's my name?").text.equals("Your name is Jo.");
        ask("Remember that my project is Atlas");
        ask("remember my project is Atlas");
        assert data.size()==2;
        assert ask("What is my project?").text.contains("Atlas");
        ask("Update memory project to Nova");
        assert ask("Draft an email from memory project").draft.equals("Nova");
        assert ask("Draft an email from memory pro").draft==null;
        ask("Remember that I prefer short replies");
        assert "short replies".equals(data.get("reply style"));
        ask("Remember that I live in Mumbai");
        assert ask("Where do I live?").text.contains("Mumbai");
        ask("Remember the red backpack");
        ask("Remember the red backpack.");
        assert ask("Recall note one").text.contains("red backpack");
        Map<String,String> prefs=new LinkedHashMap<>();
        for(int i=0;i<20;i++)prefs.put("preferred route "+i,"quiet park "+i);
        for(int i=0;i<20;i++){
            assert MemoryBook.recall("park quiet "+i,prefs).equals(Collections.singletonList("preferred route "+i));
            assert MemoryBook.recall("busy park "+i,prefs).isEmpty();
        }
        assert MemoryBook.recall("quiet",prefs).size()==3;
        prefs.remove("preferred route 2");
        assert MemoryBook.recall("quiet park 2",prefs).isEmpty();
        prefs.put("hidden","quiet secret");
        assert MemoryBook.recall("hidden",prefs).isEmpty();
        assert ask("Recall backpack").text.contains("red backpack");
        ask("Remember that my launch date is Friday");
        ask("Remember that my launch city is Kochi");
        assert ask("What do you remember about launch?").text.startsWith("Which one?");
        Map<String,String> snapshot=new TreeMap<>(data);
        assert ask("What did I save about my launch city?").text.equals("launch city · Kochi");
        assert ask("What have I asked you to remember about my launch date?").text.equals("launch date · Friday");
        assert ask("What did I ask you to remember about launch?").text.startsWith("Which one?");
        assert ask("What did I save for my project?").text.equals("project · Nova");
        for(String unrelated:new String[]{"Atlas","launch country","their launch city","launch city and date","not launch city"})
            assert ask("What did I save about "+unrelated+"?").text.contains("don’t have"):unrelated;
        assert data.equals(snapshot);
        int size=data.size();
        for(String s:new String[]{"Forget launch","Forget all memories","Remember my pin is 1234","Remember that my password is demo",
                "remember that secret is hidden","remember my address is test@example.test","remember phone is 123 456 789",
                "remember to buy milk","don't remember my project is Apollo","forget project then send it",
                "Remember that my ID is "+String.format("%0250d",0).replace("0","x")})ask(s);
        assert data.size()==size;
        assert data.get("project").equals("Nova");
        ask("Forget my project");
        assert ask("Recall project").text.contains("don’t have");
        assert !data.containsKey("project");
        assert ask("What did I save for my project?").text.contains("don’t have");
        for(int i=0;i<55;i++)ask("remember item "+i+" is blue");
        assert data.size()==40;
        assert ask("remember garden is green").text.contains("full");
        ask("remember item 0 is green");
        assert data.get("item 0").equals("green");
        assert MemoryBook.parse("show my memories",data).kind==MemoryBook.Kind.LIST;
        assert MemoryBook.parse("recall project",data).kind==MemoryBook.Kind.SHOW;
        System.out.println("Local memory, recall, edits, deletion, ambiguity, sensitivity and limits passed");
    }
}
