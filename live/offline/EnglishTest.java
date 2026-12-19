package com.pocketharness.live;
import java.io.*;
import java.util.*;
public class EnglishTest {
 public static void main(String[] args) throws Exception {
    English model=new English();
    for(String bad:new String[]{"Don't tap Send","never open clock","Tap Ocean no wait","what happens if I tap Home","open settings then buy it","Go back and then delete account","tap Pay now","do not go back","cancel","Open Clock then then","Tap a; tap b","tap ocean instead of forest","turn off my wifi","¡Hola!","Should I click camera?"})
        assert model.plan(bad).isEmpty():bad;
    for(String good:new String[]{"Open Clock","Go home","Go back","Tap Forest","Where is Ocean?","highlight Camera","Press it","Type hello","What can I tap?","What did I just tap?","Select the other one","Scroll down","read this screen"})
        assert model.plan(good).size()==1:good;
    assert model.plan("Open Settings then tap Display").size()==2;
    assert model.plan("Highlight Forest and then tap it").size()==2;
    assert model.plan("Go back then go home then go back then go home then go back").isEmpty();
    assert model.select("Display",Arrays.asList("Privacy","Display settings"),false)==1;
    assert model.select("Ocean",Arrays.asList("Ocean","Ocean"),false)==-2;
    assert model.select("wifi",Arrays.asList("Disable WiFi","Bluetooth"),false)==-1;
    assert model.select("Clock",Arrays.asList("Notes","Clock"),false)==1;
    long[] timings=new long[500];
    for(int i=0;i<timings.length;i++){
        long begin=System.nanoTime();
        model.plan("Bring up Settings then tap Display");
        timings[i]=(System.nanoTime()-begin)/1000;
    }
    Arrays.sort(timings);
    System.out.println("Planner median "+timings[250]+" us, p95 "+timings[475]+" us");
    System.out.println("English tests passed");
 }
}
