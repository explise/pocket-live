package com.pocketharness.live;

import org.json.*;
import org.vosk.*;

/** Audition short phone commands with silence, out-of-domain and cancellation alternatives. */
final class AudioGrammar {
    static final String grammar=grammar();
    private static String grammar(){
        JSONArray out=new JSONArray();
        for(String noun:new String[]{"volume","speaker volume","music volume","media volume","audio","music","sound","speakers"}){
            for(String action:new String[]{"mute","silence","turn off","shut down","turn up","raise","increase","lower","reduce","turn down","slow down","decrease"}){
                out.put(action+" "+noun);
                out.put(action+" the "+noun);
            }
            for(String suffix:new String[]{"up","down","increase","decrease","off"})out.put(noun+" "+suffix);
        }
        for(String phrase:new String[]{"[unk]","please","please turn","please reduce","please raise","please lower","please mute",
            "can you","could you","turn the volume","the current music","the volume of the music","my media volume",
            "don't","do not","no","never","cancel","stop","not now","after","before","for","until","hour","minutes","seconds",
            "settings","what is","where is","change","how to","by","to","percent","microphone","notification","alarm","ring","call","talk","quiet","speak","play","search","open","on","un mute","set","time","turn on"})out.put(phrase);
        return out.toString();
    }
    static final class Result {
        final String words;
        final double confidence;
        Result(String text,double score){words=text;confidence=score;}
    }
    static Result check(Model model,short[] samples,int n) throws Exception{
        try(Recognizer r=new Recognizer(model,16000,grammar)){
            r.setWords(true);
            boolean end=r.acceptWaveForm(samples,n);
            JSONObject result=new JSONObject(end?r.getResult():r.getFinalResult());
            JSONArray words=result.optJSONArray("result");
            double min=words==null || words.length()==0?0:1;
            if(words!=null)for(int i=0;i<words.length();i++)min=Math.min(min,words.getJSONObject(i).optDouble("conf",0));
            return new Result(result.optString("text").trim(),min);
        }
    }
}
