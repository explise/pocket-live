package com.pocketharness.live;
import java.util.*;
import static com.pocketharness.live.RenameBatch.File;
public class RenameBatchTest {
    static void reject(Runnable run){
        try{run.run();throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        File a=new File("a","a.png",20,5,true),b=new File("b","b.JPG",10,4,true);
        List<File> files=Arrays.asList(a,b);
        RenameBatch batch=new RenameBatch("Hike",files,files,true);
        assert batch.next().target.equals("Hike 01.JPG");
        reject(()->batch.next().check(Collections.singletonList(a)));
        reject(()->new RenameBatch("Hike",files,Arrays.asList(a,b,new File("z","HIKE 02.png",1,0,false)),true));
        reject(()->new RenameBatch("X",files,Arrays.asList(a,new File("b","b.JPG",10,4,false)),false));
        reject(()->new RenameBatch("X",Arrays.asList(a,a),files,false));
        reject(()->new RenameBatch("../",files,files,false));
        batch.next().state="Changed";
        assert batch.next().source==a;
        batch.next().state="Check in Files";
        assert batch.next()==null && batch.report().contains("Changed");
    }
}
