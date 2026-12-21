package com.pocketharness.live;
public class DeadlinePairTest {
    public static void main(String[] args){
        DeadlinePair.Update a=DeadlinePair.parse("a","Mail","Release due 2027-03-08","Release");
        DeadlinePair.Update b=DeadlinePair.parse("b","Updates","Release due March 8, 2027","");
        DeadlinePair.Update c=DeadlinePair.parse("b","Updates","Release due 2027-03-09","");
        assert a!=null && b!=null && c!=null;
        DeadlinePair pair=new DeadlinePair();
        pair.accept(a,0);assert pair.accept(b,1).startsWith("Dates agree");
        pair.accept(c,2);String result=pair.accept(a,3);
        assert result.contains("Mail · 2027-03-08") && result.contains("Updates · 2027-03-09");
        pair.accept(a,4);assert pair.accept(a,5).contains("different app");
        assert !pair.active(120004);
        pair.accept(c,130000);pair.clear();assert !pair.active(130001);
        for(String s:new String[]{"Release due March 9","Release due 03/08/2027","Review and release due 2027-03-08",
            "Review due 2027-03-08 and release due 2027-03-09"})
            assert DeadlinePair.parse("a","Mail",s,"")==null:s;
    }
}
