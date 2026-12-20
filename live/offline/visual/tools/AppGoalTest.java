package com.pocketharness.live;

import java.util.*;

public final class AppGoalTest {
    private static ScreenBinding.Anchor item(int i,String name){
        return new ScreenBinding.Anchor("n"+i,name,"button","",0,0,300,80,name,"Button",0,0,300,80,true,"");
    }
    private static ScreenBinding screen(String... labels){
        List<ScreenBinding.Anchor> items=new ArrayList<>();
        for(String label:labels)items.add(item(items.size()+1,label));
        return new ScreenBinding("t","go",1,"example / 1",Arrays.toString(labels),1,100,items);
    }
    public static void main(String[] args)throws Exception{
        String emojiTitle="🌊"+String.join("",Collections.nCopies(99,"a"));
        new ScreenFrame.Item("n1",emojiTitle,"button","",0);
        AppGoal goal=AppGoal.parse("Open YouTube and play something");
        assert goal!=null && goal.media && goal.topic.isEmpty();
        assert AppGoal.parse("play ocean videos on YouTube").topic.equals("ocean videos");
        assert AppGoal.parse("Open YouTube and play me a video about penguins").topic.equals("penguins");
        assert AppGoal.parse("go to You Tube and put on something").topic.isEmpty();
        for(String text:new String[]{"Press play in YouTube","Open YouTube and press play",
                "Don't play jazz on YouTube","Open YouTube and play something then send it",
                "open YouTube and play something and delete it","open Maps","open Store and go to checkout",
                "open YouTube and play the video","open YouTube and play it"})
            assert AppGoal.parse(text)==null:text;
        ScreenBinding feed=screen("Subscribe","Sponsored video 200 views","Settings","Ocean ad 1:23");
        Map<String,String> first=goal.choices(feed);
        assert first.size()==1 && goal.local(first,feed).equals("search");
        assert AppGoal.decision("{\"action\":\"n2\"}",first)==null;
        assert AppGoal.decision("{\"action\":\"search\",\"query\":\"other\"}",first)==null;
        goal.record("search",feed,true);
        ScreenBinding results=screen("Join","Ocean waves 5 minutes 10K views","Action menu","Oceans - play video");
        Map<String,String> next=goal.choices(results);
        assert next.keySet().equals(new LinkedHashSet<>(Arrays.asList("n2","n4","scroll"))):next;
        assert AppGoal.decision("{\"action\":\"n2\"}",next).equals("n2");
        goal.record("n2",results,false);
        assert !goal.selected && goal.local(goal.choices(results),results).equals("n4");
        goal.record("n4",results,true);
        assert goal.selected && goal.history.size()==3;
        AppGoal route=AppGoal.parse("Open Fixture Video and go to History");
        assert !route.media && route.app.equals("Fixture Video");
        ScreenBinding home=screen("Buy","Library","Enable","Delete");
        assert route.choices(home).keySet().equals(new LinkedHashSet<>(Arrays.asList("n2","scroll")));
        route.record("n2",home,true);
        assert !route.choices(home).containsKey("n2");
        route.record("scroll",home,true);
        assert route.choices(home).isEmpty();
        System.out.println("Goal routing, scoped choices, retries and replay guards passed");
    }
}
