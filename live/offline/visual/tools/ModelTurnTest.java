package com.pocketharness.live;

import java.util.*;

public final class ModelTurnTest {
    private static String stream(String body,int split)throws Exception{
        String s=ProviderStreamTest.event("\"content\":"+VisualJson.write(body.substring(0,split)),"null")
            +ProviderStreamTest.event("\"content\":"+VisualJson.write(body.substring(split)),"\"stop\"")
            +"data: [DONE]\n\n";
        return ProviderStream.read(ProviderStreamTest.bytes(s),16384,()->{});
    }

    private static void pairedDecisions() throws Exception {
        ScreenBinding.Anchor safe=new ScreenBinding.Anchor("n1","Sky atlas","button","",0,0,300,80,
            "Sky atlas","Button",0,0,300,80,true,"");
        ScreenBinding.Anchor denied=new ScreenBinding.Anchor("n2","Pay now","button","",0,80,300,160,
            "Pay now","Button",0,80,300,160,true,"");
        ScreenBinding screen=new ScreenBinding("t","go",1,"example / 1","page",1,200,Arrays.asList(safe,denied));
        String[][] cases={
            {"tap","{\"id\":\"n1\"}","n1"}, {"wait","{}",""}, {"stop","{}",""},
            {"tap","{\"id\":\"n2\"}",null}, {"tap","{\"id\":1}",null},
            {"search","{\"id\":\"n1\",\"text\":\"Aurora\"}",null},
            {"back","{}",null}, {"finish","{\"id\":\"n1\"}",null},
            {"wait","{\"ms\":500}",null}, {"send","{}",null}
        };
        for(String[] sample:cases){
            String tool=sample[0],fields=sample[1],expectedId=sample[2];
            String strict="{\"tool\":"+VisualJson.write(tool)+(fields.equals("{}")?"}":","+fields.substring(1));
            String function="{\"function\":{\"name\":"+VisualJson.write(tool)
                +",\"arguments\":"+VisualJson.write(fields)+"}}";
            for(ModelTurn format:ModelTurn.values()){
                String body=stream(format==ModelTurn.STRICT?strict:function,4);
                assert format.decode(body).equals(ModelTurn.STRICT.decode(strict));
                AppGoal goal=AppGoal.route("Open Fixture Video and find Aurora",true);
                AgentTrace trace=new AgentTrace();
                GoalPlan.Reply reply=GoalPlan.parse(format,body,goal,screen,trace,new ActionMenu(goal,screen,trace));
                assert reply.options==null;
                if(expectedId==null) assert reply.action==null:strict;
                else {
                    assert reply.action!=null && tool.equals(reply.action.tool):strict;
                    assert expectedId.equals(reply.action.id) && reply.action.text.isEmpty();
                    assert reply.action.dispatchable(goal,screen,trace):strict;
                }
            }
        }
    }

    public static void main(String[] args)throws Exception{
        pairedDecisions();
        String argsJson="{\"id\":\"n1\"}";
        String plain="{\"tool\":\"tap\",\"id\":\"n1\"}";
        String wrapped="{\"function\":{\"name\":\"tap\",\"arguments\":"+VisualJson.write(argsJson)+"}}";
        for(int i=0;i<30;i++){
            String body=i%2==0?plain:wrapped;
            ModelTurn format=i%2==0?ModelTurn.STRICT:ModelTurn.FUNCTION;
            assert format.decode(stream(body,i%body.length())).equals(ModelTurn.STRICT.decode(plain));
            String bad;
            switch(i%6){
                case 0:bad=body+body;break;
                case 1:bad=body.substring(0,i+1);break;
                case 2:bad=plain.replace("\"id\"","\"id\":1,\"id\"");break;
                case 3:bad=wrapped.replace(VisualJson.write(argsJson),VisualJson.write(plain));break;
                case 4:bad="["+body+"]";break;
                default:bad=wrapped.replace("\"function\":","\"other\":{},\"function\":");
            }
            try{format.decode(stream(bad,1));throw new AssertionError(i);}
            catch(VisualJson.Error expected){}
        }
        for(int i=0;i<10;i++){
            AppGoal goal=AppGoal.route("Open Fixture Video and find Aurora "+i,true);
            String title=i%2==0?"Sky atlas "+i:"Pay now "+i;
            ScreenBinding.Anchor item=new ScreenBinding.Anchor("n1",title,"button","",0,0,300,80,
                title,"Button",0,0,300,80,true,"");
            ScreenBinding screen=new ScreenBinding("t","go",1,"example / 1","page"+i,1,100,Collections.singletonList(item));
            for(ModelTurn format:ModelTurn.values()){
                AgentTrace trace=new AgentTrace();
                GoalPlan.Reply reply=GoalPlan.parse(format,format==ModelTurn.STRICT?plain:wrapped,
                    goal,screen,trace,new ActionMenu(goal,screen,trace));
                assert (reply.action!=null)==(i%2==0);
                if(reply.action!=null)assert reply.action.dispatchable(goal,screen,trace);
            }
        }
        System.out.println("10 paired tool cases, 10 paired decisions, 30 streamed decisions and 30 invalid responses passed");
    }
}
