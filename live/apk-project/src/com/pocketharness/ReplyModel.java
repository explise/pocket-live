package com.pocketharness.live;

import java.io.*;
import java.util.*;

/** A small, local intent head for response cards. It cannot emit executable UI code. */
final class ReplyModel {
    final String[] kinds;
    final float[] bias;
    final Map<String,float[]> features=new HashMap<>();

    ReplyModel(InputStream file) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(file))) {
            if(in.readInt()!=0x52455031)throw new IOException("Wrong reply model");
            int classes=in.readInt(),count=in.readInt();
            if(classes<2 || classes>20 || count<1 || count>10000)throw new IOException("Invalid size");
            kinds=new String[classes];bias=new float[classes];
            for(int i=0;i<classes;i++){kinds[i]=in.readUTF();bias[i]=in.readFloat();}
            for(int i=0;i<count;i++){
                String token=in.readUTF();
                float[] vec=new float[classes];
                for(int j=0;j<classes;j++)vec[j]=in.readFloat();
                features.put(token,vec);
            }
        }
    }

    String choose(String text) {
        String s=text.toLowerCase(Locale.US).trim();
        if(s.length()>120 || LiveRules.cancelled(s)
                || s.matches(".*\\d.*|.*\\b(open|launch|tap on|type|press|then|and|delete|buy|send|settings|go|minutes?|seconds?|hours?|at|for the|tomorrow|tonight|morning|weekdays?|today|disable|turn|show my alarms)\\b.*")
                || s.matches("^(tap|highlight|select|swipe|scroll|search|click|show alarms)\\b.*")) return "other";
        String[] words=s.split("[^a-z]+");
        Set<String> tokens=new HashSet<>();
        for(int i=0;i<words.length;i++){
            tokens.add(words[i]);
            if(i>0)tokens.add(words[i-1]+"_"+words[i]);
        }
        int n=0;
        float[] z=new float[kinds.length];
        for(String token:tokens){
            float[] w=features.get(token);
            if(w==null)continue;
            n++;
            for(int j=0;j<z.length;j++)z[j]+=w[j];
        }
        if(n==0)return "other";
        int top=0;
        for(int j=0;j<z.length;j++){
            z[j]=(float)(bias[j]+z[j]/Math.sqrt(n));
            if(z[j]>z[top])top=j;
        }
        double denom=0;
        for(float x:z)denom+=Math.exp(x-z[top]);
        return 1/denom>.70?kinds[top]:"other";
    }
}
