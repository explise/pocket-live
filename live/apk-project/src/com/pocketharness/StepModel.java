package com.pocketharness.live;
import java.io.*;
/** Screen and history features in the same order as offline/screen/train.py. */
final class StepModel {
    private final String[] actions=new String[7];
    private final float[] w=new float[391];
    // Public builds do not bundle the optional trained step classifier.
    StepModel() {}
    StepModel(InputStream stream)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream))){
            if(in.readInt()!=0x53545031)throw new IOException("Policy format");
            for(int i=0;i<actions.length;i++)actions[i]=in.readUTF();
            for(int i=0;i<w.length;i++)w[i]=in.readFloat();
            if(in.read()!=-1)throw new IOException("Policy dimensions");
        }
    }
    String predict(boolean same,boolean ready,int count,boolean reached,boolean pressed,
            boolean expired,boolean more,boolean first){
        if(actions[0]==null){
            if(!same)return first && !expired?"observe":"interrupted";
            if(ready && reached)return more?"advance":"verified";
            if(expired)return "recover";
            if(!ready || pressed || count==0)return "observe";
            if(count==1)return "press";
            return count>=2 && count<=5?"choose":"recover";
        }
        int[] x={same?1:0,ready?1:0,Math.min(count,2),reached?1:0,pressed?1:0,expired?1:0,more?1:0,first?1:0};
        float[] hidden=new float[24],scores=new float[7];
        int n=0;
        for(int v:x)for(int j=0;j<24;j++)hidden[j]+=w[n++]*v;
        for(int j=0;j<24;j++)hidden[j]=Math.max(0,hidden[j]+w[n++]);
        for(float v:hidden)for(int j=0;j<7;j++)scores[j]+=w[n++]*v;
        int best=0;
        for(int j=0;j<7;j++){
            scores[j]+=w[n++];
            if(scores[j]>scores[best])best=j;
        }
        return actions[best];
    }
}
