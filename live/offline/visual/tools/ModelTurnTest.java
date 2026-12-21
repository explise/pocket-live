package com.pocketharness.live;

import java.util.*;

public final class ModelTurnTest {
    private static String stream(String body,int split)throws Exception{
        String s=ProviderStreamTest.event("\"content\":"+VisualJson.write(body.substring(0,split)),"null")
            +ProviderStreamTest.event("\"content\":"+VisualJson.write(body.substring(split)),"\"stop\"")
            +"data: [DONE]\n\n";
        return ProviderStream.read(ProviderStreamTest.bytes(s),16384,()->{});
    }

    public static void main(String[] args)throws Exception{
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
        System.out.println("10 paired decisions, 30 streamed decisions and 30 invalid responses passed");
    }
}
