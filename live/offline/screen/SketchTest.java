package com.pocketharness.live;
import java.util.*;

public final class SketchTest {
    public static void main(String[] args){
        for(String s:new String[]{"actually put a bell instead of a text","if the order is ready then ring the bell","there is no link between them"})
            assert !Sketch.stopSharing(s):s;
        for(String s:new String[]{"stop sharing","go offline","don't send this","keep it private","no thanks","wait","please stop","turn off deep seek","off the record"})
            assert Sketch.stopSharing(s):s;
        assert LiveRules.cancelled("Actually call someone instead");
        assert Sketch.controlPreview("draw with deep");
        assert Sketch.controlPreview("draw with deep seek");
        assert Sketch.drawingMode("draw with deep seek");
        assert !Sketch.drawingMode("draw with deep blue");
        assert !Sketch.controlPreview("draw a box called checkout");
        assert Sketch.request("Start a diagram");
        assert Sketch.request("Open a whiteboard and draw what I'm saying");
        assert Sketch.request("Draw along");
        assert !Sketch.request("Do not open a diagram");
        Sketch direct=new Sketch().direct("The user sends audio and video to the model")
            .direct("The model produces text and actions").direct("Actions go to the phone")
            .direct("The phone sends feedback to the model");
        Sketch input=new Sketch().preview("the user sense audio and video to the model",true);
        Sketch output=input.preview("the model son's actions to the computer",true);
        assert output.edges()==6 && input.edges()==4;
        for(boolean assisted:new boolean[]{true,false}){
            assert output.preview("the computer sends feedback to the mods",assisted)==null;
            assert output.preview("the computer sends feedback to the model",assisted).edges()==8;
            assert output.labels.size()==6 && output.edges()==6;
        }
        assert output.direct("the model son's actions to the computer")==null;
        assert output.direct("the computer sends feedback to the mods").find("mods")>=0;
        assert direct.labels.size()==8 && direct.edges()==9;
        for(String[] link:new String[][]{{"user","audio"},{"user","video"},{"audio","model"},{"video","model"},
            {"model","text"},{"model","actions"},{"actions","phone"},{"phone","feedback"},{"feedback","model"}})
            assert direct.links[direct.find(link[0])][direct.find(link[1])];
        for(String raw:new String[]{"sometimes the user sends a question to the phone","does the phone go to the model",
                "the model produces images only when online","actually the model produces video","it produces sound",
                "before the model produces sound","the model never produces sound","sound goes to the model?",
                "the model produces sound and then the user gets a text","actions go to the phone",
                "a human checks the actions before the phone gets them","the model produces text or speech",
                "make sure the user sends feedback to the model","rename the model to server"})
            assert direct.direct(raw)==null:raw;
        assert new Sketch().apply("add phone order").direct("order goes to the kitchen")==null;
        Sketch flow=new Sketch().apply("connect draft to publish");
        Sketch step=SketchEdit.parse(flow,"insert review between draft and publish").result;
        Sketch optional=step.reconcile(flow,"sometimes an editor reads it first");
        assert optional.edges()==3 && optional.links[0][1] && step.edges()==2 && flow.edges()==1;
        for(String line:new String[]{"review is not optional","sometimes review is mandatory","review is required","review is never optional"})
            assert step.reconcile(flow,line)==step;
        Sketch more=new Sketch(step);more.links[1][0]=true;
        assert more.reconcile(flow,"optional review")==more;
        Sketch a=new Sketch().apply("we start with the user");
        Sketch b=a.apply("The user sends audio and video to the model.");
        assert b.labels.size()==4 && b.edges()==4:b.labels;
        assert b.levels()[b.find("audio")]==b.levels()[b.find("video")];
        Sketch c=b.apply("The model sends actions to the computer");
        Sketch d=c.apply("The computer sends feedback to the model");
        Sketch heard=b.apply("the model sense actions to the computer").apply("the computer sends feed back to the model");
        assert heard.edges()==8 && heard.find("feedback")>=0;
        assert d.edges()==8 && d.labels.size()==7:d.labels;
        assert d.levels()[d.find("feedback")]>d.levels()[d.find("model")];
        Sketch e=d.apply("Rename the computer to the phone");
        assert e.edges()==8 && e.find("phone")==d.find("computer") && d.find("phone")==-1;
        assert e.apply("Disconnect feedback from the model").edges()==7;
        assert e.apply("Connect feedback to the model").edges()==8;
        assert e.apply("delete my photos")==null;
        Sketch f=new Sketch().apply("Audio and video both go into the model").apply("It produces text and actions");
        assert f.edges()==4 && f.labels.size()==5:f.labels;
        assert f.apply("rename my house to lake")==null;
        System.out.println("Speech diagram branches, convergence, cycle, reference, correction and undo snapshots passed");
    }
}
