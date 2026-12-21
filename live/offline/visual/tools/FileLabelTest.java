package com.pocketharness.live;
public class FileLabelTest {
    public static void main(String[] args){
        FileLabel file=new FileLabel("Trip.pdf","application/pdf",145);
        assert file.same(new FileLabel("Trip.pdf","application/pdf",145));
        assert !file.same(new FileLabel("Trip.pdf","application/pdf",144));
        assert !file.same(new FileLabel("Trip.pdf","text/plain",145));
        assert !file.same(null);
        for(String name:new String[]{"../Trip","fake\u202Etxt","","a\nb"}){
            try{new FileLabel(name,"text/plain",1);throw new AssertionError();}catch(IllegalArgumentException good){}
        }
    }
}
