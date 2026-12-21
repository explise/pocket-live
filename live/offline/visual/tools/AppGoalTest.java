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
    private static void modelLoop()throws Exception{
        String request="Open Fixture Video and find Aurora";
        AppGoal goal=AppGoal.route(request,true);
        assert goal!=null && goal.app.equals("Fixture Video") && !goal.media;
        assert AppGoal.route(request,false)==null;
        assert AppGoal.route("open Google and search for pizza",true)==null;
        assert AppGoal.route("Open Maps and send it to Alex",true)==null;
        assert AppGoal.route("Open YouTube and find a short tutorial and play it",true).media;
        assert AppGoal.route("In Fixture Video, locate Aurora",true).app.equals(goal.app);
        assert AppGoal.route("Find Aurora in Fixture Video",true).app.equals(goal.app);
        AgentTrace trace=new AgentTrace();
        ScreenBinding home=screen("Sky atlas","Subscribe","Remove account","Send now","Confirm purchase","Allow","Reset","Install","Delete","Sponsored","Settings");
        String tap="{\"tool\":\"tap\",\"id\":\"n1\"}";
        AgentStep step=AgentStep.parse(tap,goal,home,false);
        assert step!=null;
        assert step.dispatchable(goal,home,trace);
        assert !step.dispatchable(goal,screen("Check out"),trace);
        assert !new AgentStep("send","n1","").dispatchable(goal,home,trace);
        assert !new AgentStep("tap","n1","yes").dispatchable(goal,home,trace);
        ActionMenu first=new ActionMenu(goal,home,trace);
        String planned=tap.substring(0,tap.length()-1)+",\"plan\":{\"stages\":[\"browse\",\"verify\"],\"progress\":1}}";
        GoalPlan.Reply r=GoalPlan.parse(planned,goal,home,trace,first);
        assert r.action.id.equals("n1") && r.plan.caption().equals("2 of 2 · Checking the result");
        assert GoalPlan.parse(tap,goal,home,trace,first).plan==null;
        assert GoalPlan.parse(planned.replace("n1","n2"),goal,home,trace,first).action==null;
        for(String bad:new String[]{planned.replace("browse","send"),planned.replace(":1}",":2}"),
                planned.replace(":1}",":-1}"),planned.replace(":1}",":0.5}"),planned.replace(":1}",":1,\"extra\":1}")}){
            try{GoalPlan.parse(bad,goal,home,trace,first);throw new AssertionError(bad);}
            catch(VisualJson.Error expected){}
        }
        assert first.permits(step) && !first.tools.contains("finish");
        assert !first.permits(new AgentStep("tap","n2",""));
        assert !first.permits(new AgentStep("back","",""));
        assert !first.permits(new AgentStep("scroll","","down"));
        assert trace.reserve(step,home);
        assert !new ActionMenu(goal,home,trace).permits(step);
        assert first.permits(step);
        assert trace.triedTap(home,"n1") && !trace.triedTap(home,"n2");
        assert !trace.reserve(step,home);
        assert !trace.canBack();
        for(int i=2;i<=10;i++)assert AgentStep.parse(tap.replace("n1","n"+i),goal,home,false)==null:i;
        for(String bad:new String[]{"{\"tool\":\"tap\",\"id\":\"n98\"}","{\"tool\":\"tap\",\"id\":\"n1\",\"x\":4}",
                "{\"tool\":\"back\"}","{\"tool\":\"finish\",\"id\":\"n1\"}","{\"tool\":\"scroll\",\"text\":\"sideways\"}",
                "{\"tool\":\"send\"}","{\"tool\":\"wait\",\"id\":null}","{\"tool\":\"search_app\",\"text\":\"Aurora\"}"})
            assert AgentStep.parse(bad,goal,home,false)==null:bad;
        try{AgentStep.parse("{\"tool\":\"stop\",\"tool\":\"wait\"}",goal,home,false);throw new AssertionError();}
        catch(VisualJson.Error expected){}
        trace.executed(step,home,true);
        trace.observed(true);
        assert trace.canBack() && trace.history().get(0).contains("screen changed");
        assert AgentStep.parse("{\"tool\":\"back\"}",goal,home,true)!=null;
        ScreenBinding search=new ScreenBinding("t","go",1,"fixture / 4","s",1,100,Arrays.asList(
            new ScreenBinding.Anchor("n1","Search","search","",0,0,90,90,"Search","search",0,0,90,90,false,""),
            new ScreenBinding.Anchor("n2","Aurora forecast","text","",0,90,90,180,"","",0,0,0,0,false,"")));
        String query="{\"tool\":\"search\",\"id\":\"n1\",\"text\":\"Aurora\"}";
        assert AgentStep.parse(query,goal,search,false)!=null;
        assert AgentStep.parse(query.replace("Aurora","not in user goal"),goal,search,false)==null;
        assert AgentStep.parse(query,goal,home,false)==null;
        assert AgentStep.parse("{\"tool\":\"finish\",\"id\":\"n2\"}",goal,search,false)!=null;
        assert AgentStep.parse("{\"tool\":\"finish\",\"id\":\"n1\"}",goal,search,false)==null;
        for(int i=0;i<3;i++){trace.executed(step,home,true);trace.observed(false);}
        assert trace.stalled();
        String down="{\"tool\":\"scroll\",\"text\":\"down\"}";
        assert AgentStep.parse(down,goal,home,false)==null;
        ScreenBinding list=new ScreenBinding("t","go",1,"fixture / 4","s",1,100,home.anchors,false,false,true);
        assert AgentStep.parse(down,goal,list,false)!=null;
        assert AgentStep.parse(down.replace("down","up"),goal,list,false)==null;
        AgentTrace fallback=new AgentTrace();
        assert fallback.reserve(step,home);
        fallback.executed(step,home,true);
        fallback.observed(true);
        assert !new ActionMenu(goal,search,fallback).canAutoBack(search);
        assert !new ActionMenu(goal,home,fallback).canAutoBack(home);
        ScreenBinding branch=screen("Other");
        assert new ActionMenu(goal,branch,fallback).canAutoBack(branch);
        AgentStep back=new AgentStep("back","","");
        fallback.executed(back,branch,false);
        assert fallback.canBack();
        fallback.executed(back,branch,true);
        fallback.observed(true);
        assert !fallback.canBack();
        assert !fallback.reserve(step,home) && !new ActionMenu(goal,home,fallback).permits(step);
        assert fallback.reserve(step,branch);
        for(boolean swap:new boolean[]{false,true}){
            AgentTrace trial=new AgentTrace();
            ScreenBinding parent=swap?screen("Billing","Returns"):screen("Returns","Billing");
            AgentStep wrong=new AgentStep("tap",swap?"n1":"n2","");
            trial.executed(wrong,parent,true);
            trial.observed(true);
            assert trial.parentOptions().equals(Arrays.asList("Billing","Returns"));
            ScreenBinding editor=new ScreenBinding("t","go",1,"example / 1","editor",1,100,branch.anchors,false,false,false,true);
            assert !new ActionMenu(goal,editor,trial).permits(back);
            trial.executed(back,branch,true);
            trial.observed(true);
            ScreenBinding shuffled=swap?screen("Returns","Billing"):screen("Billing","Returns");
            ActionMenu next=new ActionMenu(goal,shuffled,trial);
            assert !next.targets.containsKey(swap?"n2":"n1");
            assert next.targets.containsKey(swap?"n1":"n2");
            assert !next.tools.contains("back");
        }
        AgentTrace recovered=new AgentTrace();
        ScreenBinding start=screen("Albums","Artists","Songs");
        recovered.executed(new AgentStep("tap","n1",""),start,true);
        recovered.observed(true);
        recovered.executed(back,branch,true);
        recovered.observed(true);
        assert recovered.triedTap(screen("Artists","Songs","Albums","Genres"),"n3");
        assert !recovered.triedTap(screen("Artists","Songs","Albums","Genres"),"n1");
        assert !recovered.triedTap(screen("Artists","Albums","Albums","Songs"),"n2");
        assert !recovered.triedTap(screen("Artists","Albums","Books","Genres"),"n2");
        assert !recovered.triedTap(screen("Artists","Albums"),"n2");
        AgentTrace idle=new AgentTrace();
        idle.executed(new AgentStep("wait","",""),list,true);
        idle.observed(false);
        assert idle.waitedWithoutChange();
        assert AppGoal.route("Search for coffee in Delhi",true)==null;
        assert AppGoal.route("Use Fixture Video to find Aurora",true)!=null;
        for(int i=0;i<10;i++)trace.rejected("retry "+i);
        assert trace.history().size()==6;
    }
    private static void clarification()throws Exception{
        AppGoal goal=AppGoal.route("Open Fixture Video and find the forecast",true);
        ScreenBinding screen=screen("Library");
        String ask="{\"tool\":\"ask\",\"text\":\"Which forecast should I find?\"}";
        AgentStep question=AgentStep.parse(ask,goal,screen,false);
        assert question!=null && question.tool.equals("ask");
        ScreenBinding options=screen("Weekend","Today","Send","OTP","Today");
        AgentTrace trace=new AgentTrace();
        ActionMenu menu=new ActionMenu(goal,options,trace);
        String pair=ask.substring(0,ask.length()-1)+",\"choices\":[\"n2\",\"n1\"]}";
        GoalPlan.Reply numberedReply=GoalPlan.parse(pair,goal,options,trace,menu);
        AgentStep numbered=numberedReply.action;
        SpokenPair spoken=numberedReply.options;
        ScreenBinding.Anchor second=spoken.select("the second one, please");
        assert second.itemLabel.equals("Weekend");
        assert spoken.select("no, actually the second one")==second;
        assert spoken.select("second and send")==null;
        assert spoken.select("option two")==second;
        assert spoken.select("third")==null;
        assert new SpokenPair(options.window,screen("Second","First").anchors).select("first")==null;
        assert spoken.resolve(second,screen("Today","Weekend"),goal,trace).id.equals("n2");
        ScreenBinding.Anchor original=new ScreenBinding.Anchor("n1","Weekend","button","g1",0,0,300,80,"Weekend","Button",0,0,300,80,true,"");
        ScreenBinding.Anchor moved=new ScreenBinding.Anchor("n2","Weekend","button","g2",0,90,300,170,"Weekend","Button",0,90,300,170,true,"");
        SpokenPair grouped=new SpokenPair(options.window,Arrays.asList(original,item(2,"Today")));
        ScreenBinding refreshed=new ScreenBinding("t","go",1,options.window,"d",1,100,Arrays.asList(item(1,"Today"),moved));
        assert grouped.resolve(original,refreshed,goal,trace).id.equals("n2");
        assert grouped.resolve(original,screen("Weekend","Today"),goal,trace)==null;
        assert spoken.resolve(second,screen("Today","Monday"),goal,trace)==null;
        assert spoken.resolve(second,screen("Weekend","Weekend"),goal,trace)==null;
        assert spoken.resolve(second,new ScreenBinding("t","go",1,"other / 1","d",1,100,options.anchors),goal,trace)==null;
        assert numbered.text.equals("Which forecast should I find — 1. Today or 2. Weekend?");
        for(String id:new String[]{"n2","n3","n4","n5","n99"}){
            try{GoalPlan.parse(pair.replace("n1",id),goal,options,trace,menu);throw new AssertionError(id);}
            catch(VisualJson.Error expected){}
        }
        for(String bad:new String[]{"What is the OTP?","What is your password?","Which one? Are you sure?",
            "Can I grant permission?","Which one","Send me a PIN?","Which number 5551234567?"})
            assert AgentStep.parse(ask.replace(question.text,bad),goal,screen,false)==null:bad;
        for(String bad:new String[]{"cancel","stop","never mind","OTP 765432","123456","   ","my password"})
            assert !goal.clarifications.answer(question.text,bad):bad;
        assert goal.clarifications.context().isEmpty();
        ScreenBinding field=new ScreenBinding("t","go",1,"example / 1","s",1,100,Arrays.asList(
            new ScreenBinding.Anchor("n1","Search","search","",0,0,90,90,"Search","search",0,0,90,90,false,"")));
        String query="{\"tool\":\"search\",\"id\":\"n1\",\"text\":\"Aurora\"}";
        assert AgentStep.parse(query,goal,field,false)==null;
        assert goal.clarifications.answer(question.text,"Aurora");
        assert AgentStep.parse(ask,goal,screen,false)==null;
        assert AgentStep.parse(query,goal,field,false)!=null;
        assert goal.matchesEvidence("Aurora");
        assert goal.clarifications.answer("Which city?","Paris");
        assert goal.clarifications.answer("Which day?","Tomorrow");
        assert !goal.clarifications.available();
        assert !goal.clarifications.answer("What time?","noon");
        assert AppGoal.route(goal.request,true).clarifications.context().isEmpty();
        assert AgentStep.parse("{\"tool\":\"tap\",\"id\":\"n1\"}",goal,screen("Send"),false)==null;
        System.out.println("Clarification safety, context, refinement, task isolation and limits passed");
    }
    private static void pictures(){
        List<ScreenBinding.Anchor> items=new ArrayList<>();
        for(String label:new String[]{"Image of 7 Reasons You Should Adopt a Cat","Image of Domestic cat","Image of Sponsored content"}){
            assert ImageRequest.picture("android.widget.Button",label,300,200,1080);
            items.add(new ScreenBinding.Anchor("n"+(items.size()+1),label,"photo","",0,0,300,200,label,"Button",0,0,300,200,true,label));
        }
        ScreenBinding frame=new ScreenBinding("t","go",0,"browser / 1","digest",1,100,items);
        assert !ImageRequest.picture("Button","Images",300,100,1080);
        assert !ImageRequest.picture("ImageButton","Back",96,96,1080);
        for(String command:new String[]{"Click on an image","tap the first picture","Please open a photo","click any one of these pictures","click on any picture on the screen"}){
            AppGoal g=AppGoal.route(command,false);
            assert g!=null && g.image.choose(g,frame)!=null && g.image.choose(g,frame).id.equals("n1"):command;
        }
        for(String command:new String[]{"Tap the 2nd image","click image 2","tap picture number two","select the domestic cat picture","open the picture of a domestic cat"}){
            AppGoal g=AppGoal.route(command,true);
            assert g!=null && g.image.choose(g,frame)!=null && g.image.choose(g,frame).id.equals("n2"):command;
        }
        for(String command:new String[]{"tap Images","don't tap the image","click an image then send it","search for a picture","open Photos"}){
            assert AppGoal.route(command,false)==null:command;
        }
        for(String command:new String[]{"tap the cat picture","click image 12","tap third photo","click the dog picture"}){
            AppGoal g=AppGoal.route(command,false);
            assert g.image.choose(g,frame)==null:command;
            assert g.clarifications.answer("Which picture?","The second one");
            assert g.image.choose(g,frame).id.equals("n2");
        }
        assert AppGoal.route("Open YouTube and search for the second image",true).image==null;
    }

    private static void recentTurns(){
        RecentTurns turns=new RecentTurns();
        for(int i=0;i<4;i++)turns.add("chat","q"+i,"a"+i,"",i*1000);
        List<Map<String,String>> recent=turns.read("chat","",4000);
        assert recent.size()==3;
        assert recent.get(0).get("request").equals("q1");
        assert recent.get(2).get("answer").equals("a3");
        assert turns.read("chat","",181000).size()==2;
        turns.add("chat","Which option?","Green","screenA",181001);
        assert turns.visual("chat",181002);
        assert turns.read("chat","screenA",181003).size()==3;
        assert turns.read("chat","screenB",181003).size()==2;
        assert turns.read("chat","",181003).size()==2;
        assert turns.read("another provider","",181004).isEmpty();
        assert turns.read("chat","screenA",181005).isEmpty();
        turns.add("chat","Hello","Hi","",181006);
        turns.add("chat","Contact me","name@example.com","",181007);
        assert turns.read("chat","",181008).isEmpty();
        turns.add("chat","Hello","Hi","",181009);
        turns.clear();
        assert turns.read("chat","",181010).isEmpty();
        turns.add("A","first question","reply","",1);
        turns.add("A","screen question","visible text","digest",2);
        turns.transfer("A","B",3);
        assert turns.read("B","digest",4).size()==1;
        assert turns.read("B","digest",4).get(0).get("answer").equals("reply");
        assert RecentTurns.pictureReference("No, the second one").equals("tap the second picture");
        assert RecentTurns.pictureReference("do not tap the second one").isEmpty();
        assert RecentTurns.correction("No, I meant Mars");
        assert !RecentTurns.correction("No, stop listening");
        assert !RecentTurns.correction("Actually my OTP is 112233");
        assert RecentTurns.clearCommand("Clear conversation.");
        assert RecentTurns.followUp("Make it shorter");
        assert RecentTurns.followUp("Tell me more");
        assert !RecentTurns.followUp("Open Camera");
    }

    private static void draftEvidence() throws Exception {
        AppGoal draft=AppGoal.route("Open Fixture Video to Sky atlas and draft an email about the result",true);
        assert draft!=null && draft.draftResult && draft.topic.equals("Sky atlas");
        String finish="{\"tool\":\"finish\",\"id\":\"n1\"}";
        ScreenBinding.Anchor title=new ScreenBinding.Anchor("n1","Sky atlas","text","",0,0,90,90,"","",0,0,0,0,false,"");
        ScreenBinding.Anchor copy=new ScreenBinding.Anchor("n2","Sky atlas","text","",0,90,90,180,"","",0,0,0,0,false,"");
        ScreenBinding one=new ScreenBinding("t","go",1,"fixture / 4","s",1,100,Collections.singletonList(title));
        ScreenBinding two=new ScreenBinding("t","go",1,"fixture / 4","d",1,100,Arrays.asList(title,copy));
        assert AgentStep.parse(finish,draft,one,false)!=null;
        assert AgentStep.parse(finish,draft,two,false)==null : "ambiguous draft label";
        assert AgentStep.parse(finish.replace("n1","n2"),draft,two,false)==null;
        AppGoal ordinary=AppGoal.route("Open Fixture Video to Sky atlas",true);
        assert AgentStep.parse(finish,ordinary,two,false)!=null : "preserve ordinary navigation";
        assert AgentStep.parse(finish,draft,screen("Sky atlas"),false)==null;
    }

    private static void compoundDraftGoal(){
        String[] valid={
            "Open Fixture Video and find Aurora and draft an email about the result",
            "In Fixture Video, find Harbor and draft an email about it",
            "Find Orchard in Fixture Video, and draft an email regarding the public result",
            "Open Fixture Video and find Nova, then draft an email about that result",
            "Open Fixture Video and find Nova and write an email about the title",
            "Find Nova in Fixture Video and compose an email about it"
        };
        for(String request:valid){
            AppGoal goal=AppGoal.route(request,true);
            assert goal!=null && goal.draftResult && goal.app.equals("Fixture Video") && !goal.media && goal.image==null:request;
            assert !goal.request.contains("draft") && !goal.request.contains("email") && !goal.request.contains("compose"):goal.request;
            assert goal.topic!=null && !goal.topic.contains("draft") && !goal.topic.contains("email"):goal.topic;
            assert AppGoal.route(request,false)==null:request;
        }
        AppGoal open=AppGoal.route("Open Fixture Video and find Aurora and draft an email about the result",true);
        assert open.request.equals("Open Fixture Video and find Aurora"):open.request;
        assert open.topic.equals("find Aurora"):open.topic;
        AppGoal inside=AppGoal.route("In Fixture Video, find Harbor and draft an email about it",true);
        assert inside.request.equals("In Fixture Video, find Harbor"):inside.request;
        AppGoal suffix=AppGoal.route("Find Orchard in Fixture Video, and draft an email regarding the public result",true);
        assert suffix.request.equals("Find Orchard in Fixture Video"):suffix.request;
        for(String bad:new String[]{
            "Find Aurora and draft an email about the result",
            "Open Fixture Video and find Aurora and draft an email to alex@example.com about the result",
            "Open Fixture Video and find Aurora and draft an email to Alex about the result",
            "Open Fixture Video and find Aurora and send an email about the result",
            "Open Fixture Video and delete Aurora and draft an email about it",
            "Open Fixture Video and find Aurora and draft a message about the result",
            "Open Fixture Video and find Aurora and draft an email about the result and send it",
            "Open Fixture Video and find Aurora and draft an email about the weather",
            "Open Fixture Video and find Aurora and open Settings and draft an email about it",
            "Open YouTube and play jazz and draft an email about the result",
            "Open Fixture Video and find Aurora; draft an email about it",
            "Draft an email about the result",
            "Open Fixture Video and find Aurora and draft an email about it to Sam"
        }) assert AppGoal.route(bad,true)==null:bad;
        AppGoal normal=AppGoal.route("Open Fixture Video and find Aurora",true);
        assert normal!=null && !normal.draftResult && normal.request.equals("Open Fixture Video and find Aurora");
        AppGoal history=AppGoal.route("Open Fixture Video and go to History",true);
        assert history!=null && !history.draftResult;
    }

    public static void main(String[] args)throws Exception{
        recentTurns();
        pictures();
        modelLoop();
        clarification();
        assert ScreenBinding.navigationLabel("a.b","a.b:id/action_search").equals("Search");
        for(String id:new String[]{"x:id/action_search","a.b:id/search_send","a.b:id/confirm","a.b:id/search_123",null})
            assert ScreenBinding.navigationLabel("a.b",id).isEmpty();
        NavigationMemory memory=new NavigationMemory();
        List<String> steps=Arrays.asList("tap","back","untrusted text","tap","tap","search");
        memory.remember("one","go",7,10,steps);
        assert memory.hint("two","go",7,11).isEmpty();
        assert memory.hint("one","go",7,11).equals(Arrays.asList("tap","tap","search"));
        assert memory.hint("one","go",8,12).isEmpty();
        assert memory.hint("one","go",7,13).isEmpty();
        memory.remember("one","go",7,10,steps);
        assert memory.hint("one","go",7,10+RecentTurns.TTL).isEmpty();
        memory.remember("one","go",7,10,steps);
        assert memory.hint("one","other",7,11).isEmpty();
        AppGoal board=AppGoal.route("Open Fixture Video and find Aurora and put it on a new whiteboard",true);
        assert board!=null && board.destination==AppGoal.Destination.BOARD && !board.request.contains("whiteboard");
        assert board.destination.accepts("create a new board") && !board.destination.accepts("prepare draft");
        AppGoal checklist=AppGoal.route("In Fixture Video, find Harbor then add the result to a new checklist",true);
        assert checklist!=null && checklist.destination==AppGoal.Destination.LIST;
        assert checklist.destination.accepts("create checklist") && !checklist.destination.accepts("create board");
        assert AppGoal.route("In Fixture Video, find Harbor then add the result to a new checklist",false)==null;
        String browse="In Gallery, find Winter";
        for(String suffix:new String[]{" and create a new whiteboard with it",", then make a new board from that title",
                " and write the result onto a new board"}){
            AppGoal local=AppGoal.route(browse+suffix,true);
            assert local!=null && local.destination==AppGoal.Destination.BOARD && local.request.equals(browse);
            assert !local.destination.accepts("yes") && !local.destination.accepts("create checklist");
            assert AppGoal.route(browse+suffix,false)==null;
        }
        AppGoal list=AppGoal.route(browse+" and use that result to make a new checklist",true);
        assert list!=null && list.destination==AppGoal.Destination.LIST && list.request.equals(browse);
        for(String suffix:new String[]{" and create a new board with it and delete it",
                " and do not create a new board with it", " and put it on a new board or checklist"," and create a new board with it for Dana",
                " and put it on a new board and create a new checklist with it",
                " and make a new board from it and draft an email about it"}){
            assert AppGoal.route(browse+suffix,true)==null:suffix;
        }
        compoundDraftGoal();
        draftEvidence();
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
        goal.record("search",feed,true);
        ScreenBinding results=screen("Join","Ocean waves 5 minutes 10K views","Action menu","Oceans - play video");
        Map<String,String> next=goal.choices(results);
        assert next.keySet().equals(new LinkedHashSet<>(Arrays.asList("n2","n4","scroll"))):next;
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
