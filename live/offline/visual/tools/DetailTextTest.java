package com.pocketharness.live;
import java.util.Arrays;
public class DetailTextTest {
    public static void main(String[] args){
        VisibleValue v=VisibleValue.find(new VisibleValue.Query("gate","Train"),Arrays.asList("Train Gate 09"));
        assert DetailText.parse("Text that gate number to Sam.").matches(v);
        assert DetailText.parse("Text that gate to +1 202 555 0161").matches(v);
        assert !DetailText.parse("Text that gate to Sam and Alex").matches(v);
        assert !DetailText.parse("Text that room to Sam").matches(v);
        assert !DetailText.parse("Text that number to Sam").matches(null);
        assert !DetailText.current("a","a",120,120);
        assert !DetailText.current("a","b",120,80);
        assert DetailText.current("a","a",120,80);
    }
}
