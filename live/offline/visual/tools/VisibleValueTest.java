package com.pocketharness.live;
import java.util.*;
public class VisibleValueTest {
    public static void main(String[] args){
        VisibleValue.Query q=VisibleValue.Query.parse("What gate is listed for my evening train?");
        String row="Evening train • Gate 07";
        VisibleValue a=VisibleValue.find(q,Arrays.asList("Morning train • Gate 11",row));
        assert a.value.equals("07") && a.index==1 && !a.answer().contains("11");
        VisibleValue b=VisibleValue.find(q,Arrays.asList(row,"Morning train • Gate 11"));
        assert b.same(a) && b.index==0;
        assert VisibleValue.find(q,Arrays.asList(row,row)).index==-2;
        assert VisibleValue.find(q,Arrays.asList("Evening train","Gate 11")).index==-1;
        assert VisibleValue.find(q,Arrays.asList(row+" • Gate 11")).index==-1;
        assert !VisibleValue.find(q,Arrays.asList(row+"A")).same(a);
        assert VisibleValue.Query.parse("What password is listed for my evening train?")==null;
    }
}
