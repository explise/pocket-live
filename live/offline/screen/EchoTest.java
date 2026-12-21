package com.pocketharness.live;
import java.util.*;
import java.nio.*;
import java.nio.file.*;
import java.io.*;

public class EchoTest {
    public static void main(String[] args)throws Exception{
        String dataset=args.length>0?args[0]:"68";
        List<Long> times=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new FileInputStream("interrupt"+dataset+".dat"));
            DataOutputStream out=new DataOutputStream(new FileOutputStream("filtered"+dataset+".dat"))){
            for(String row:Files.readAllLines(Paths.get("measured"+dataset+".log"))){
                boolean expected=in.readBoolean();byte[] raw=new byte[in.readInt()];in.readFully(raw);
                String name=row.split(" ")[0].replace("echo_","").split("_")[0];
                if(!name.matches("inputs|outputs|path"))name="path";
                byte[] ref=Files.readAllBytes(Paths.get(name+"-24000-2-1.pcm"));
                ReplyEcho echo=new ReplyEcho();echo.begin(24000,2,1);echo.append(ref);
                ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
                short[] data=new short[800],direct=new short[800];
                for(int offset=0;offset<raw.length;offset+=1600){
                    int n=Math.min(800,(raw.length-offset)/2);
                    for(int i=0;i<n;i++)data[i]=b.getShort(offset+2*i);
                    System.arraycopy(data,0,direct,0,n);
                    long t=System.nanoTime();
                    echo.direct(direct,n);
                    echo.filter(data,n,direct);
                    times.add(System.nanoTime()-t);
                    for(int i=0;i<n;i++)b.putShort(offset+2*i,data[i]);
                }
                out.writeBoolean(expected);out.writeInt(raw.length);out.write(raw);
            }
        }
        Collections.sort(times);
        System.out.println("p95 microseconds "+times.get(times.size()*95/100)/1000);
    }
}
